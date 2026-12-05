package io.nekohasekai.sagernet.bg.carrier.byedpi

import android.content.Context

/** Global ByeDPI settings, shared by profiles that inherit the strategy. */
data class ByeDpiSettings(
    val mode: String = "ui",
    val cmdArgs: String = "-o1 -a1 -r-5+se",
    val ip: String = "127.0.0.1",
    val port: Int = 1082,
    val maxConnections: Int = 512,
    val bufferSize: Int = 16384,
    val defaultTtl: Int = 0,
    val noDomain: Boolean = false,
    val desyncHttp: Boolean = true,
    val desyncHttps: Boolean = true,
    val desyncUdp: Boolean = true,
    val desyncMethod: String = "oob",
    val splitPosition: Int = 1,
    val splitAtHost: Boolean = false,
    val fakeTtl: Int = 8,
    val fakeSni: String = "www.iana.org",
    val oobChar: String = "a",
    val hostMixedCase: Boolean = false,
    val domainMixedCase: Boolean = false,
    val hostRemoveSpaces: Boolean = false,
    val tlsRecordSplit: Boolean = false,
    val tlsRecordSplitPosition: Int = 0,
    val tlsRecordSplitAtSni: Boolean = false,
    val hostsMode: String = "disable",
    val hosts: String = "",
    val tcpFastOpen: Boolean = false,
    val udpFakeCount: Int = 1,
    val dropSack: Boolean = false,
    val fakeOffset: Int = 0,
    val testSni: String = "google.com",
    val testDelaySec: Int = 1,
    val testRequests: Int = 1,
    val testTimeoutSec: Int = 5,
    val testConcurrency: Int = 10,
    val testUseCustom: Boolean = false,
    val testCustomCommands: String = "",
)

class ByeDpiStore(context: Context) {

