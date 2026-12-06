package io.nekohasekai.sagernet.bg.test

import android.os.SystemClock
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.ktx.app
import io.nekohasekai.sagernet.ktx.readableMessage
import io.nekohasekai.sagernet.outbound.types.ByeDpi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit

/**
 * A URL test of a ByeDPI profile without the core. The profile's SOCKS listener is not running
 * until the profile connects, so the core probe would dial 127.0.0.1 and time out. Start a
 * temporary ciadpi on a free port with the profile's strategy instead.
 */
internal object CarrierUrlTest {

    suspend fun test(profile: ProxyEntity, url: String, timeoutMs: Int): ProbeResult = withContext(Dispatchers.IO) {
        val outbound = profile.outbound as? ByeDpi
            ?: return@withContext ProbeResult(profile.id, error = "not a ByeDPI profile")
        val port = freePort()
        val process = try {
            start(outbound, port)
        } catch (e: Exception) {
            return@withContext ProbeResult(profile.id, error = e.readableMessage)
        }
        val reader = drain(process)
        try {
            if (!waitForPort(port, 4_000)) {
                return@withContext ProbeResult(profile.id, error = "ByeDPI did not listen on 127.0.0.1:$port")
            }
            val timeout = timeoutMs.coerceAtLeast(1_000).toLong()
            val started = SystemClock.elapsedRealtime()
            val latency = try {
                val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
                val client = OkHttpClient.Builder()
                    .proxy(proxy)
                    .connectTimeout(timeout, TimeUnit.MILLISECONDS)
                    .readTimeout(timeout, TimeUnit.MILLISECONDS)
                    .callTimeout(timeout, TimeUnit.MILLISECONDS)
                    .build()
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (response.code !in 200..399) error("HTTP ${response.code}")
                }
                (SystemClock.elapsedRealtime() - started).toInt()
            } catch (e: Exception) {
                return@withContext ProbeResult(profile.id, error = e.readableMessage)
            }
            ProbeResult(profile.id, latency = latency)
        } finally {
            stop(process, reader)
        }
    }

    private fun start(outbound: ByeDpi, port: Int): Process {
        val binary = File(app.applicationInfo.nativeLibraryDir, "libciadpi.so")
        if (!binary.exists()) error("libciadpi.so is missing")
        val args = outbound.startArgs(app, port).drop(1)
        val builder = ProcessBuilder(listOf(binary.absolutePath) + args)
        builder.directory(app.filesDir)
        builder.redirectErrorStream(true)
        builder.environment()["LD_LIBRARY_PATH"] = app.applicationInfo.nativeLibraryDir
        return builder.start()
    }

    private fun drain(process: Process): Thread = Thread({
        runCatching {
            process.inputStream.bufferedReader().useLines { lines -> lines.forEach { } }
        }
    }, "CarrierUrlTestLog").apply {
        isDaemon = true
        start()
    }

    private fun stop(process: Process, reader: Thread) {
        runCatching {
            process.destroy()
            if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly()
        }
        runCatching { reader.join(500) }
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    private fun waitForPort(port: Int, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            try {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 150) }
                return true
            } catch (_: Throwable) {
                Thread.sleep(50)
            }
        }
        return false
    }
}
