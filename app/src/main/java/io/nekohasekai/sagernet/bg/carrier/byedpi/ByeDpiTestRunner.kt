package io.nekohasekai.sagernet.bg.carrier.byedpi

import android.content.Context
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class ByeDpiSiteResult(
    val site: String,
    var success: Int = 0,
    val total: Int = 1,
)

data class ByeDpiStrategyResult(
    val command: String,
    var success: Int = 0,
    var total: Int = 0,
    var completed: Boolean = false,
    var error: String = "",
    var isExpanded: Boolean = false,
    val siteResults: MutableList<ByeDpiSiteResult> = mutableListOf(),
) {
    val percent: Int get() = if (total == 0) 0 else success * 100 / total
}

data class ByeDpiTestProgress(
    val results: List<ByeDpiStrategyResult>,
    val current: Int,
    val running: Boolean,
)

/** Runs the ByeByeDPI strategies against a local ciadpi instance, without VpnService. */
object ByeDpiTestRunner {

    private const val START_TIMEOUT_MS = 15_000L
    private const val MAX_BODY = 1024L * 1024

    private class StartedProxy(
        val process: Process,
        val lastLine: AtomicReference<String>,
    )

    suspend fun run(
        context: Context,
        onProgress: (ByeDpiTestProgress) -> Unit,
    ): List<ByeDpiStrategyResult> = withContext(Dispatchers.IO) {
        val settings = ByeDpiStore(context).read()
        val commands = commands(context, settings)
        val sites = ByeDpiSiteLists.activeDomains(context)
        if (sites.isEmpty()) error("No domain lists selected")
        val requests = settings.testRequests.coerceIn(1, 20)
        val timeout = settings.testTimeoutSec.coerceIn(1, 15)
        val concurrency = settings.testConcurrency.coerceIn(1, 50)

        val results = commands.map { command ->
            ByeDpiStrategyResult(
                command = command,
                total = sites.size * requests,
                siteResults = sites.mapTo(mutableListOf()) {
                    ByeDpiSiteResult(it, total = requests)
                },
            )
        }
        onProgress(ByeDpiTestProgress(results, 0, true))

        for ((index, command) in commands.withIndex()) {
            val result = results[index]
            val port = freePort()
            val proxy = startProxy(context, command, port)
            try {
                if (!waitForPort(port, START_TIMEOUT_MS, proxy.process)) {
                    result.error = "proxy did not start" + proxy.lastLine.get()?.let { ": $it" }.orEmpty()
                } else {
                    delay(settings.testDelaySec.coerceAtLeast(0) * 1_000L)
                    if (!proxy.process.isAlive) {
                        result.error = "proxy exited: " + (proxy.lastLine.get() ?: "no output")
                    } else {
                        val gate = Semaphore(concurrency)
                        val perSite = coroutineScope {
                            sites.map { site ->
                                async {
                                    gate.withPermit {
                                        var success = 0
                                        repeat(requests) {
                                            if (checkSite(site, port, timeout)) success++
                                        }
                                        success
                                    }
                                }
                            }.awaitAll()
                        }
                        var totalSuccess = 0
                        perSite.forEachIndexed { siteIndex, success ->
                            result.siteResults[siteIndex].success = success
                            totalSuccess += success
                        }
                        result.success = totalSuccess
                    }
                }
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                result.error = error.message ?: error::class.java.simpleName
                Logs.w("ByeDPI test $command failed: ${result.error}")
            } finally {
                stopProxy(proxy.process)
                result.completed = true
                onProgress(ByeDpiTestProgress(results, index + 1, index + 1 < commands.size))
            }
        }
        results
    }

    private fun commands(context: Context, settings: ByeDpiSettings): List<String> {
        val source = if (settings.testUseCustom) {
            settings.testCustomCommands.ifBlank {
                error("The custom strategy list is empty")
            }
        } else {
            ByeDpiAssets.strategies(context).joinToString("\n")
        }
        return source.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { it.replace("{sni}", "\"${settings.testSni}\"") }
            .toList()
    }

    private fun startProxy(context: Context, command: String, port: Int): StartedProxy {
        val binary = File(context.applicationInfo.nativeLibraryDir, "libciadpi.so")
        if (!binary.exists()) error("libciadpi.so is missing")
        val args = ByeDpiArgsBuilder.fromCommand(command, "127.0.0.1", port).drop(1)
        val builder = ProcessBuilder(listOf(binary.absolutePath) + args)
        builder.directory(context.filesDir)
        builder.redirectErrorStream(true)
        builder.environment()["LD_LIBRARY_PATH"] = context.applicationInfo.nativeLibraryDir
        val process = builder.start()
        val lastLine = AtomicReference<String>()
        Thread({
            try {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (line.isNotBlank()) lastLine.set(line.take(300))
                        Logs.d("ByeDPI test: $line")
                    }
                }
            } catch (_: Throwable) {
            }
        }, "ByeDpiTestLog").start()
        return StartedProxy(process, lastLine)
    }

    private fun stopProxy(process: Process) {
        runCatching {
            process.destroy()
            if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly()
        }
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    private fun waitForPort(port: Int, timeoutMs: Long, process: Process): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!process.isAlive) return false
            try {
                Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 150) }
                return true
            } catch (_: Throwable) {
                Thread.sleep(50)
            }
        }
        return false
    }

    /**
     * A site counts when the request gets an HTTP response and its body is complete. The CDN
     * roots return 404/403 while the tunnel is healthy, so the status code says nothing here;
     * this matches ByeByeDPI's SiteCheckUtils.
     */
    private fun checkSite(site: String, port: Int, timeoutSec: Int): Boolean {
        val formatted = if (site.startsWith("http://") || site.startsWith("https://")) site else "https://$site"
        val url = try {
            URL(formatted)
        } catch (_: Exception) {
            return false
        }
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
        var connection: HttpURLConnection? = null
        return try {
            connection = url.openConnection(proxy) as HttpURLConnection
            connection.connectTimeout = timeoutSec * 1000
            connection.readTimeout = timeoutSec * 1000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Connection", "close")

            val responseCode = connection.responseCode
            val declaredLength = connection.contentLengthLong
            var actualLength = 0L
            val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
            if (stream != null) {
                stream.use { input ->
                    val buffer = ByteArray(8192)
                    val limit = if (declaredLength > 0) declaredLength else MAX_BODY
                    while (actualLength < limit) {
                        val remaining = limit - actualLength
                        val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                        val read = input.read(buffer, 0, toRead)
                        if (read < 0) break
                        actualLength += read
                    }
                }
            }
            declaredLength <= 0L || actualLength >= declaredLength
        } catch (_: Exception) {
            false
        } finally {
            connection?.disconnect()
        }
    }
}
