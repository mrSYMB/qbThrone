package io.nekohasekai.sagernet.bg.carrier

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.database.RouteManager
import io.nekohasekai.sagernet.database.SagerDatabase
import io.nekohasekai.sagernet.outbound.Outbound
import io.nekohasekai.sagernet.outbound.types.ByeDpi
import io.nekohasekai.sagernet.outbound.types.Chain
import io.nekohasekai.sagernet.outbound.types.Qwdtt

data class CarrierSpec(
    val profileId: Long,
    val profileName: String,
    val outbound: Outbound,
    val port: Int = defaultPort(outbound),
) {
    val label: String
        get() = "${outbound.displayType()} (${profileName.ifBlank { "profile $profileId" }})"

    companion object {
        fun defaultPort(outbound: Outbound): Int = when (outbound) {
            is ByeDpi -> outbound.serverPort
            is Qwdtt -> outbound.socksPort
            else -> 0
        }
    }
}

/**
 * Finds every carrier the running config can dial: preferring the exact profile IDs and
 * leased ports emitted by ConfigGenerator so disabled rules, front/landing proxies,
 * AutoSelector members and custom full configs stay in sync with sing-box.
 */
object CarrierPlan {

    /** The profile itself when it is one carrier (not a chain): its loopback SOCKS is the running exit. */
    fun directCarrier(profile: ProxyEntity): CarrierSpec? = when (val outbound = profile.outbound) {
        is ByeDpi, is Qwdtt -> {
            val port = CarrierRuntime.portFor(profile.id) ?: CarrierSpec.defaultPort(outbound)
            CarrierSpec(profile.id, profile.name.orEmpty(), outbound, port)
        }
        else -> null
    }

    /**
     * Collects carriers from the exact map ConfigGenerator built (`profileId -> loopbackPort`).
     * This is the primary path during VPN start so CarrierRuntime never diverges from sing-box.
     */
    fun collect(
        profile: ProxyEntity,
        carrierPorts: Map<Long, Int>,
        lookup: (Long) -> ProxyEntity? = { id ->
            if (id == profile.id) profile else SagerDatabase.proxyDao.getById(id)
        },
    ): List<CarrierSpec> {
        if (carrierPorts.isEmpty()) return emptyList()
        val specs = ArrayList<CarrierSpec>(carrierPorts.size)
        for ((id, port) in carrierPorts) {
            val entity = lookup(id) ?: continue
            val outbound = entity.outbound
            if (outbound is ByeDpi || outbound is Qwdtt) {
                specs.add(CarrierSpec(id, entity.name.orEmpty(), outbound, port))
            }
        }
        return specs
    }

    /** Fallback collector when no GeneratedConfig port map is available. */
    fun collect(profile: ProxyEntity): List<CarrierSpec> {
        val specs = LinkedHashMap<Long, CarrierSpec>()
        val seen = HashSet<Long>()

        fun visit(id: Long, depth: Int) {
            if (depth > 16 || !seen.add(id)) return
            val entity = if (id == profile.id) profile else SagerDatabase.proxyDao.getById(id) ?: return
            when (val outbound = entity.outbound) {
                is Chain -> outbound.list.forEach { visit(it, depth + 1) }
                is ByeDpi, is Qwdtt -> specs[id] = CarrierSpec(
                    id,
                    entity.name.orEmpty(),
                    outbound,
                )
                else -> Unit
            }
        }

        visit(profile.id, 0)
        val route = runCatching { RouteManager.routeFor(profile.groupId) }.getOrNull()
        if (route != null) {
            val active = route.copy().apply { rules.removeAll { it.disabled } }
            val ids = LinkedHashSet<Long>()
            ids.add(active.default_outbound_id)
            ids.addAll(active.usedOutboundIds())
            for (id in ids) {
                if (id > 0L) visit(id, 0)
            }
        }
        return specs.values.toList()
    }

    /** Two carriers cannot share a loopback port; ask the user to change one of them. */
    fun checkPorts(specs: List<CarrierSpec>) {
        val byPort = specs.groupBy { it.port }
        for ((port, owners) in byPort) {
            if (port <= 0) continue
            if (owners.size > 1) {
                error(
                    "Carriers share loopback port $port: " +
                        owners.joinToString(" and ") { it.label } +
                        ". Set different ports in the profiles.",
                )
            }
        }
    }
}
