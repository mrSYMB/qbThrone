package io.nekohasekai.sagernet.bg.carrier.qwdtt.vk

import android.content.Context
import android.webkit.CookieManager
import io.nekohasekai.sagernet.ktx.Logs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class VkTurnCreds(
    val username: String,
    val password: String,
    val urls: List<String>,
)

/** VK session, web access token and TURN credential helpers. */
object VkSession {

    private const val TAG = "QwdttVk"
    private const val PREFS = "qwdtt_vk"
    private const val KEY_TOKEN = "access_token"
    private const val KEY_TOKEN_AT = "access_token_at"
    private const val WEB_APP_ID = "6287487"
    private const val TOKEN_TTL_MS = 6 * 60 * 60_000L
    private const val TOKEN_FILE = "vk_access_token"
    private const val COOKIE_FILE = "vk_cookies.txt"
    private val tokenLock = Any()

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * A session is usable when cookies exist in the UI process or when the
     * token file written by the UI process is still fresh. The qWDTT carrier
     * runs in the :bg process, where WebView cookies are not reliable, so the
     * token file is the cross-process source of truth.
     */
    fun hasSession(context: Context): Boolean {
        val token = currentToken(context)
        if (token != null && System.currentTimeMillis() - token.second < TOKEN_TTL_MS) {
            return true
        }
        return remixsid().isNotBlank() || persistedCookies(context).isNotBlank()
    }

    fun remixsid(): String {
        val cm = CookieManager.getInstance()
        val raw = listOf(
            cm.getCookie("https://vk.com"),
            cm.getCookie("https://vk.ru"),
            cm.getCookie("https://m.vk.com"),
            cm.getCookie("https://m.vk.ru"),
            cm.getCookie("https://id.vk.com"),
            cm.getCookie("https://id.vk.ru"),
        ).filterNotNull().joinToString(";")
        return raw.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("remixsid=") }
            ?.removePrefix("remixsid=")
            ?.trim()
            .orEmpty()
    }

    fun cookieHeader(): String {
        val cm = CookieManager.getInstance()
        val domains = listOf(
            "https://vk.com",
            "https://vk.ru",
            "https://m.vk.com",
            "https://m.vk.ru",
            "https://login.vk.com",
            "https://oauth.vk.com",
            "https://id.vk.com",
            "https://id.vk.ru",
        )
        return domains.flatMap { domain ->
            cm.getCookie(domain)?.split(";")?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?: emptyList()
        }.distinct().joinToString("; ")
    }

    fun clear(context: Context) {
        val cm = CookieManager.getInstance()
        cm.removeAllCookies(null)
        cm.flush()
        prefs(context).edit().clear().apply()
        runCatching { tokenFile(context).delete() }
        runCatching { cookieFile(context).delete() }
    }

    /** Copies the UI process WebView cookies to the cross-process file. */
    fun persistCookies(context: Context) {
        writeCookies(context, cookieHeader())
    }

    /** Cached API token, refreshed through login.vk.ru as the web client does. */
    suspend fun token(context: Context, forceRefresh: Boolean = false): String? =
        withContext(Dispatchers.IO) {
            val current = currentToken(context)
            if (!forceRefresh && current != null &&
                System.currentTimeMillis() - current.second < TOKEN_TTL_MS
            ) {
                return@withContext current.first
            }
            val fresh = runCatching { webToken(context) }
                .onFailure { Logs.w("$TAG: web_token failed: ${it.javaClass.simpleName}") }
                .getOrNull()
            if (fresh != null) {
                writeToken(context, fresh)
                writeCookies(context, cookieHeader())
                Logs.i("$TAG: web token ok")
                return@withContext fresh
            }
            if (!forceRefresh && current != null &&
                System.currentTimeMillis() - current.second < TOKEN_TTL_MS
            ) {
                return@withContext current.first
            }
            // A stale token may still be accepted; VK answers code 5 and the caller retries with refresh.
            if (!forceRefresh) current?.let { return@withContext it.first }
            null
        }

    private fun tokenFile(context: Context) = File(context.filesDir, TOKEN_FILE)
    private fun cookieFile(context: Context) = File(context.filesDir, COOKIE_FILE)

    private fun persistedCookies(context: Context): String = runCatching {
        cookieFile(context).takeIf { it.isFile }?.readText()?.trim().orEmpty()
    }.getOrDefault("")

    private fun writeCookies(context: Context, cookies: String) {
        if (cookies.isBlank()) return
        runCatching {
            val file = cookieFile(context)
            val temp = File(file.parentFile, "$COOKIE_FILE.tmp")
            temp.writeText(cookies)
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
        }
    }

    /** Migrates the 25-minute SharedPreferences token of older builds to the cross-process file. */
    private fun currentToken(context: Context): Pair<String, Long>? {
        readToken(context)?.let { return it }
        val legacy = prefs(context)
        val token = legacy.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return null
        val at = legacy.getLong(KEY_TOKEN_AT, 0L)
        if (at <= 0L) return null
        writeToken(context, token)
        legacy.edit().remove(KEY_TOKEN).remove(KEY_TOKEN_AT).apply()
        return token to at
    }

    private fun readToken(context: Context): Pair<String, Long>? = synchronized(tokenLock) {
        val file = tokenFile(context)
        if (!file.isFile) return@synchronized null
        runCatching {
            val lines = file.readText().lineSequence().map { it.trim() }.toList()
            val token = lines.getOrNull(0).orEmpty()
            val at = lines.getOrNull(1)?.toLongOrNull() ?: 0L
            if (token.isBlank() || at <= 0L) null else token to at
        }.getOrNull()
    }

    private fun writeToken(context: Context, token: String) = synchronized(tokenLock) {
        val file = tokenFile(context)
        val temp = File(file.parentFile, "$TOKEN_FILE.tmp")
        temp.writeText("$token\n${System.currentTimeMillis()}\n")
        if (!temp.renameTo(file)) {
            file.delete()
            temp.renameTo(file)
        }
    }

    private fun webToken(context: Context): String? {
        val ua = android.webkit.WebSettings.getDefaultUserAgent(context)
        val cm = CookieManager.getInstance()
        for (domain in listOf("vk.ru", "vk.com")) {
            val cookies = cm.getCookie("https://login.$domain/").orEmpty()
                .ifBlank { persistedCookies(context) }
            if (cookies.isBlank()) continue
            val form = FormBody.Builder()
                .add("version", "1")
                .add("app_id", WEB_APP_ID)
                .add("access_token", "")
                .build()
            val request = Request.Builder()
                .url("https://login.$domain/?act=web_token")
                .header("Cookie", cookies)
                .header("User-Agent", ua)
                .header("Origin", "https://$domain")
                .header("Referer", "https://$domain/")
                .post(form)
                .build()
            val body = client.newCall(request).execute().use { it.body?.string().orEmpty() }
            val json = runCatching { JSONObject(body) }.getOrNull()
            val token = json?.optJSONObject("data")?.optString("access_token")
                ?.takeIf { it.isNotBlank() }
            Logs.i(
                "$TAG: web_token $domain type=${json?.optString("type")} " +
                    "err=${json?.optString("error_info")?.take(80)} ok=${token != null}",
            )
            if (token != null) return token
        }
        return null
    }
}

