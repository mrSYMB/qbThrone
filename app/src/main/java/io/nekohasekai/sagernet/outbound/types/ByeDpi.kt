package io.nekohasekai.sagernet.outbound.types

import android.content.Context
import io.nekohasekai.sagernet.bg.carrier.byedpi.ByeDpiArgsBuilder
import io.nekohasekai.sagernet.bg.carrier.byedpi.ByeDpiSettings
import io.nekohasekai.sagernet.outbound.BuildContext
import io.nekohasekai.sagernet.outbound.BuildResult
import io.nekohasekai.sagernet.outbound.Outbound
import io.nekohasekai.sagernet.outbound.json.JsonObject
import io.nekohasekai.sagernet.outbound.link.LinkBuilder
import io.nekohasekai.sagernet.outbound.link.LinkParser

/**
 * A local ByeDPI SOCKS proxy.
 *
 * ByeDPI does not talk to a remote server: the app starts the bundled
 * ciadpi engine on a loopback port, and sing-box reaches it through a plain
 * SOCKS outbound. All strategy settings belong to this profile.
 */
class ByeDpi : Outbound("byedpi") {

    @JvmField var mode: String = "cmd"
    @JvmField var args: String = "-o1 -a1 -r-5+se"
    @JvmField var maxConnections: Int = ByeDpiArgsBuilder.DEFAULT_MAX_CONNECTIONS
    @JvmField var disableUdp: Boolean = false
    @JvmField var bufferSize: Int = 16384
    @JvmField var defaultTtl: Int = 0
    @JvmField var noDomain: Boolean = false

    @JvmField var desyncHttp: Boolean = true
    @JvmField var desyncHttps: Boolean = true
    @JvmField var desyncUdp: Boolean = true
    @JvmField var desyncMethod: String = "oob"
    @JvmField var splitPosition: Int = 1
    @JvmField var splitAtHost: Boolean = false
    @JvmField var fakeTtl: Int = 8
    @JvmField var fakeSni: String = "www.iana.org"
    @JvmField var fakeOffset: Int = 0
    @JvmField var oobChar: String = "a"
    @JvmField var hostMixedCase: Boolean = false
    @JvmField var domainMixedCase: Boolean = false
    @JvmField var hostRemoveSpaces: Boolean = false
    @JvmField var tlsRecordSplit: Boolean = false
    @JvmField var tlsRecordSplitPosition: Int = 0
    @JvmField var tlsRecordSplitAtSni: Boolean = false
    @JvmField var hostsMode: String = "disable"
    @JvmField var hosts: String = ""
    @JvmField var tcpFastOpen: Boolean = false
    @JvmField var udpFakeCount: Int = 1
    @JvmField var dropSack: Boolean = false

    init {
        server = "127.0.0.1"
        serverPort = 1082
    }

    override fun displayType(): String = "ByeDPI"

    override fun hasServerEndpoint(): Boolean = false

    override fun build(ctx: BuildContext): BuildResult {
        if (serverPort !in 1..65535) {
            return BuildResult(JsonObject(), "ByeDPI local port must be between 1 and 65535")
        }
        val obj = JsonObject()
        obj["type"] = "socks"
        obj["server"] = "127.0.0.1"
        obj["server_port"] = serverPort
        if (disableUdp) obj["network"] = "tcp"
        return BuildResult(obj)
    }

    override fun parseFromJson(obj: JsonObject): Boolean {
        if (obj.string("type") != "byedpi") return false
        super.parseFromJson(obj)
        if (obj.contains("mode")) mode = obj.string("mode")
        if (obj.contains("args")) args = obj.string("args")
        if (obj.contains("max_connections")) maxConnections = obj.int("max_connections")
        if (obj.contains("disable_udp")) disableUdp = obj.bool("disable_udp")
        if (obj.contains("buffer_size")) bufferSize = obj.int("buffer_size")
        if (obj.contains("default_ttl")) defaultTtl = obj.int("default_ttl")
        if (obj.contains("no_domain")) noDomain = obj.bool("no_domain")
        if (obj.contains("desync_http")) desyncHttp = obj.bool("desync_http")
        if (obj.contains("desync_https")) desyncHttps = obj.bool("desync_https")
        if (obj.contains("desync_udp")) desyncUdp = obj.bool("desync_udp")
        if (obj.contains("desync_method")) desyncMethod = obj.string("desync_method")
        if (obj.contains("split_position")) splitPosition = obj.int("split_position")
        if (obj.contains("split_at_host")) splitAtHost = obj.bool("split_at_host")
        if (obj.contains("fake_ttl")) fakeTtl = obj.int("fake_ttl")
        if (obj.contains("fake_sni")) fakeSni = obj.string("fake_sni")
        if (obj.contains("fake_offset")) fakeOffset = obj.int("fake_offset")
        if (obj.contains("oob_char")) oobChar = obj.string("oob_char")
        if (obj.contains("host_mixed_case")) hostMixedCase = obj.bool("host_mixed_case")
        if (obj.contains("domain_mixed_case")) domainMixedCase = obj.bool("domain_mixed_case")
        if (obj.contains("host_remove_spaces")) hostRemoveSpaces = obj.bool("host_remove_spaces")
        if (obj.contains("tls_record_split")) tlsRecordSplit = obj.bool("tls_record_split")
        if (obj.contains("tls_record_split_position")) {
            tlsRecordSplitPosition = obj.int("tls_record_split_position")
        }
        if (obj.contains("tls_record_split_at_sni")) {
            tlsRecordSplitAtSni = obj.bool("tls_record_split_at_sni")
        }
        if (obj.contains("hosts_mode")) hostsMode = obj.string("hosts_mode")
        if (obj.contains("hosts")) hosts = obj.string("hosts")
        if (obj.contains("tcp_fast_open")) tcpFastOpen = obj.bool("tcp_fast_open")
        if (obj.contains("udp_fake_count")) udpFakeCount = obj.int("udp_fake_count")
        if (obj.contains("drop_sack")) dropSack = obj.bool("drop_sack")
        server = "127.0.0.1"
        return true
    }

