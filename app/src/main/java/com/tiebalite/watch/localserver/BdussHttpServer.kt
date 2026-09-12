package com.tiebalite.watch.localserver

import com.tiebalite.watch.data.CredentialStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Collections

class BdussHttpServer(
    private val store: CredentialStore,
    private val scope: CoroutineScope,
    private val port: Int = 8888,
    private val onReceived: () -> Unit,
) {
    private var server: ServerSocket? = null
    private var clientSocket: java.net.Socket? = null
    private var job: Job? = null
    private var generation = 0L
    private val _running = MutableStateFlow(false)
    val running = _running.asStateFlow()
    private val _address = MutableStateFlow("服务未启动")
    val address = _address.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    val isRunning: Boolean get() = _running.value

    @Synchronized
    fun toggle() { if (job?.isActive == true) stop() else start() }

    @Synchronized
    fun start() {
        if (job?.isActive == true) return
        val version = ++generation
        _error.value = null
        val next = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            try {
                createServerSocket().use { socket ->
                    val local = localAddress(socket.localPort)
                    synchronized(this@BdussHttpServer) {
                        ensureActive()
                        if (version != generation) return@launch
                        server = socket
                        _address.value = local
                        _running.value = true // Only publish after bind and address discovery succeed.
                    }
                    while (true) {
                        ensureActive()
                        val accepted = socket.accept()
                        synchronized(this@BdussHttpServer) {
                            if (version != generation) { accepted.close(); return@launch }
                            clientSocket = accepted
                        }
                        try {
                            handle(accepted)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: java.io.IOException) {
                            // Bad/disconnected clients must not kill the listening socket.
                        } catch (_: IllegalArgumentException) {
                            // Malformed URL-encoded input.
                        } finally {
                            synchronized(this@BdussHttpServer) {
                                if (clientSocket === accepted) clientSocket = null
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                synchronized(this@BdussHttpServer) {
                    if (version == generation) _error.value = failure.message ?: "服务启动失败"
                }
            } finally {
                synchronized(this@BdussHttpServer) {
                    if (version == generation) {
                        server = null
                        _running.value = false
                        _address.value = "服务未启动"
                        job = null
                    }
                }
            }
        }
        job = next
        next.start()
    }

    @Synchronized
    fun stop() {
        generation++
        job?.cancel()
        runCatching { clientSocket?.close() }
        runCatching { server?.close() }
        clientSocket = null
        server = null
        job = null
        _running.value = false
        _address.value = "服务未启动"
    }

    private fun createServerSocket(): ServerSocket {
        val portsToTry = intArrayOf(port, 8080, 8989, 9090, 0)
        var lastException: Exception? = null
        for (p in portsToTry) {
            try {
                val s = ServerSocket()
                s.reuseAddress = true
                s.bind(java.net.InetSocketAddress(p))
                return s
            } catch (e: Exception) {
                lastException = e
            }
        }
        throw lastException ?: java.io.IOException("无法绑定可用端口")
    }

    private suspend fun handle(client: java.net.Socket) = client.use { socket ->
        socket.soTimeout = 5_000
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
        val requestLine = reader.readLine() ?: return@use
        val method = requestLine.substringBefore(' ')
        var contentLength = 0
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Content-Length:", true)) contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
        }
        val output = socket.getOutputStream()
        if (method == "POST" && contentLength in 1..8192) {
            val chars = CharArray(contentLength)
            var read = 0
            while (read < chars.size) {
                val count = reader.read(chars, read, chars.size - read)
                if (count < 0) break
                read += count
            }
            val values = String(chars, 0, read).split('&').associate { part ->
                val key = part.substringBefore('=')
                key to URLDecoder.decode(part.substringAfter('=', ""), StandardCharsets.UTF_8.name())
            }
            val rawBduss = values["bduss"].orEmpty()
            val rawStoken = values["stoken"].orEmpty()
            val bduss = extractBduss(rawBduss) ?: extractBduss(rawStoken)
            val stoken = extractStoken(rawStoken) ?: if (rawStoken.isBlank()) extractStoken(rawBduss) else null

            if (!bduss.isNullOrBlank()) {
                store.saveBduss(bduss)
                stoken?.takeIf { it.isNotBlank() }?.let { store.saveStoken(it) }
                withContext(Dispatchers.Main) { onReceived() }
                respond(output, 200, successPage)
            } else respond(output, 400, page("BDUSS 格式无效，请检查后重试"))
        } else if (method == "GET") respond(output, 200, formPage)
        else respond(output, 405, page("仅支持 GET / POST"))
    }

    private fun respond(output: java.io.OutputStream, status: Int, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val reason = if (status == 200) "OK" else "Error"
        output.write("HTTP/1.1 $status $reason\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\nCache-Control: no-store\r\n\r\n".toByteArray())
        output.write(bytes); output.flush()
    }

    companion object {
        /**
         * 从单纯 Token 字符串或用户直接粘贴的整段完整 Cookie 文本中自动抽取 BDUSS
         * 支持形如 "BDUSS=xxxx; STOKEN=yyyy"、"Cookie: BDUSS=xxxx" 或纯 Token
         */
        fun extractBduss(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null

            // 优先通过正则 BDUSS=([^;]+) 从整段 Cookie 中抽取
            val match = Regex("""(?i)BDUSS=([^;]+)""").find(trimmed)
            if (match != null) {
                val value = match.groupValues[1].trim().trim('"', '\'', ' ', '\r', '\n', '\t')
                val cleaned = if (value.contains('&')) value.substringBefore('&').trim() else value
                if (cleaned.length in 20..512 && cleaned.all { !it.isWhitespace() }) return cleaned
            }

            // 容错备选：用户仅输入纯 Token 或仅带 BDUSS= 前缀的纯字符串
            val candidate = trimmed.removePrefix("BDUSS=").removePrefix("bduss=")
                .substringBefore(';').substringBefore('&').trim().trim('"', '\'')
            if (candidate.length in 20..512 && candidate.all { !it.isWhitespace() }) {
                return candidate
            }
            return null
        }

        /**
         * 从单纯 Token 字符串或整段完整 Cookie 文本中自动抽取 STOKEN
         */
        fun extractStoken(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null

            val match = Regex("""(?i)STOKEN=([^;]+)""").find(trimmed)
            if (match != null) {
                val value = match.groupValues[1].trim().trim('"', '\'', ' ', '\r', '\n', '\t')
                val cleaned = if (value.contains('&')) value.substringBefore('&').trim() else value
                if (cleaned.isNotEmpty() && cleaned.all { !it.isWhitespace() }) return cleaned
            }

            val candidate = trimmed.removePrefix("STOKEN=").removePrefix("stoken=")
                .substringBefore(';').substringBefore('&').trim().trim('"', '\'')
            if (candidate.isNotEmpty() && candidate.all { !it.isWhitespace() }) {
                return candidate
            }
            return null
        }

        fun localAddress(port: Int = 8888): String {
            val interfaces = Collections.list(NetworkInterface.getNetworkInterfaces())
            val address = interfaces.asSequence().filter { it.isUp && !it.isLoopback }
                .flatMap { Collections.list(it.inetAddresses).asSequence() }
                .filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress }
            return address?.hostAddress?.let { "http://$it:$port" } ?: "请先连接 Wi-Fi"
        }

        private fun page(message: String) = """<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width"><body style="background:#000;color:#fff;font:18px sans-serif;padding:32px">$message</body>"""
        private val successPage = page("已安全发送到手表。现在可以关闭此页面。")
        private val formPage = """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>贴吧轻腕登录</title><style>body{max-width:560px;margin:40px auto;padding:24px;background:#000;color:#fff;font:16px sans-serif}input,button{box-sizing:border-box;width:100%;padding:14px;margin:8px 0;border-radius:12px}button{background:#287cff;color:#fff;border:0;font-weight:bold}.note{color:#aaa;font-size:13px}</style></head><body><h2>贴吧轻腕 · 凭证推送</h2><p>输入百度 Cookie 中的 BDUSS（或直接粘贴包含 BDUSS 的完整 Cookie 字符串）。数据仅在当前局域网内传输。</p><form method="post"><input name="bduss" type="password" required autocomplete="off" placeholder="BDUSS 或完整 Cookie"><input name="stoken" type="password" autocomplete="off" placeholder="STOKEN（可选）"><button type="submit">发送到手表</button></form><p class="note">完成后请立即在手表停止配网服务。公共 Wi-Fi 下请勿使用。</p></body></html>"""
    }
}
