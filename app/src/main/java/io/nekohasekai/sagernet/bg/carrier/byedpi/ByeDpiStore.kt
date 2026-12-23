package io.nekohasekai.sagernet.bg.carrier.byedpi

import android.content.Context

/** Parameters used to build a ciadpi argv or run the strategy tester. */
data class ByeDpiSettings(
    val mode: String = "cmd",
    val cmdArgs: String = "-o1 -a1 -r-5+se",
    val ip: String = "127.0.0.1",
    val port: Int = 1082,
    val maxConnections: Int = ByeDpiArgsBuilder.DEFAULT_MAX_CONNECTIONS,
    val disableUdp: Boolean = false,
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

/** SharedPreferences backing ByeDPI strategy tester settings and site lists. */
class ByeDpiStore(context: Context) {

    companion object {
        const val PREFS = "byedpi_carrier"

        private const val KEY_TEST_SNI = "test_sni"
        private const val KEY_TEST_DELAY = "test_delay"
        private const val KEY_TEST_REQUESTS = "test_requests"
        private const val KEY_TEST_TIMEOUT = "test_timeout"
        private const val KEY_TEST_CONCURRENCY = "test_concurrency"
        private const val KEY_TEST_USE_CUSTOM = "test_use_custom"
        private const val KEY_TEST_CUSTOM_COMMANDS = "test_custom_commands"
        const val KEY_SELECTED_LISTS = "selected_site_lists"
        const val KEY_CUSTOM_LISTS = "custom_site_lists"
        const val KEY_HIDDEN_LISTS = "hidden_site_lists"
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    init {
        ensureDefaults()
    }

    private fun ensureDefaults() {
        if (prefs.contains(KEY_TEST_SNI)) return
        prefs.edit()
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
            testSni = str(KEY_TEST_SNI, "google.com"),
            testDelaySec = int(KEY_TEST_DELAY, 1),
            testRequests = int(KEY_TEST_REQUESTS, 1),
            testTimeoutSec = int(KEY_TEST_TIMEOUT, 5),
            testConcurrency = int(KEY_TEST_CONCURRENCY, 10),
            testUseCustom = bool(KEY_TEST_USE_CUSTOM, false),
            testCustomCommands = str(KEY_TEST_CUSTOM_COMMANDS, ""),
        )
    }
}
