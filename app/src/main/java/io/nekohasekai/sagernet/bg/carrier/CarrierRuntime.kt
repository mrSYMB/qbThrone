package io.nekohasekai.sagernet.bg.carrier

import android.content.Context
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import io.nekohasekai.sagernet.bg.carrier.qwdtt.vk.VkCredsProvider
import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.ktx.Logs
import io.nekohasekai.sagernet.outbound.types.ByeDpi
import io.nekohasekai.sagernet.outbound.types.Qwdtt
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Supervises the native carrier processes that expose loopback SOCKS endpoints for
 * the active sing-box config. Cleans up stale pids on start, restarts crashed carriers
 * with backoff, recycles ByeDPI on network switches/Doze wake, and reports fatal exits
 * back to the VPN service so a dead carrier never looks "connected".
 */
object CarrierRuntime {

    private const val MAX_RESTARTS = 5
    private const val STABLE_UPTIME_MS = 60_000L
    private const val NETWORK_RESET_DEBOUNCE_MS = 2_000L
    private const val PID_DIR_NAME = "carrier-pids"

    private val WARN_PATTERNS = listOf(
        "error", "invalid", "failed", "pool is full", "timeout",
        "not resolved", "different addresses", "sigpipe", "assert",
        "refused", "cannot",
    )

    private class RunningCarrier(
        val spec: CarrierSpec,
        @Volatile var process: Process,
        @Volatile var logReader: Thread,
        val pidFile: File,
        @Volatile var startedAtMs: Long = SystemClock.elapsedRealtime(),
        @Volatile var restartCount: Int = 0,
    )

    private val lock = Any()
    private val generation = AtomicLong(0L)
    private val running = ArrayList<RunningCarrier>()
    @Volatile private var watchdog: Thread? = null
    @Volatile private var resetThread: Thread? = null
    private var appContext: Context? = null
    private var onFatalExit: ((String) -> Unit)? = null
    private var lastNetworkResetMs = 0L

    @Volatile
    private var active = false

    fun start(
        profile: ProxyEntity,
        carrierPorts: Map<Long, Int>,
        context: Context,
        onFatal: ((String) -> Unit)? = null,
    ) {
        stop()
        val appCtx = context.applicationContext
        val specs = CarrierPlan.collect(profile, carrierPorts)
        synchronized(lock) {
            cleanupStalePids(appCtx)
            if (specs.isEmpty()) return
            CarrierPlan.checkPorts(specs)
            val gen = generation.incrementAndGet()
            appContext = appCtx
            onFatalExit = onFatal
            active = true
            try {
                for (spec in specs) {
                    running.add(launchCarrier(spec, appCtx, gen))
                }
            } catch (error: Throwable) {
                stopLocked()
                throw error
            }
            startWatchdog(gen)
        }
    }

    /** Backwards-compatible overload when no GeneratedConfig port map was built. */
    fun start(profile: ProxyEntity, context: Context) {
        val specs = CarrierPlan.collect(profile)
        val map = LinkedHashMap<Long, Int>()
        for (spec in specs) map[spec.profileId] = spec.port
        start(profile, map, context, null)
    }

    private fun launchCarrier(spec: CarrierSpec, context: Context, gen: Long): RunningCarrier =
        when (val outbound = spec.outbound) {
            is ByeDpi -> startByeDpi(spec, outbound, context, gen)
            is Qwdtt -> startQwdtt(spec, outbound, context, gen)
            else -> error("Unsupported carrier type: ${outbound.type}")
        }

    private fun pidDir(context: Context): File = File(context.filesDir, PID_DIR_NAME).apply { mkdirs() }

