package io.nekohasekai.sagernet.bg.carrier.byedpi

import android.content.Context
import io.nekohasekai.sagernet.ktx.Logs
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** Strategy/site assets with a remote refresh that does not require an APK update. */
object ByeDpiAssets {

    private const val BASE = "https://raw.githubusercontent.com/romanvht/ByeByeDPI/master/app/src/main/assets/"
    private val SITE_FILES = listOf(
        "proxytest_general.sites",
        "proxytest_youtube.sites",
        "proxytest_telegram.sites",
        "proxytest_discord.sites",
        "proxytest_cloudflare.sites",
        "proxytest_googlevideo.sites",
        "proxytest_social.sites",
        "proxytest_türkiye.sites",
    )
    private const val STRATEGY_FILE = "proxytest_strategies.list"
    private const val DIR = "byedpi"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun dir(context: Context): File =
        File(context.filesDir, DIR).apply { mkdirs() }

    fun strategies(context: Context): List<String> {
        val remote = File(dir(context), STRATEGY_FILE)
        val text = if (remote.isFile) remote.readText() else {
            context.assets.open("$DIR/$STRATEGY_FILE").bufferedReader().use { it.readText() }
        }
        return text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    }

    fun sites(context: Context): List<String> =
        SITE_FILES.flatMap { name ->
            val remote = File(dir(context), name)
            val text = if (remote.isFile) remote.readText() else {
                context.assets.open("$DIR/$name").bufferedReader().use { it.readText() }
            }
            text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        }.distinct()

    fun update(context: Context): Result<Int> = runCatching {
        val target = dir(context)
        var count = 0
        for (name in listOf(STRATEGY_FILE) + SITE_FILES) {
            val request = Request.Builder().url(BASE + name).build()
            val text = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code} for $name")
                response.body?.string() ?: error("empty $name")
            }
            if (text.isBlank()) error("empty $name")
            File(target, name).writeText(text)
            if (name == STRATEGY_FILE) {
                count = text.lineSequence().count { it.trim().isNotEmpty() }
            }
        }
        count
    }.onFailure { Logs.w("ByeDPI asset update failed: ${it.message}") }
}