/** Extracts the call hash from any VK call link. */
fun stripVkUrl(input: String): String {
    var s = input.trim()
    val lower = s.lowercase()
    val prefixes = listOf(
        "https://vk.com/call/join/",
        "http://vk.com/call/join/",
        "https://m.vk.com/call/join/",
        "http://m.vk.com/call/join/",
        "https://vk.ru/call/join/",
        "http://vk.ru/call/join/",
        "https://m.vk.ru/call/join/",
        "http://m.vk.ru/call/join/",
        "m.vk.com/call/join/",
        "vk.com/call/join/",
        "m.vk.ru/call/join/",
        "vk.ru/call/join/",
    )
    for (prefix in prefixes) {
        if (lower.startsWith(prefix)) {
            s = s.substring(prefix.length)
            break
        }
    }
    val q = s.indexOf('?')
    if (q != -1) s = s.substring(0, q)
    val h = s.indexOf('#')
    if (h != -1) s = s.substring(0, h)
    return s.trimEnd('/')
}

fun parseVkTurn(json: JSONObject?): VkTurnCreds? {
    json ?: return null
    val user = json.optString("username")
    val pass = json.optString("credential").ifBlank { json.optString("password") }
    val urls = buildList {
        json.optJSONArray("urls")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
            }
        }
        json.optString("url").takeIf { it.isNotBlank() }?.let(::add)
    }
    if (user.isBlank() || pass.isBlank() || urls.isEmpty()) return null
    return VkTurnCreds(user, pass, urls)
}

/** API join into a VK call: three requests instead of a WebView. */
object VkApiJoin {

    private const val API_VERSION = "5.275"
    private const val OK_APP_KEY = "CGMMEJLGDIHBABABA"
    private const val DEFAULT_OK_BASE = "https://calls.okcdn.ru/"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    suspend fun join(context: Context, hash: String): Result<VkTurnCreds> =
        withContext(Dispatchers.IO) {
            val clean = stripVkUrl(hash.trim())
            var result = joinOnce(context, clean, forceRefresh = false)
            if (result.isFailure && isAuthFailure(result)) {
                Logs.w("QwdttVk: VK token rejected, refreshing it once")
                result = joinOnce(context, clean, forceRefresh = true)
            }
            result.onFailure { Logs.w("QwdttVk: join ${clean.take(6)}… failed: ${it.message}") }
            result
        }

