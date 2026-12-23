package io.nekohasekai.sagernet.bg.carrier

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.outbound.BuildContext
import io.nekohasekai.sagernet.outbound.Outbound
import io.nekohasekai.sagernet.outbound.config.ConfigGenerator
import io.nekohasekai.sagernet.outbound.config.GeneratorSettings
import io.nekohasekai.sagernet.outbound.config.ProfileProvider
import io.nekohasekai.sagernet.outbound.config.RoutingInput
import io.nekohasekai.sagernet.outbound.types.ByeDpi
import io.nekohasekai.sagernet.outbound.types.Socks
import io.nekohasekai.sagernet.route.OutboundIds
import io.nekohasekai.sagernet.route.RouteProfile
import io.nekohasekai.sagernet.route.RouteRule
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ByeDpiConfigIntegrationTest {

    private fun provider(map: Map<Long, Outbound>) = object : ProfileProvider {
        override fun get(id: Long): Outbound? = map[id]
    }

    @Test
    fun `direct ByeDPI profile skips proxy detour on dns-remote and adds resolve rule`() {
        val byedpi = ByeDpi().apply {
            name = "ByeDPI"
            serverPort = 1082
            disableUdp = true
        }
        val route = RouteProfile().apply {
            default_outbound_id = OutboundIds.PROXY
        }
        val gen = ConfigGenerator(
            profiles = provider(mapOf(10L to byedpi)),
            settings = GeneratorSettings(enableDnsRouting = true, resolveDomainStrategy = "", dnsQueryTimeout = "5s", dnsOptimistic = false),
            buildContext = BuildContext.DEFAULT,
            routing = RoutingInput(profile = route, catalog = RoutingInput.DEFAULT.catalog),
        )
        val built = gen.build(10L)
        assertTrue(built.error ?: "", built.ok)
        assertEquals(mapOf(10L to 1082), built.carrierPorts)

        val core = JSONObject(built.coreConfig)
        val dnsServers = core.getJSONObject("dns").getJSONArray("servers")
        var foundRemote = false
        for (i in 0 until dnsServers.length()) {
            val server = dnsServers.getJSONObject(i)
            if (server.optString("tag") == "dns-remote") {
                foundRemote = true
                assertFalse("dns-remote must not detour through ByeDPI", server.has("detour"))
            }
        }
        assertTrue(foundRemote)

        val routeRules = core.getJSONObject("route").getJSONArray("rules")
        var hasResolve = false
        for (i in 0 until routeRules.length()) {
            if (routeRules.getJSONObject(i).optString("action") == "resolve") {
                hasResolve = true
                break
            }
        }
        assertTrue("sing-box must resolve domains before dialing single-threaded ciadpi", hasResolve)

        val outbounds = core.getJSONArray("outbounds")
        var foundProxy = false
        for (i in 0 until outbounds.length()) {
            val ob = outbounds.getJSONObject(i)
            if (ob.optString("tag") == "proxy") {
                foundProxy = true
                assertEquals("socks", ob.optString("type"))
                assertEquals(1082, ob.optInt("server_port"))
                assertEquals("tcp", ob.optString("network"))
            }
        }
        assertTrue(foundProxy)
    }

    @Test
    fun `two ByeDPI route outbounds sharing port 1082 get distinct leased ports and direct DNS`() {
        val mainProxy = Socks().apply {
            name = "NL"
            server = "5.255.99.51"
            serverPort = 1080
        }
        val byedpiWifi = ByeDpi().apply {
            name = "ByeDPI WiFi"
            serverPort = 1082
        }
        val byedpiLte = ByeDpi().apply {
            name = "ByeDPI LTE"
            serverPort = 1082
        }
        val disabledByeDpi = ByeDpi().apply {
            name = "ByeDPI Disabled"
            serverPort = 1082
        }
        val route = RouteProfile().apply {
            default_outbound_id = OutboundIds.PROXY
            rules = mutableListOf(
                RouteRule().apply {
                    name = "YouTube WiFi"
                    action = "route"
                    outbound_id = 20L
                    domain_suffix = mutableListOf("youtube.com")
                    network_type = mutableListOf("wifi")
                },
                RouteRule().apply {
                    name = "Instagram"
                    action = "route"
                    outbound_id = 30L
                    domain_suffix = mutableListOf("instagram.com")
                },
                RouteRule().apply {
                    name = "Disabled rule"
                    action = "route"
                    outbound_id = 40L
                    domain_suffix = mutableListOf("example.com")
                    disabled = true
                },
            )
        }
        val gen = ConfigGenerator(
            profiles = provider(mapOf(1L to mainProxy, 20L to byedpiWifi, 30L to byedpiLte, 40L to disabledByeDpi)),
            settings = GeneratorSettings(enableDnsRouting = true, dnsQueryTimeout = "5s", dnsOptimistic = false),
            buildContext = BuildContext.DEFAULT,
            routing = RoutingInput(profile = route, catalog = RoutingInput.DEFAULT.catalog),
        )
        val built = gen.build(1L)
        assertTrue(built.error ?: "", built.ok)
        assertEquals(setOf(20L, 30L), built.carrierPorts.keys)
        assertFalse("Disabled ByeDPI rule must not be started", 40L in built.carrierPorts)
        assertNotEquals(built.carrierPorts[20L], built.carrierPorts[30L])

        // DNS rules must route ByeDPI domains via dns-direct, not foreign dns-remote
        val dnsRules = JSONObject(built.coreConfig).getJSONObject("dns").getJSONArray("rules")
        val dnsText = dnsRules.toString()
        assertTrue(dnsText.contains("instagram.com"))
        assertTrue(dnsText.contains("youtube.com"))
        assertTrue(dnsText.contains("dns-direct"))

        // CarrierPlan.collect uses exact generated ports
        val p1 = ProxyEntity(id = 1L).apply { putOutbound(mainProxy) }
        val p20 = ProxyEntity(id = 20L).apply { putOutbound(byedpiWifi) }
        val p30 = ProxyEntity(id = 30L).apply { putOutbound(byedpiLte) }
        val specs = CarrierPlan.collect(p1, built.carrierPorts) { id ->
            when (id) {
                20L -> p20
                30L -> p30
                else -> null
            }
        }
        assertEquals(2, specs.size)
        CarrierPlan.checkPorts(specs)
    }

    @Test
    fun `ByeDpi validates port and preserves default args on link without args param`() {
        val invalid = ByeDpi().apply { serverPort = 0 }
        assertFalse(invalid.build(BuildContext.DEFAULT).ok)

        val parsed = ByeDpi()
        assertTrue(parsed.parseFromLink("byedpi://127.0.0.1:1085?disable_udp=1#MyDPI"))
        assertEquals(1085, parsed.serverPort)
        assertTrue(parsed.disableUdp)
        assertEquals("-o1 -a1 -r-5+se", parsed.args)
        assertEquals("MyDPI", parsed.name)

        val roundtrip = ByeDpi()
        assertTrue(roundtrip.parseFromJson(parsed.exportToJson()))
        assertTrue(roundtrip.disableUdp)
        assertEquals(2048, roundtrip.maxConnections)
        assertNull(roundtrip.build(BuildContext.DEFAULT).error.takeIf { it.isNotEmpty() })
    }
    @Test
    fun `routeRuleOrigins stays aligned with route rules and conditional DNS preserves order`() {
        val mainProxy = Socks().apply {
            name = "NL"
            server = "5.255.99.51"
            serverPort = 1080
        }
        val byedpi = ByeDpi().apply {
            name = "ByeDPI"
            serverPort = 1082
        }
        val route = RouteProfile().apply {
            default_outbound_id = OutboundIds.PROXY
            rules = mutableListOf(
                RouteRule().apply {
                    name = "YouTube WiFi ByeDPI"
                    action = "route"
                    outbound_id = 20L
                    domain_suffix = mutableListOf("youtube.com")
                    network_type = mutableListOf("wifi")
                },
                RouteRule().apply {
                    name = "Proxy WiFi fallback"
                    action = "route"
                    outbound_id = OutboundIds.PROXY
                    domain_suffix = mutableListOf("google.com")
                    network_type = mutableListOf("wifi")
                },
            )
        }
        val gen = ConfigGenerator(
            profiles = provider(mapOf(1L to mainProxy, 20L to byedpi)),
            settings = GeneratorSettings(enableDnsRouting = true, resolveDomainStrategy = "", dnsQueryTimeout = "5s", dnsOptimistic = false),
            buildContext = BuildContext.DEFAULT,
            routing = RoutingInput(profile = route, catalog = RoutingInput.DEFAULT.catalog),
        )
        val built = gen.build(1L)
        assertTrue(built.error ?: "", built.ok)
        val core = JSONObject(built.coreConfig)
        val routeRules = core.getJSONObject("route").getJSONArray("rules")
        assertEquals(routeRules.length(), built.routeRuleOrigins.size)

        val dnsRules = core.getJSONObject("dns").getJSONArray("rules")
        var ytIdx = -1
        var gIdx = -1
        for (i in 0 until dnsRules.length()) {
            val txt = dnsRules.getJSONObject(i).toString()
            if (ytIdx < 0 && "youtube.com" in txt && "dns-direct" in txt) ytIdx = i
            if (gIdx < 0 && "google.com" in txt && "dns-remote" in txt) gIdx = i
        }
        assertTrue("youtube.com must precede google.com in conditional DNS", ytIdx in 0 until gIdx)
    }
}