    companion object {
        const val PREFS = "byedpi_carrier"
        const val KEY_MODE = "mode"
        const val KEY_CMD = "cmd_args"

        private const val KEY_IP = "proxy_ip"
        private const val KEY_PORT = "proxy_port"
        private const val KEY_MAX_CONN = "max_connections"
        private const val KEY_BUFFER = "buffer_size"
        private const val KEY_DEFAULT_TTL = "default_ttl"
        private const val KEY_NO_DOMAIN = "no_domain"
        private const val KEY_DESYNC_HTTP = "desync_http"
        private const val KEY_DESYNC_HTTPS = "desync_https"
        private const val KEY_DESYNC_UDP = "desync_udp"
        private const val KEY_METHOD = "desync_method"
        private const val KEY_SPLIT_POS = "split_position"
        private const val KEY_SPLIT_HOST = "split_at_host"
        private const val KEY_FAKE_TTL = "fake_ttl"
        private const val KEY_FAKE_SNI = "fake_sni"
        private const val KEY_OOB_CHAR = "oob_char"
        private const val KEY_HOST_MIXED = "host_mixed_case"
        private const val KEY_DOMAIN_MIXED = "domain_mixed_case"
        private const val KEY_REMOVE_SPACES = "host_remove_spaces"
        private const val KEY_TLSREC = "tlsrec_enabled"
        private const val KEY_TLSREC_POS = "tlsrec_position"
        private const val KEY_TLSREC_SNI = "tlsrec_at_sni"
        private const val KEY_HOSTS_MODE = "hosts_mode"
        private const val KEY_HOSTS = "hosts"
        private const val KEY_TFO = "tcp_fast_open"
        private const val KEY_UDP_FAKE = "udp_fake_count"
        private const val KEY_DROP_SACK = "drop_sack"
        private const val KEY_FAKE_OFFSET = "fake_offset"
        private const val KEY_TEST_SNI = "test_sni"
        private const val KEY_TEST_DELAY = "test_delay"
        private const val KEY_TEST_REQUESTS = "test_requests"
        private const val KEY_TEST_TIMEOUT = "test_timeout"
        private const val KEY_TEST_CONCURRENCY = "test_concurrency"
        private const val KEY_TEST_USE_CUSTOM = "test_use_custom"
        private const val KEY_TEST_CUSTOM_COMMANDS = "test_custom_commands"
        private const val KEY_HISTORY = "history"
        const val KEY_SELECTED_LISTS = "selected_site_lists"
        const val KEY_CUSTOM_LISTS = "custom_site_lists"
        const val KEY_HIDDEN_LISTS = "hidden_site_lists"
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    init {
        ensureDefaults()
    }

    private fun ensureDefaults() {
        if (prefs.contains(KEY_MODE)) return
        prefs.edit()
            .putString(KEY_MODE, "ui")
            .putString(KEY_CMD, "-o1 -a1 -r-5+se")
            .putString(KEY_IP, "127.0.0.1")
            .putString(KEY_PORT, "1082")
            .putString(KEY_MAX_CONN, "512")
            .putString(KEY_BUFFER, "16384")
            .putString(KEY_DEFAULT_TTL, "0")
            .putBoolean(KEY_NO_DOMAIN, false)
            .putBoolean(KEY_DESYNC_HTTP, true)
            .putBoolean(KEY_DESYNC_HTTPS, true)
            .putBoolean(KEY_DESYNC_UDP, true)
            .putString(KEY_METHOD, "oob")
            .putString(KEY_SPLIT_POS, "1")
            .putBoolean(KEY_SPLIT_HOST, false)
            .putString(KEY_FAKE_TTL, "8")
            .putString(KEY_FAKE_SNI, "www.iana.org")
            .putString(KEY_OOB_CHAR, "a")
            .putBoolean(KEY_HOST_MIXED, false)
            .putBoolean(KEY_DOMAIN_MIXED, false)
            .putBoolean(KEY_REMOVE_SPACES, false)
            .putBoolean(KEY_TLSREC, false)
            .putString(KEY_TLSREC_POS, "0")
            .putBoolean(KEY_TLSREC_SNI, false)
            .putString(KEY_HOSTS_MODE, "disable")
            .putString(KEY_HOSTS, "")
            .putBoolean(KEY_TFO, false)
            .putString(KEY_UDP_FAKE, "1")
            .putBoolean(KEY_DROP_SACK, false)
            .putString(KEY_FAKE_OFFSET, "0")
            .putString(KEY_TEST_SNI, "google.com")
            .putString(KEY_TEST_DELAY, "1")
            .putString(KEY_TEST_REQUESTS, "1")
            .putString(KEY_TEST_TIMEOUT, "5")
            .putString(KEY_TEST_CONCURRENCY, "10")
            .apply()
    }

    fun read(): ByeDpiSettings {
        fun str(key: String, fallback: String) = prefs.getString(key, fallback) ?: fallback
        fun int(key: String, fallback: Int) = str(key, fallback.toString()).toIntOrNull() ?: fallback
        fun bool(key: String, fallback: Boolean) = prefs.getBoolean(key, fallback)
        return ByeDpiSettings(
            mode = str(KEY_MODE, "ui"),
            cmdArgs = str(KEY_CMD, "-o1 -a1 -r-5+se"),
            ip = str(KEY_IP, "127.0.0.1"),
            port = int(KEY_PORT, 1082),
            maxConnections = int(KEY_MAX_CONN, 512),
            bufferSize = int(KEY_BUFFER, 16384),
            defaultTtl = int(KEY_DEFAULT_TTL, 0),
            noDomain = bool(KEY_NO_DOMAIN, false),
            desyncHttp = bool(KEY_DESYNC_HTTP, true),
            desyncHttps = bool(KEY_DESYNC_HTTPS, true),
            desyncUdp = bool(KEY_DESYNC_UDP, true),
            desyncMethod = str(KEY_METHOD, "oob"),
            splitPosition = int(KEY_SPLIT_POS, 1),
            splitAtHost = bool(KEY_SPLIT_HOST, false),
            fakeTtl = int(KEY_FAKE_TTL, 8),
            fakeSni = str(KEY_FAKE_SNI, "www.iana.org"),
            oobChar = str(KEY_OOB_CHAR, "a"),
            hostMixedCase = bool(KEY_HOST_MIXED, false),
            domainMixedCase = bool(KEY_DOMAIN_MIXED, false),
            hostRemoveSpaces = bool(KEY_REMOVE_SPACES, false),
            tlsRecordSplit = bool(KEY_TLSREC, false),
            tlsRecordSplitPosition = int(KEY_TLSREC_POS, 0),
            tlsRecordSplitAtSni = bool(KEY_TLSREC_SNI, false),
            hostsMode = str(KEY_HOSTS_MODE, "disable"),
            hosts = str(KEY_HOSTS, ""),
            tcpFastOpen = bool(KEY_TFO, false),
            udpFakeCount = int(KEY_UDP_FAKE, 1),
            dropSack = bool(KEY_DROP_SACK, false),
            fakeOffset = int(KEY_FAKE_OFFSET, 0),
            testSni = str(KEY_TEST_SNI, "google.com"),
            testDelaySec = int(KEY_TEST_DELAY, 1),
            testRequests = int(KEY_TEST_REQUESTS, 1),
            testTimeoutSec = int(KEY_TEST_TIMEOUT, 5),
            testConcurrency = int(KEY_TEST_CONCURRENCY, 10),
            testUseCustom = bool(KEY_TEST_USE_CUSTOM, false),
            testCustomCommands = str(KEY_TEST_CUSTOM_COMMANDS, ""),
        )
    }

    fun setMode(mode: String) {
        prefs.edit().putString(KEY_MODE, mode).apply()
    }

    fun setCommand(command: String) {
        prefs.edit().putString(KEY_MODE, "cmd").putString(KEY_CMD, command).apply()
    }

    fun resetDefaults() {
        prefs.edit().clear().apply()
        ensureDefaults()
    }

    fun history(): List<String> =
        (prefs.getString(KEY_HISTORY, "") ?: "").lineSequence().filter { it.isNotBlank() }.toList()

    fun addHistory(command: String) {
        val line = command.trim()
        if (line.isEmpty()) return
        val next = (listOf(line) + history().filterNot { it == line }).take(20)
        prefs.edit().putString(KEY_HISTORY, next.joinToString("\n")).apply()
    }

    fun removeHistory(command: String) {
        val next = history().filterNot { it == command }
        prefs.edit().putString(KEY_HISTORY, next.joinToString("\n")).apply()
    }

    fun startArgs(portOverride: Int? = null): Array<String> {
        val settings = read()
        return ByeDpiArgsBuilder.build(
            if (portOverride != null) settings.copy(port = portOverride) else settings,
        )
    }
}
