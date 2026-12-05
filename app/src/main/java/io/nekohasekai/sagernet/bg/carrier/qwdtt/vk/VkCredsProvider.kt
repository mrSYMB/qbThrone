package io.nekohasekai.sagernet.bg.carrier.qwdtt.vk

import android.content.Context
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PreparedCreds(
    val file: File,
    val hashes: List<String>,
)

/**
 * Produces vk_turn_creds.json for the qWDTT client: joins the configured
 * calls over the VK API and keeps a short-lived copy for reconnects.
 */
object VkCredsProvider {

    const val CREDS_FILE = "vk_turn_creds.json"
    private const val PREFS = "qwdtt_vk_creds"
    private const val KEY_AT = "creds_at"
    private const val KEY_HASHES = "creds_hashes"
    private const val MAX_AGE_MS = 3 * 60_000L
    private const val PARALLEL = 4

    fun parseHashes(raw: String): List<String> =
        raw.split(',', ';', '\n', '\r', ' ', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { stripVkUrl(it) }
            .filter { it.length >= 8 }
            .distinct()
            .take(10)

    fun credsFile(context: Context): File = File(context.filesDir, CREDS_FILE)

    fun isSignedIn(context: Context): Boolean = VkSession.hasSession(context)

    /**
     * Uses a fresh creds file when it covers all hashes; otherwise joins the
     * calls over the API. Returns only the calls that produced TURN creds.
     */
    suspend fun prepare(
        context: Context,
        hashes: List<String>,
        force: Boolean = false,
    ): Result<PreparedCreds> = withContext(Dispatchers.IO) {
        if (hashes.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Не заданы VK-хеши звонков"))
        }
        if (!VkSession.hasSession(context)) {
            return@withContext Result.failure(
                IllegalStateException("Нет входа в VK — откройте профиль qWDTT и войдите в VK"),
            )
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val file = credsFile(context)
        val cachedHashes = prefs.getString(KEY_HASHES, "").orEmpty()
            .split(',').filter { it.isNotBlank() }
        val cacheAge = System.currentTimeMillis() - prefs.getLong(KEY_AT, 0L)
        if (!force && file.isFile && cacheAge in 0..MAX_AGE_MS && cachedHashes.containsAll(hashes)) {
            return@withContext Result.success(PreparedCreds(file, hashes))
        }

        val creds = linkedMapOf<String, VkTurnCreds>()
        val errors = mutableListOf<String>()
        coroutineScope {
            val gate = Semaphore(PARALLEL)
            hashes.map { hash ->
                async {
                    gate.withPermit {
                        val result = VkApiJoin.join(context, hash)
                        synchronized(creds) {
                            result.getOrNull()?.let { creds[hash] = it }
                            result.exceptionOrNull()?.let { errors.add(it.message ?: "ошибка") }
                        }
                    }
                }
            }.awaitAll()
        }
        if (creds.isEmpty()) {
            val reason = errors.firstOrNull()?.take(160) ?: "неизвестная ошибка"
            Logs.w("QwdttVk: no TURN creds: $reason")
            return@withContext Result.failure(
                IllegalStateException("VK не выдал TURN: $reason"),
            )
        }
        write(file, creds)
        prefs.edit()
            .putLong(KEY_AT, System.currentTimeMillis())
            .putString(KEY_HASHES, creds.keys.joinToString(","))
            .apply()
        if (creds.size < hashes.size) {
            Logs.w("QwdttVk: ${hashes.size - creds.size} call(s) skipped")
        }
        Result.success(PreparedCreds(file, creds.keys.toList()))
    }

    private fun write(file: File, creds: Map<String, VkTurnCreds>) {
        val hashes = JSONObject()
        creds.forEach { (hash, value) ->
            hashes.put(
                hash,
                JSONObject()
                    .put("u", value.username)
                    .put("p", value.password)
                    .put("urls", JSONArray(value.urls)),
            )
        }
        file.writeText(JSONObject().put("hashes", hashes).toString())
    }

    fun clear(context: Context) {
        credsFile(context).delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