    override fun exportToJson(): JsonObject {
        val obj = JsonObject()
        obj["type"] = "byedpi"
        obj.merge(baseExportToJson())
        obj["mode"] = mode
        if (args.isNotEmpty()) obj["args"] = args
        obj["max_connections"] = maxConnections
        if (disableUdp) obj["disable_udp"] = true
        obj["buffer_size"] = bufferSize
        obj["default_ttl"] = defaultTtl
        obj["no_domain"] = noDomain
        obj["desync_http"] = desyncHttp
        obj["desync_https"] = desyncHttps
        obj["desync_udp"] = desyncUdp
        obj["desync_method"] = desyncMethod
        obj["split_position"] = splitPosition
        obj["split_at_host"] = splitAtHost
        obj["fake_ttl"] = fakeTtl
        obj["fake_sni"] = fakeSni
        obj["fake_offset"] = fakeOffset
        obj["oob_char"] = oobChar
        obj["host_mixed_case"] = hostMixedCase
        obj["domain_mixed_case"] = domainMixedCase
        obj["host_remove_spaces"] = hostRemoveSpaces
        obj["tls_record_split"] = tlsRecordSplit
        obj["tls_record_split_position"] = tlsRecordSplitPosition
        obj["tls_record_split_at_sni"] = tlsRecordSplitAtSni
        obj["hosts_mode"] = hostsMode
        if (hosts.isNotEmpty()) obj["hosts"] = hosts
        obj["tcp_fast_open"] = tcpFastOpen
        obj["udp_fake_count"] = udpFakeCount
        obj["drop_sack"] = dropSack
        return obj
    }

    override fun parseFromLink(link: String): Boolean {
        val url = LinkParser.parse(link)
        if (!url.isValid) return false
        server = "127.0.0.1"
        serverPort = url.port(1082).coerceIn(1, 65535)
        if (url.query.has("args")) args = url.query.value("args")
        if (url.query.value("mode").isNotEmpty()) mode = url.query.value("mode")
        if (url.query.has("disable_udp")) {
            val raw = url.query.value("disable_udp")
            disableUdp = raw == "1" || raw.equals("true", ignoreCase = true)
        }
        url.fragment?.let { name = it }
        return true
    }

    override fun exportToLink(): String {
        val url = LinkBuilder("byedpi")
        url.host = "127.0.0.1"
        url.port = serverPort
        if (name.isNotEmpty()) url.fragment = name
        if (mode.isNotEmpty()) url.addQueryItem("mode", mode)
        if (args.isNotEmpty()) url.addQueryItem("args", args)
        if (disableUdp) url.addQueryItem("disable_udp", "1")
        return url.build()
    }

    /** The argv passed to ciadpi. The loopback listener is always ours. */
    fun startArgs(
        context: Context,
        portOverride: Int = serverPort,
        pidFile: String? = null,
    ): Array<String> =
        ByeDpiArgsBuilder.build(
            ByeDpiSettings(
                mode = mode,
                cmdArgs = args,
                ip = "127.0.0.1",
                port = portOverride,
                maxConnections = maxConnections,
                disableUdp = disableUdp,
                bufferSize = bufferSize,
                defaultTtl = defaultTtl,
                noDomain = noDomain,
                desyncHttp = desyncHttp,
                desyncHttps = desyncHttps,
                desyncUdp = desyncUdp,
                desyncMethod = desyncMethod,
                splitPosition = splitPosition,
                splitAtHost = splitAtHost,
                fakeTtl = fakeTtl,
                fakeSni = fakeSni,
                fakeOffset = fakeOffset,
                oobChar = oobChar,
                hostMixedCase = hostMixedCase,
                domainMixedCase = domainMixedCase,
                hostRemoveSpaces = hostRemoveSpaces,
                tlsRecordSplit = tlsRecordSplit,
                tlsRecordSplitPosition = tlsRecordSplitPosition,
                tlsRecordSplitAtSni = tlsRecordSplitAtSni,
                hostsMode = hostsMode,
                hosts = hosts,
                tcpFastOpen = tcpFastOpen,
                udpFakeCount = udpFakeCount,
                dropSack = dropSack,
            ),
            pidFile = pidFile,
        )
}
