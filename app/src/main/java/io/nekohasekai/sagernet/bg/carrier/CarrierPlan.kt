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
) {
    val port: Int
        get() = when (val ob = outbound) {
            is ByeDpi -> ob.serverPort
            is Qwdtt -> ob.socksPort
            else -> 0
        }

    val label: String
        get() = "${outbound.displayType()} (${profileName.ifBlank { "profile $profileId" }})"
}

/**
 * Finds every carrier the running config can dial: the selected profile, its
 * chain hops, and the profiles named by the active route.
 */
object CarrierPlan {

    /**
     * The carrier profile itself, when it is not a chain. Its loopback SOCKS is the running exit,
     * so it is the endpoint a latency probe can dial directly.
     */
    fun directCarrier(profile: ProxyEntity): CarrierSpec? = when (val outbound = profile.outbound) {
        is ByeDpi, is Qwdtt -> CarrierSpec(profile.id, profile.name.orEmpty(), outbound)
        else -> null
    }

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
            val ids = LinkedHashSet<Long>()
            ids.add(route.default_outbound_id)
            ids.addAll(route.usedOutboundIds())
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