    private fun startByeDpi(spec: CarrierSpec, byedpi: ByeDpi, context: Context, gen: Long): RunningCarrier {
        val port = spec.port
        ensurePortFree(spec, port, "ByeDPI")
        val pidFile = File(pidDir(context), "byedpi-${spec.profileId}.pid")
        pidFile.delete()
        val args = byedpi.startArgs(context, portOverride = port, pidFile = pidFile.absolutePath)
            .drop(1)
            .toTypedArray()
        val process = startProcess(context, "libciadpi.so", args, "ByeDPI")
        writePidFallback(pidFile, process)
        val reader = logReader(process, "ByeDPI")
        Logs.i("Carrier: starting ${spec.label} on 127.0.0.1:$port")

        val ready = try {
            waitForPort(port, 5_000, process, gen)
        } catch (error: Throwable) {
            killAndReap(process, reader, pidFile, spec.label)
            throw error
        }
        if (!ready) {
            killAndReap(process, reader, pidFile, spec.label)
            error("${spec.label}: ByeDPI ${exitReason(process)} on 127.0.0.1:$port")
        }
        if (!process.isAlive) {
            killAndReap(process, reader, pidFile, spec.label)
            error("${spec.label}: ByeDPI exited before the tunnel was ready (code ${exitCode(process)})")
        }
        return RunningCarrier(spec, process, reader, pidFile)
    }

    private fun startQwdtt(spec: CarrierSpec, qwdtt: Qwdtt, context: Context, gen: Long): RunningCarrier {
        val port = spec.port
        ensurePortFree(spec, port, "qWDTT")
        val accountMode = qwdtt.vkAuthMode.equals("account", ignoreCase = true)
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

        val pidFile = File(pidDir(context), "qwdtt-${spec.profileId}.pid")
        pidFile.delete()
        val rawArgs = qwdtt.startArgs(context, credsFile, hashes)
        val args = overrideQwdttSocksPort(rawArgs, port)
        val process = startProcess(context, "libclient.so", args, "qWDTT")
        writePidFallback(pidFile, process)
        val reader = logReader(process, "qWDTT")
        Logs.i("Carrier: starting ${spec.label} on 127.0.0.1:$port")

        val ready = try {
            waitForPort(port, 30_000, process, gen)
        } catch (error: Throwable) {
            killAndReap(process, reader, pidFile, spec.label)
            throw error
        }
        if (!ready) {
            killAndReap(process, reader, pidFile, spec.label)
            error("${spec.label}: qWDTT ${exitReason(process)} on 127.0.0.1:$port")
        }
        if (!process.isAlive) {
            killAndReap(process, reader, pidFile, spec.label)
            error("${spec.label}: qWDTT exited before the tunnel was ready (code ${exitCode(process)})")
        }
        return RunningCarrier(spec, process, reader, pidFile)
    }

    private fun overrideQwdttSocksPort(args: Array<String>, port: Int): Array<String> {
        val copy = args.copyOf()
        for (i in 0 until copy.size - 1) {
            if (copy[i] == "-socks") {
                copy[i + 1] = "127.0.0.1:$port"
                break
            }
        }
        return copy
    }

    private fun writePidFallback(pidFile: File, process: Process) {
        val pid = extractPid(process) ?: return
        runCatching {
            if (!pidFile.exists()) pidFile.writeText(pid.toString())
        }
    }

