package io.nekohasekai.sagernet.bg.carrier.byedpi

import android.content.Context
import io.nekohasekai.sagernet.ktx.Logs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ByeDpiSiteList(
    val id: String,
    val name: String,
    val domains: List<String>,
    val builtIn: Boolean,
    val active: Boolean,
)

/**
 * Built-in proxytest site lists plus user lists. Selection and hidden ids live
 * in the same SharedPreferences as the rest of the ByeDPI settings.
 */
object ByeDpiSiteLists {

    private const val DEFAULT_SELECTED = "youtube,googlevideo"

    private val BUILT_INS = linkedMapOf(
        "cloudflare" to "proxytest_cloudflare.sites",
        "discord" to "proxytest_discord.sites",
        "general" to "proxytest_general.sites",
        "googlevideo" to "proxytest_googlevideo.sites",
        "social" to "proxytest_social.sites",
        "telegram" to "proxytest_telegram.sites",
        "turkiye" to "proxytest_türkiye.sites",
        "youtube" to "proxytest_youtube.sites",
    )

    private val NAMES = mapOf(
        "cloudflare" to "Cloudflare",
        "discord" to "Discord",
        "general" to "General",
        "googlevideo" to "GoogleVideo",
        "social" to "Social",
        "telegram" to "Telegram",
        "turkiye" to "Türkiye",
        "youtube" to "YouTube",
    )

    private fun prefs(context: Context) =
        context.getSharedPreferences(ByeDpiStore.PREFS, Context.MODE_PRIVATE)

    fun selectedIds(context: Context): Set<String> {
        val prefs = prefs(context)
        if (!prefs.contains(ByeDpiStore.KEY_SELECTED_LISTS)) {
            return DEFAULT_SELECTED.split(',').toSet()
        }
        return (prefs.getString(ByeDpiStore.KEY_SELECTED_LISTS, "") ?: "")
            .split(',').filter { it.isNotBlank() }.toSet()
    }

    private fun setSelectedIds(context: Context, ids: Set<String>) {
        prefs(context).edit()
            .putString(ByeDpiStore.KEY_SELECTED_LISTS, ids.joinToString(","))
            .apply()
    }

    private fun hiddenIds(context: Context): Set<String> =
        (prefs(context).getString(ByeDpiStore.KEY_HIDDEN_LISTS, "") ?: "")
            .split(',').filter { it.isNotBlank() }.toSet()

    private fun setHiddenIds(context: Context, ids: Set<String>) {
        prefs(context).edit()
            .putString(ByeDpiStore.KEY_HIDDEN_LISTS, ids.joinToString(","))
            .apply()
    }

    private fun customLists(context: Context): List<ByeDpiSiteList> {
        val raw = prefs(context).getString(ByeDpiStore.KEY_CUSTOM_LISTS, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val domains = obj.optJSONArray("domains")?.let { items ->
                        buildList {
                            for (j in 0 until items.length()) {
                                items.optString(j).trim().takeIf { it.isNotEmpty() }?.let(::add)
                            }
                        }
                    } ?: emptyList()
                    add(
                        ByeDpiSiteList(
                            id = id,
                            name = obj.optString("name").ifBlank { id },
                            domains = domains,
                            builtIn = false,
                            active = false,
                        ),
                    )
                }
            }
        }.onFailure { Logs.w("ByeDPI site lists: ${it.message}") }.getOrDefault(emptyList())
    }

    private fun saveCustomLists(context: Context, lists: List<ByeDpiSiteList>) {
        val array = JSONArray()
        for (list in lists) {
            array.put(
                JSONObject()
                    .put("id", list.id)
                    .put("name", list.name)
                    .put("domains", JSONArray(list.domains)),
            )
        }
        prefs(context).edit().putString(ByeDpiStore.KEY_CUSTOM_LISTS, array.toString()).apply()
    }

    private fun builtInDomains(context: Context, file: String): List<String> {
        val remote = File(File(context.filesDir, "byedpi"), file)
        val text = runCatching {
            if (remote.isFile) remote.readText() else {
                context.assets.open("byedpi/$file").bufferedReader().use { it.readText() }
            }
        }.getOrElse {
            Logs.w("ByeDPI site list $file: ${it.message}")
            ""
        }
        return text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    }

    fun lists(context: Context): List<ByeDpiSiteList> {
        val selected = selectedIds(context)
        val hidden = hiddenIds(context)
        val builtIn = BUILT_INS.mapNotNull { (id, file) ->
            if (id in hidden) return@mapNotNull null
            ByeDpiSiteList(
                id = id,
                name = NAMES[id] ?: id.replaceFirstChar { it.uppercase() },
                domains = builtInDomains(context, file),
                builtIn = true,
                active = id in selected,
            )
        }
        val custom = customLists(context).map { it.copy(active = it.id in selected) }
        return (builtIn + custom).sortedBy { it.name.lowercase() }
    }

    fun activeDomains(context: Context): List<String> =
        lists(context).filter { it.active }.flatMap { it.domains }.distinct()

    fun selectedNames(context: Context): String =
        lists(context).filter { it.active }.joinToString(", ") { it.name }

    fun toggle(context: Context, id: String) {
        val selected = selectedIds(context).toMutableSet()
        if (!selected.remove(id)) selected.add(id)
        setSelectedIds(context, selected)
    }

    fun addCustom(context: Context, name: String, domains: List<String>): Boolean {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || domains.isEmpty()) return false
        val lists = customLists(context).toMutableList()
        val base = "custom_" + cleanName.lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "list" }
        var id = base
        var suffix = 2
        while (lists.any { it.id == id } || BYE_DPI_BUILT_IN_IDS.contains(id)) {
            id = "${base}_${suffix++}"
        }
        lists.add(ByeDpiSiteList(id, cleanName, domains.distinct(), builtIn = false, active = false))
        saveCustomLists(context, lists)
        setSelectedIds(context, selectedIds(context) + id)
        return true
    }

    fun updateCustom(context: Context, id: String, name: String, domains: List<String>): Boolean {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || domains.isEmpty()) return false
        val lists = customLists(context).toMutableList()
        val index = lists.indexOfFirst { it.id == id }
        if (index < 0) return false
        lists[index] = lists[index].copy(name = cleanName, domains = domains.distinct())
        saveCustomLists(context, lists)
        return true
    }

    fun delete(context: Context, id: String) {
        val lists = customLists(context).toMutableList()
        if (lists.removeAll { it.id == id }) {
            saveCustomLists(context, lists)
        } else {
            setHiddenIds(context, hiddenIds(context) + id)
        }
        setSelectedIds(context, selectedIds(context) - id)
    }

    fun reset(context: Context) {
        prefs(context).edit()
            .remove(ByeDpiStore.KEY_SELECTED_LISTS)
            .remove(ByeDpiStore.KEY_HIDDEN_LISTS)
            .apply()
    }

    fun refresh(context: Context): Result<Int> = ByeDpiAssets.update(context)

    private val BYE_DPI_BUILT_IN_IDS = BUILT_INS.keys
}
