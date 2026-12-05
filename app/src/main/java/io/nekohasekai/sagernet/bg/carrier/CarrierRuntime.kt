package io.nekohasekai.sagernet.bg.carrier

import android.content.Context
import io.nekohasekai.sagernet.bg.carrier.qwdtt.vk.VkCredsProvider
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.outbound.types.ByeDpi
import io.nekohasekai.sagernet.outbound.types.Qwdtt
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Owns the native carrier processes that expose loopback SOCKS endpoints for
 * the selected profile, its chain hops and the profiles used by the active
 * route. They must be listening before sing-box starts and must be stopped
 * after it closes.
 */
object CarrierRuntime {

    private class RunningCarrier(
        val label: String,
        val port: Int,
        val process: Process,
        val logReader: Thread,
    )

    private val running = ArrayList<RunningCarrier>()
    private var watchdog: Thread? = null

    @Volatile
    private var active = false

    @Synchronized
    fun start(profile: ProxyEntity, context: Context) {
        stop()
        val specs = CarrierPlan.collect(profile)
        if (specs.isEmpty()) return
        CarrierPlan.checkPorts(specs)

        active = true
        try {
            for (spec in specs) {
                when (val outbound = spec.outbound) {
                    is ByeDpi -> startByeDpi(spec, outbound, context)
                    is Qwdtt -> startQwdtt(spec, outbound, context)
                    else -> Unit
                }
            }
        } catch (error: Throwable) {
            stop()
            throw error
        }
        startWatchdog()
    }

    private fun register(label: String, port: Int, process: Process, reader: Thread) {
        running.add(RunningCarrier(label, port, process, reader))
    }

    private fun startByeDpi(spec: CarrierSpec, byedpi: ByeDpi, context: Context) {
        val port = byedpi.serverPort
        val args = byedpi.startArgs(context).drop(1).toTypedArray()
        val process = startProcess(context, "libciadpi.so", args, "ByeDPI")
        val reader = logReader(process, "ByeDPI")
        register(spec.label, port, process, reader)
        Logs.i("Carrier: starting ${spec.label} on 127.0.0.1:$port")

        if (!waitForPort(port, 5_000)) {
            error("${spec.label}: ByeDPI did not listen on 127.0.0.1:$port")
        }
        if (!process.isAlive) {
            error("${spec.label}: ByeDPI exited before the tunnel was ready")
        }
    }

    private fun startQwdtt(spec: CarrierSpec, qwdtt: Qwdtt, context: Context) {
        val accountMode = !qwdtt.vkAuthMode.equals("anonymous", ignoreCase = true)
        var credsFile = qwdtt.vkCredsFile
        var hashes = qwdtt.vkHashes

        if (accountMode) {
            val manualFile = qwdtt.vkCredsFile.takeIf { it.isNotBlank() }?.let(::File)
            if (manualFile?.isFile == true) {
                credsFile = manualFile.absolutePath
            } else {
                val requested = VkCredsProvider.parseHashes(qwdtt.vkHashes)
                if (requested.isEmpty()) error("qWDTT: account mode needs VK call hashes")
                val prepared = runBlocking { VkCredsProvider.prepare(context, requested) }
                    .getOrElse { error("qWDTT VK: ${it.message}") }
                credsFile = prepared.file.absolutePath
                hashes = prepared.hashes.joinToString(",")
            }
        }

        val args = qwdtt.startArgs(context, credsFile, hashes)
        val process = startProcess(context, "libclient.so", args, "qWDTT")
        val reader = logReader(process, "qWDTT")
        register(spec.label, qwdtt.socksPort, process, reader)
        Logs.i("Carrier: starting ${spec.label} on 127.0.0.1:${qwdtt.socksPort}")

        if (!waitForPort(qwdtt.socksPort, 30_000)) {
            error("${spec.label}: qWDTT did not listen on 127.0.0.1:${qwdtt.socksPort}")
        }
        if (!process.isAlive) {
            error("${spec.label}: qWDTT exited before the tunnel was ready")
        }
    }

    private fun startProcess(
        context: Context,
        name: String,
        args: Array<String>,
        tag: String,
    ): Process {
        val binary = File(context.applicationInfo.nativeLibraryDir, name)
        if (!binary.exists()) error("$tag: $name is missing")
        val builder = ProcessBuilder(listOf(binary.absolutePath) + args)
        builder.directory(context.filesDir)
        builder.redirectErrorStream(true)
        builder.environment()["LD_LIBRARY_PATH"] = context.applicationInfo.nativeLibraryDir
        return builder.start()
    }

    private fun logReader(process: Process, tag: String): Thread = Thread({
        try {
            process.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { Logs.d("$tag: $it") }
            }
        } catch (_: Throwable) {
            // process closed
        }
    }, "${tag}Log").also { it.start() }

    /** Logs a carrier that dies while the tunnel is supposed to be running. */
    private fun startWatchdog() {
        watchdog = Thread({
            val reported = HashSet<String>()
            while (active) {
                try {
                    Thread.sleep(3_000)
                } catch (_: InterruptedException) {
                    return@Thread
                }
                val snapshot = synchronized(this) { running.toList() }
                for (carrier in snapshot) {
                    if (!carrier.process.isAlive && active && reported.add(carrier.label)) {
                        Logs.e(
                            "Carrier ${carrier.label} exited unexpectedly " +
                                "(code ${runCatching { carrier.process.exitValue() }.getOrNull()})",
                        )
                    }
                }
            }
        }, "CarrierWatchdog").also {
            it.isDaemon = true
            it.start()
        }
    }

    @Synchronized
    fun stop() {
        active = false
        watchdog?.interrupt()
        watchdog = null
        for (carrier in running) {
            stopProcess(carrier)
        }
        running.clear()
    }

    private fun stopProcess(carrier: RunningCarrier) {
        try {
            carrier.process.destroy()
            if (!carrier.process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) {
                carrier.process.destroyForcibly()
            }
        } catch (error: Throwable) {
            Logs.w("${carrier.label} stop failed: ${error.message}")
        }
        carrier.logReader.join(1_000)
    }

    private fun waitForPort(port: Int, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), 250)
                }
                return true
            } catch (_: Throwable) {
                Thread.sleep(50)
            }
        }
        return false
    }
}