    private fun extractPid(process: Process): Int? {
        val match = Regex("pid=(\\d+)").find(process.toString())
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    /** Kills any orphan libciadpi.so / libclient.so left behind by a killed :bg process. */
    private fun cleanupStalePids(context: Context) {
        val dir = File(context.filesDir, PID_DIR_NAME)
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".pid") } ?: return
        for (file in files) {
            try {
                val pid = file.readText().trim().toIntOrNull()
                if (pid != null && pid > 1 && isOurCarrierPid(pid)) {
                    Logs.w("Carrier: terminating stale orphan pid=$pid (${file.name})")
                    runCatching { Os.kill(pid, OsConstants.SIGTERM) }
                    val deadline = SystemClock.elapsedRealtime() + 500L
                    while (SystemClock.elapsedRealtime() < deadline && isOurCarrierPid(pid)) {
                        Thread.sleep(40)
                    }
                    if (isOurCarrierPid(pid)) {
                        runCatching { Os.kill(pid, OsConstants.SIGKILL) }
                        Thread.sleep(60)
                    }
                }
            } catch (_: Throwable) {
            } finally {
                file.delete()
            }
        }
    }

    private fun isOurCarrierPid(pid: Int): Boolean {
        val cmdlineFile = File("/proc/$pid/cmdline")
        if (!cmdlineFile.canRead()) return false
        val raw = runCatching { cmdlineFile.readText() }.getOrNull() ?: return false
        return raw.contains("libciadpi.so") || raw.contains("libclient.so")
    }

    private fun ensurePortFree(spec: CarrierSpec, port: Int, tag: String) {
        if (port !in 1..65535) error("${spec.label}: $tag has no valid local port ($port)")
        val free = try {
            ServerSocket().use { socket ->
                socket.reuseAddress = true
                socket.bind(InetSocketAddress("127.0.0.1", port))
            }
            true
        } catch (_: IOException) {
            false
        }
        if (!free) {
            error(
                "${spec.label}: 127.0.0.1:$port is already in use; " +
                    "stop the app using it or change the profile's local port",
            )
        }
    }

    private fun exitCode(process: Process): Int? = runCatching { process.exitValue() }.getOrNull()

    private fun exitReason(process: Process): String {
        val code = exitCode(process)
        return if (code != null) "exited (code $code)" else "did not listen"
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
                lines.forEach { line ->
                    val lower = line.lowercase()
                    if (WARN_PATTERNS.any { it in lower }) {
                        Logs.w("$tag: $line")
                    } else {
                        Logs.d("$tag: $line")
                    }
                }
            }
        } catch (_: Throwable) {
            // process closed
        }
    }, "${tag}Log").also {
        it.isDaemon = true
        it.start()
    }

    /** Restarts any carrier that crashes while active; reports fatal failure if it cannot recover. */
    private fun startWatchdog(gen: Long) {
        watchdog = Thread({
            while (active && generation.get() == gen) {
                try {
                    Thread.sleep(2_000)
                } catch (_: InterruptedException) {
                    return@Thread
                }
                if (!active || generation.get() != gen) return@Thread
                val dead = synchronized(lock) {
                    if (!active || generation.get() != gen) emptyList()
                    else running.filter { !it.process.isAlive }
                }
                for (carrier in dead) {
                    if (!active || generation.get() != gen || Thread.currentThread().isInterrupted) return@Thread
                    recoverDeadCarrier(carrier, gen)
                }
            }
        }, "CarrierWatchdog-$gen").also {
            it.isDaemon = true
            it.start()
        }
    }

    private fun recoverDeadCarrier(carrier: RunningCarrier, gen: Long) {
        val code = exitCode(carrier.process)
        val uptime = SystemClock.elapsedRealtime() - carrier.startedAtMs
        if (uptime >= STABLE_UPTIME_MS) carrier.restartCount = 0
        val attempt = carrier.restartCount + 1
        Logs.w("Carrier ${carrier.spec.label} exited unexpectedly (code $code, uptime ${uptime / 1000}s)")

        if (attempt > MAX_RESTARTS) {
            val reason = "${carrier.spec.label} stopped working after $MAX_RESTARTS restart attempts"
            Logs.e(reason)
            val callback = synchronized(lock) {
                if (!active || generation.get() != gen) return
                active = false
                onFatalExit
            }
            callback?.invoke(reason)
            return
        }

        val backoffMs = (500L shl (attempt - 1)).coerceAtMost(8_000L)
        try {
            Thread.sleep(backoffMs)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            return
        }

        val ctx = synchronized(lock) {
            if (!active || generation.get() != gen || carrier !in running || carrier.process.isAlive) return
            appContext
        } ?: return

        try {
            synchronized(lock) {
                if (!active || generation.get() != gen || carrier !in running || carrier.process.isAlive) return
                killAndReap(carrier.process, carrier.logReader, carrier.pidFile, carrier.spec.label)
                val replacement = launchCarrier(carrier.spec, ctx, gen)
                carrier.process = replacement.process
                carrier.logReader = replacement.logReader
                carrier.startedAtMs = SystemClock.elapsedRealtime()
                carrier.restartCount = attempt
            }
            Logs.i("Carrier ${carrier.spec.label} restarted (attempt $attempt/$MAX_RESTARTS)")
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            return
        } catch (error: Throwable) {
            if (!active || generation.get() != gen) return
            Logs.e("Carrier ${carrier.spec.label} restart failed: ${error.message}")
            carrier.restartCount = attempt
            if (attempt >= MAX_RESTARTS) {
                val callback = synchronized(lock) {
                    if (!active || generation.get() != gen) return
                    active = false
                    onFatalExit
                }
                callback?.invoke("${carrier.spec.label}: ${error.message ?: "restart failed"}")
            }
        }
    }

    /**
     * Recycles running ByeDPI processes when the active network changes (Wi-Fi <-> LTE)
     * or the device wakes from Doze, dropping dead sockets and resetting ciadpi's -A cache.
     */
    fun onNetworkReset() {
        val gen = synchronized(lock) {
            if (!active || running.none { it.spec.outbound is ByeDpi }) return
            val now = SystemClock.elapsedRealtime()
            if (now - lastNetworkResetMs < NETWORK_RESET_DEBOUNCE_MS) return
            lastNetworkResetMs = now
            generation.get()
        }
        resetThread = Thread({
            synchronized(lock) {
                if (!active || generation.get() != gen) return@Thread
                val ctx = appContext ?: return@Thread
                for (carrier in running) {
                    if (!active || generation.get() != gen) return@Thread
                    if (carrier.spec.outbound !is ByeDpi) continue
                    try {
                        killAndReap(carrier.process, carrier.logReader, carrier.pidFile, carrier.spec.label)
                        val replacement = launchCarrier(carrier.spec, ctx, gen)
                        carrier.process = replacement.process
                        carrier.logReader = replacement.logReader
                        carrier.startedAtMs = SystemClock.elapsedRealtime()
                        Logs.i("Carrier ${carrier.spec.label} recycled after network reset")
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return@Thread
                    } catch (error: Throwable) {
                        Logs.w("Carrier ${carrier.spec.label} recycle failed: ${error.message}")
                    }
                }
            }
        }, "CarrierNetReset-$gen").apply {
            isDaemon = true
            start()
        }
    }

    /** Whether any native carrier is supposed to be listening right now. */
    fun hasCarriers(): Boolean = synchronized(lock) { running.isNotEmpty() }

    /** The live loopback port currently bound for [profileId], or null when not running. */
    fun portFor(profileId: Long): Int? = synchronized(lock) {
        running.firstOrNull { it.spec.profileId == profileId }?.spec?.port
    }

    /** Non-blocking stop for Android Main-thread callbacks (Service.onDestroy) to prevent ANR. */
    fun stopAsync() {
        active = false
        generation.incrementAndGet()
        watchdog?.interrupt()
        resetThread?.interrupt()
        Thread({ stop() }, "CarrierStopAsync").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        active = false
        generation.incrementAndGet()
        watchdog?.interrupt()
        resetThread?.interrupt()
        synchronized(lock) {
            stopLocked()
        }
    }

    private fun stopLocked() {
        active = false
        onFatalExit = null
        watchdog?.interrupt()
        watchdog = null
        resetThread?.interrupt()
        resetThread = null
        for (carrier in running) {
            killAndReap(carrier.process, carrier.logReader, carrier.pidFile, carrier.spec.label)
        }
        running.clear()
        appContext = null
    }

    private fun killAndReap(process: Process, reader: Thread, pidFile: File, label: String) {
        try {
            process.destroy()
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                process.waitFor(1, TimeUnit.SECONDS)
            }
        } catch (_: InterruptedException) {
            process.destroyForcibly()
            Thread.currentThread().interrupt()
        } catch (error: Throwable) {
            Logs.w("$label stop failed: ${error.message}")
        } finally {
            runCatching { pidFile.delete() }
        }
        runCatching { reader.join(500) }
    }

    private fun waitForPort(port: Int, timeoutMs: Long, process: Process, gen: Long): Boolean {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (!active || generation.get() != gen || Thread.currentThread().isInterrupted) return false
            if (!process.isAlive) return false
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress("127.0.0.1", port), 250)
                }
                return true
            } catch (_: Throwable) {
                try {
                    Thread.sleep(50)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
            }
        }
        return false
    }
}
