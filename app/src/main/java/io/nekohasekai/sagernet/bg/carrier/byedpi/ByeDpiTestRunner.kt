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
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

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

/** Runs the ByeByeDPI strategy against a local ciadpi instance, without VpnService. */
object ByeDpiTestRunner {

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
            val process = startProxy(context, command, port)
            try {
                if (!waitForPort(port, 4_000)) {
                    result.error = "proxy did not start"
                } else {
                    delay(settings.testDelaySec.coerceAtLeast(0) * 1_000L)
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
            } catch (error: Throwable) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                result.error = error.message ?: error::class.java.simpleName
                Logs.w("ByeDPI test $command failed: ${result.error}")
            } finally {
                stopProxy(process)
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

    private fun startProxy(context: Context, command: String, port: Int): Process {
        val binary = File(context.applicationInfo.nativeLibraryDir, "libciadpi.so")
        if (!binary.exists()) error("libciadpi.so is missing")
        val args = ByeDpiArgsBuilder.fromCommand(command, "127.0.0.1", port).drop(1)
        val builder = ProcessBuilder(listOf(binary.absolutePath) + args)
        builder.directory(context.filesDir)
        builder.redirectErrorStream(true)
        builder.environment()["LD_LIBRARY_PATH"] = context.applicationInfo.nativeLibraryDir
        val process = builder.start()
        Thread({
            try {
                process.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { Logs.d("ByeDPI test: $it") }
                }
            } catch (_: Throwable) {
            }
        }, "ByeDpiTestLog").start()
        return process
    }

    private fun stopProxy(process: Process) {
        runCatching {
            process.destroy()
            if (!process.waitFor(1, TimeUnit.SECONDS)) process.destroyForcibly()
        }
    }

    private fun freePort(): Int = ServerSocket(0).use { it.localPort }

    private fun waitForPort(port: Int, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            try {
                java.net.Socket().use { it.connect(InetSocketAddress("127.0.0.1", port), 150) }
                return true
            } catch (_: Throwable) {
                Thread.sleep(50)
            }
        }
        return false
    }

    private fun checkSite(site: String, port: Int, timeoutSec: Int): Boolean {
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", port))
        val client = OkHttpClient.Builder()
            .proxy(proxy)
            .connectTimeout(timeoutSec.toLong(), TimeUnit.SECONDS)
            .readTimeout(timeoutSec.toLong(), TimeUnit.SECONDS)
            .build()
        return runCatching {
            val request = Request.Builder().url("https://$site/").build()
            client.newCall(request).execute().use { response ->
                response.code in 200..399
            }
        }.getOrDefault(false)
    }
}
