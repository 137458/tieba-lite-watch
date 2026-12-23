package com.tiebalite.watch.network

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.tiebalite.watch.data.CredentialStore
import com.tiebalite.watch.data.Credentials
import com.tiebalite.watch.model.*
import com.tiebalite.watch.proto.TiebaProto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import retrofit2.Retrofit
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.util.concurrent.TimeUnit

internal data class ResponseBytes(val bytes: ByteArray, val charset: java.nio.charset.Charset)

/** Body ownership never escapes the OkHttp callback, including late/cancelled responses. */
internal suspend fun Call.awaitBytes(): ResponseBytes = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, error: IOException) {
            continuation.resumeWithException(error)
        }

        override fun onResponse(call: Call, response: Response) {
            try {
                val result = response.use {
                    if (!continuation.isActive) return
                    check(it.isSuccessful) { "贴吧网络错误 HTTP ${it.code}" }
                    val body = it.body ?: error("贴吧返回空响应")
                    ResponseBytes(body.bytes(), body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8)
                }
                continuation.resume(result)
            } catch (error: Exception) {
                continuation.resumeWithException(error)
            }
        }
    })
}

class TiebaClient internal constructor(
    private val store: CredentialStore,
    injectedFormApi: RetrofitTiebaApi?
) {
    constructor(store: CredentialStore) : this(store, null)

    companion object {
        const val STABLE_VERSION = "12.64.1.1"
        const val WRITE_VERSION = "12.41.7.1"
        private const val APP_BASE = "https://c.tieba.baidu.com"
        private const val PROTO_BASE = "https://tiebac.baidu.com"
        private const val WEB_BASE = "https://tieba.baidu.com"
    }

    private val gson = Gson()
    private val http = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).build()
    private val formApi = injectedFormApi ?: Retrofit.Builder().baseUrl("https://c.tieba.baidu.com/").client(http).build().create(RetrofitTiebaApi::class.java)

    suspend fun login(): LoginResult {
        val credentials = preparedCredentials()
        require(credentials.bduss.isNotBlank()) { "请先通过局域网导入 BDUSS" }
        val json = signedPost("/c/s/login", mapOf("_client_version" to WRITE_VERSION, "bdusstoken" to credentials.bduss), credentials)
        checkError(json, "登录失败")
        val userJson = json.obj("user")
        val anti = json.obj("anti")
        val user = User(userJson.long("id"), userJson.string("name"), userJson.string("name_show"), userJson.string("portrait"))
        val tbs = anti.string("tbs")
        checkAccount(credentials)
        store.saveSession(tbs, credentials.cuid, user.id.toString())
        return LoginResult(user, tbs)
    }

    suspend fun personalized(page: Int = 1): List<ThreadSummary> {
        val c = preparedCredentials()
        val bytes = proto("/c/f/excellent/personalized", 309264, TiebaProto.encodePersonalized(page, c.bduss, c.cuid, c.stoken), c)
        return withContext(Dispatchers.Default) { TiebaProto.decodePersonalized(bytes) }
    }

    suspend fun forum(name: String, page: Int = 1): ForumPage {
        val c = preparedCredentials()
        val bytes = proto("/c/f/frs/page", 301001, TiebaProto.encodeForumPage(name, page), c)
        return withContext(Dispatchers.Default) { TiebaProto.decodeForumPage(bytes) }
    }

    suspend fun thread(tid: Long, page: Int = 1): ThreadPage {
        val c = preparedCredentials()
        val bytes = proto("/c/f/pb/page", 302001, TiebaProto.encodeThreadPage(tid, page), c)
        return withContext(Dispatchers.Default) { TiebaProto.decodeThreadPage(bytes) }
    }

    suspend fun floor(tid: Long, pid: Long, page: Int = 1): FloorPage {
        val c = preparedCredentials()
        val bytes = proto("/c/f/pb/floor", 302002, TiebaProto.encodeFloorPage(tid, pid, page), c)
        return withContext(Dispatchers.Default) { TiebaProto.decodeFloorPage(bytes, tid, pid) }
    }

    suspend fun followedForums(): List<Forum> {
        var c = preparedCredentials()
        val account = c
        if (c.tbs.isBlank()) { login(); checkAccount(account); c = preparedCredentials() }
        val json = postJson("$WEB_BASE/c/f/forum/forumGuide", mapOf("tbs" to c.tbs, "sort_type" to "3", "call_from" to "3", "page_no" to "1", "res_num" to "100"), webHeaders(c))
        return withContext(Dispatchers.Default) {
            checkError(json, "获取关注吧失败")
            json.getAsJsonArray("like_forum")?.map { element ->
                val item = element.asJsonObject
                Forum(item.long("forum_id"), item.string("forum_name"), TiebaProto.normalizeMediaUrl(item.string("avatar")), item.int("member_count"), item.int("thread_num"), item.int("level_id"), item.intAny("is_sign", "is_signed", "sign_status") == 1)
            }.orEmpty()
        }
    }

    suspend fun signAll(): SignAllResult {
        val account = preparedCredentials()
        val followed = followedForums()
        checkAccount(account)
        val forums = followed.filterNot { it.isSigned }
        var success = 0
        forums.forEach { forum ->
            checkAccount(account)
            try {
                signForum(forum, account)
                success++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A single forum failure does not abort the batch; cancellation does.
            }
        }
        return SignAllResult(forums.size, success, forums.size - success)
    }

    private suspend fun signForum(forum: Forum, account: Credentials) {
        var c = preparedCredentials()
        checkAccount(account)
        if (c.tbs.isBlank()) { login(); c = preparedCredentials(); checkAccount(account) }
        val result = try {
            signedPost("/c/c/forum/sign", mapOf("kw" to forum.name, "fid" to forum.id.toString(), "tbs" to c.tbs, "_client_version" to WRITE_VERSION), c)
        } finally {
            checkAccount(account)
        }
        val code = result.int("error_code")
        check(code == 0 || code == 1101 || code == 160002 || code == 340006) { "签到失败 [$code]: ${result.string("error_msg")}" }
    }

    private suspend fun preparedCredentials(): Credentials {
        val current = store.credentials.first()
        if (current.cuid.isNotEmpty()) return current
        val cuid = CuidGenerator.generate(store.deviceId())
        checkAccount(current)
        store.saveSession(current.tbs, cuid, current.uid)
        return store.credentials.first()
    }

    private suspend fun checkAccount(expected: Credentials) {
        currentCoroutineContext().ensureActive()
        val current = store.credentials.first()
        if (current.bduss != expected.bduss || current.stoken != expected.stoken) {
            throw CancellationException("Account changed")
        }
    }

    private suspend fun signedPost(path: String, values: Map<String, String>, c: Credentials): JsonObject = withContext(Dispatchers.Default) {
        val enriched = LinkedHashMap(values)
        if (c.bduss.isNotEmpty()) enriched.putIfAbsent("BDUSS", c.bduss)
        enriched.putIfAbsent("cuid", c.cuid); enriched.putIfAbsent("cuid_galaxy2", c.cuid)
        enriched.putIfAbsent("cuid_gid", ""); enriched.putIfAbsent("from", "tieba")
        enriched.putIfAbsent("timestamp", System.currentTimeMillis().toString()); enriched.putIfAbsent("_client_type", "2")
        enriched.putIfAbsent("_client_version", WRITE_VERSION); enriched.putIfAbsent("model", "OPPO Watch X2"); enriched.putIfAbsent("net_type", "1")
        enriched["sign"] = SignUtils.sign(enriched)
        postJson("$APP_BASE$path", enriched, appHeaders(c, WRITE_VERSION))
    }

    private suspend fun postJson(url: String, values: Map<String, String>, headers: Map<String, String>): JsonObject = withContext(Dispatchers.Default) {
        val body = withContext(Dispatchers.IO) {
            formApi.postForm(url, values, headers).use { it.string() }
        }
        gson.fromJson(body, JsonObject::class.java)
    }

    private suspend fun proto(path: String, cmd: Int, bytes: ByteArray, c: Credentials): ByteArray = withContext(Dispatchers.IO) {
        val boundary = "-*_r1999"
        val body = object : RequestBody() {
            override fun contentType() = "multipart/form-data; boundary=$boundary".toMediaTypeOrNull()
            override fun writeTo(sink: BufferedSink) {
                sink.writeUtf8("--$boundary\r\nContent-Disposition: form-data; name=\"data\"; filename=\"file\"\r\n\r\n")
                sink.write(bytes)
                sink.writeUtf8("\r\n--$boundary--\r\n")
            }
        }
        val request = Request.Builder().url("$PROTO_BASE$path?cmd=$cmd").post(body)
            .header("User-Agent", "bdtb for Android $STABLE_VERSION").header("x_bd_data_type", "protobuf")
            .header("Connection", "keep-alive").header("Cookie", appCookie(c)).header("cuid", c.cuid).build()
        http.newCall(request).awaitBytes().bytes
    }

    private fun appHeaders(c: Credentials, version: String) = mapOf(
        "User-Agent" to "bdtb for Android $version", "Accept" to "application/json", "Connection" to "Keep-Alive",
        "Cookie" to appCookie(c), "cuid" to c.cuid, "cuid_galaxy2" to c.cuid, "cuid_gid" to "", "client_type" to "2", "Charset" to "UTF-8",
    )
    private fun webHeaders(c: Credentials) = appHeaders(c, STABLE_VERSION) + mapOf("Subapp-Type" to "hybrid", "Cookie" to "ka=open;CUID=${c.cuid};BDUSS=${c.bduss}" + if (c.stoken.isEmpty()) "" else ";STOKEN=${c.stoken}")
    private fun appCookie(c: Credentials) = "ka=open;CUID=${c.cuid}"

    private fun checkError(json: JsonObject, prefix: String) {
        val code = json.int("error_code")
        check(code == 0) { "$prefix [$code]: ${json.string("error_msg")}" }
    }

    private fun JsonObject.string(name: String) = get(name)?.takeUnless { it.isJsonNull }?.asString.orEmpty()
    private fun JsonObject.long(name: String) = string(name).toLongOrNull() ?: 0L
    private fun JsonObject.int(name: String) = string(name).toIntOrNull() ?: 0
    private fun JsonObject.intAny(vararg names: String) = names.firstNotNullOfOrNull { string(it).toIntOrNull()?.takeIf { value -> value != 0 } } ?: 0
    private fun JsonObject.obj(name: String) = getAsJsonObject(name) ?: JsonObject()
}
