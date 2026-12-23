package com.tiebalite.watch.network

import android.content.Context
import android.content.ContextWrapper
import com.tiebalite.watch.data.CredentialStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TiebaClientSignAllTest {
    @Rule
    @JvmField
    val temporaryFolder = TemporaryFolder()

    private class FileContext(private val root: File) : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getFilesDir(): File = root
    }

    private class SigningApi(
        private val store: CredentialStore
    ) : RetrofitTiebaApi {
        var forumResponse =
            """{"like_forum":[{"forum_id":7,"forum_name":"测试吧","avatar":"","member_count":1,"thread_num":1,"level_id":1,"is_sign":0}]}"""
        var switchAccountWhenFetchingForums = false
        var signUrl: String? = null
        var signFields: Map<String, String>? = null
        var signHeaders: Map<String, String>? = null

        override suspend fun postForm(
            url: String,
            fields: Map<String, String>,
            headers: Map<String, String>
        ): ResponseBody = when (url) {
            "https://tieba.baidu.com/c/f/forum/forumGuide" -> {
                if (switchAccountWhenFetchingForums) store.saveBduss("new-account")
                forumResponse.toResponseBody("application/json".toMediaType())
            }
            "https://c.tieba.baidu.com/c/c/forum/sign" -> {
                signUrl = url
                signFields = fields
                signHeaders = headers
                store.saveBduss("new-account")
                """{"error_code":0}""".toResponseBody("application/json".toMediaType())
            }
            else -> error("Unexpected URL: $url")
        }
    }

    @Test
    fun accountChangeDuringSignRequestCancelsBatchAndPreservesRequestContract() = runBlocking {
        val files = temporaryFolder.newFolder("credentials")
        val store = CredentialStore(FileContext(files))
        store.saveBduss("old-account")
        store.saveStoken("old-token")
        store.saveSession("test-tbs", "test-cuid", "test-uid")
        val api = SigningApi(store)

        val failure = try {
            TiebaClient(store, api).signAll()
            null
        } catch (error: CancellationException) {
            error
        }

        assertEquals("Account changed", failure?.message)
        assertEquals("https://c.tieba.baidu.com/c/c/forum/sign", api.signUrl)
        val fields = api.signFields
        assertNotNull(fields)
        assertEquals("测试吧", fields!!["kw"])
        assertEquals("7", fields["fid"])
        assertEquals("test-tbs", fields["tbs"])
        assertEquals("old-account", fields["BDUSS"])
        assertEquals("test-cuid", fields["cuid"])
        assertEquals("test-cuid", fields["cuid_galaxy2"])
        assertEquals("", fields["cuid_gid"])
        assertEquals("tieba", fields["from"])
        assertEquals("2", fields["_client_type"])
        assertEquals("OPPO Watch X2", fields["model"])
        assertEquals("1", fields["net_type"])
        assertEquals(TiebaClient.WRITE_VERSION, fields["_client_version"])
        assertTrue(fields["timestamp"].orEmpty().isNotBlank())
        assertEquals(SignUtils.sign(fields - "sign"), fields["sign"])
        assertEquals("ka=open;CUID=test-cuid", api.signHeaders?.get("Cookie"))
        assertEquals("bdtb for Android ${TiebaClient.WRITE_VERSION}", api.signHeaders?.get("User-Agent"))
        assertEquals("application/json", api.signHeaders?.get("Accept"))
        assertEquals("test-cuid", api.signHeaders?.get("cuid"))
        assertEquals("test-cuid", api.signHeaders?.get("cuid_galaxy2"))
        assertEquals("2", api.signHeaders?.get("client_type"))
        assertEquals("UTF-8", api.signHeaders?.get("Charset"))
    }

    @Test
    fun accountChangeDuringEmptyForumFetchCancelsBatch() = runBlocking {
        val files = temporaryFolder.newFolder("empty-forums")
        val store = CredentialStore(FileContext(files))
        store.saveBduss("old-account")
        store.saveStoken("old-token")
        store.saveSession("test-tbs", "test-cuid", "test-uid")
        val api = SigningApi(store).apply {
            forumResponse = """{"like_forum":[]}"""
            switchAccountWhenFetchingForums = true
        }

        val failure = try {
            TiebaClient(store, api).signAll()
            null
        } catch (error: CancellationException) {
            error
        }

        assertEquals("Account changed", failure?.message)
        assertEquals(null, api.signUrl)
    }
}