    private suspend fun joinOnce(
        context: Context,
        clean: String,
        forceRefresh: Boolean,
    ): Result<VkTurnCreds> = runCatching {
        val token = VkSession.token(context, forceRefresh = forceRefresh)
            ?: error("сессия VK истекла — откройте профиль и войдите в VK заново")
        val ua = android.webkit.WebSettings.getDefaultUserAgent(context)

        val callTokenResp = post(
            "https://api.vk.ru/method/messages.getCallToken?v=$API_VERSION",
            FormBody.Builder().add("access_token", token).build(),
            ua,
        )
        apiError(callTokenResp)?.let { error("getCallToken: $it") }
        val callResp = callTokenResp.optJSONObject("response")
            ?: error("getCallToken: нет response")
        val callToken = callResp.optString("token").ifBlank { error("getCallToken: нет token") }
        val endpoint = okEndpoint(callResp.optString("api_base_url"))

        val sessionData = JSONObject()
            .put("version", 3)
            .put("device_id", deviceId(context, clean))
            .put("client_version", 1.1)
            .put("client_type", "SDK_JS")
            .put("auth_token", callToken)
            .toString()
        val login = post(
            endpoint,
            FormBody.Builder()
                .add("session_data", sessionData)
                .add("method", "auth.anonymLogin")
                .add("format", "JSON")
                .add("application_key", OK_APP_KEY)
                .build(),
            ua,
        )
        apiError(login)?.let { error("anonymLogin: $it") }
        val sessionKey = login.optString("session_key")
            .ifBlank { error("anonymLogin: нет session_key") }

        val joined = post(
            endpoint,
            FormBody.Builder()
                .add("joinLink", clean)
                .add("isVideo", "false")
                .add("protocolVersion", "5")
                .add("capabilities", "2F7F")
                .add("method", "vchat.joinConversationByLink")
                .add("format", "JSON")
                .add("application_key", OK_APP_KEY)
                .add("session_key", sessionKey)
                .build(),
            ua,
        )
        apiError(joined)?.let { error("join: $it") }
        parseVkTurn(joined.optJSONObject("turn_server"))
            ?: error("join: нет turn_server")
    }

    private fun isAuthFailure(result: Result<VkTurnCreds>): Boolean {
        val message = result.exceptionOrNull()?.message.orEmpty()
        return message.contains("User authorization failed", ignoreCase = true) ||
            message.contains("getCallToken: 5 ", ignoreCase = true)
    }

    private fun deviceId(context: Context, hash: String): String {
        val androidId = android.provider.Settings.Secure.getString(
            context.contentResolver,
            android.provider.Settings.Secure.ANDROID_ID,
        ) ?: "unknown"
        return java.util.UUID.nameUUIDFromBytes("qwdtt:$androidId:$hash".toByteArray()).toString()
    }

    private fun okEndpoint(apiBaseUrl: String): String {
        val host = runCatching { java.net.URI(apiBaseUrl).host }.getOrNull().orEmpty()
        val trusted = host.endsWith(".okcdn.ru") || host.endsWith(".ok.ru") || host == "ok.ru"
        val base = if (apiBaseUrl.startsWith("https://") && trusted) apiBaseUrl else DEFAULT_OK_BASE
        return base.trimEnd('/') + "/fb.do"
    }

    private fun post(url: String, body: FormBody, ua: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Origin", "https://vk.ru")
            .header("Referer", "https://vk.ru/")
            .post(body)
            .build()
        val text = client.newCall(request).execute().use { it.body?.string().orEmpty() }
        return runCatching { JSONObject(text) }
            .getOrElse { error("не JSON (${text.length} симв.)") }
    }

    private fun apiError(json: JSONObject): String? {
        val raw = json.optJSONObject("error")
            ?.let { "${it.optInt("error_code")} ${it.optString("error_msg")}" }
            ?: if (json.has("error_code")) {
                "${json.optInt("error_code")} ${json.optString("error_msg")}"
            } else null
        return raw?.let { scrub(it).take(120) }
    }

    private val longToken = Regex("""[A-Za-z0-9_$-]{32,}""")

    private fun scrub(text: String): String = longToken.replace(text, "<…>")
}

/** Creates new VK calls and returns their join hashes. */
object VkCallCreator {

    private const val API_VERSION = "5.199"

    suspend fun createHash(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val token = VkSession.token(context)
                ?: error("Войдите в аккаунт VK")
            val href = startCall(token) ?: error("VK не вернул ссылку на звонок")
            val hash = stripVkUrl(href)
            if (hash.length < 16) error("VK вернул некорректную ссылку")
            hash
        }
    }

    private fun startCall(token: String): String? {
        val client = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
        val url = okhttp3.HttpUrl.Builder()
            .scheme("https")
            .host("api.vk.ru")
            .addPathSegments("method/calls.start")
            .addQueryParameter("access_token", token)
            .addQueryParameter("v", API_VERSION)
            .build()
        val body = client.newCall(Request.Builder().url(url).get().build()).execute().use {
            it.body?.string().orEmpty()
        }
        if (body.isBlank()) return null
        val json = JSONObject(body)
        if (json.has("error")) {
            val err = json.getJSONObject("error")
            throw IllegalStateException(err.optString("error_msg", "VK API error"))
        }
        return json.optJSONObject("response")?.optString("join_link")
            ?.takeIf { it.isNotBlank() }
    }
}
