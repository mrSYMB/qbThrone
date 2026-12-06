package io.nekohasekai.sagernet.outbound.types

import android.content.Context
import android.provider.Settings
import io.nekohasekai.sagernet.outbound.BuildContext
import io.nekohasekai.sagernet.outbound.BuildResult
import io.nekohasekai.sagernet.outbound.Outbound
import io.nekohasekai.sagernet.outbound.json.JsonObject
import io.nekohasekai.sagernet.outbound.link.LinkParser
import java.io.File

/**
 * qWDTT (VK TURN) profile.
 *
 * The bundled libclient.so runs in SOCKS mode on loopback. This outbound
 * only points sing-box at that local SOCKS listener; the actual VK/TURN
 * tunnel is owned by CarrierRuntime.
 */
class Qwdtt : Outbound("qwdtt") {

    @JvmField var password: String = ""
    @JvmField var vkHashes: String = ""
    @JvmField var workers: Int = 9
    @JvmField var vkAuthMode: String = "teams"
    @JvmField var captchaMode: String = "auto"
    @JvmField var vkCredsFile: String = ""
    @JvmField var obfs: String = "audio"
    @JvmField var turnTransport: String = "tcp"
    @JvmField var goDns: String = "yandex"
    @JvmField var internalPort: Int = 9000
    @JvmField var socksPort: Int = 1081
    @JvmField var noDtls: Boolean = false
    @JvmField var accountPerHash: Int = 10
    @JvmField var turnHost: String = ""
    @JvmField var dnsFallback: String = ""
    @JvmField var socksAuth: Boolean = false
    @JvmField var socksUser: String = ""
    @JvmField var socksPass: String = ""

    init {
        serverPort = 56000
    }

    companion object {
        /** Shared VK Teams room cache; the Go client creates and reuses rooms here. */
        fun teamsCacheFile(context: Context): File = File(context.filesDir, "teams_creds.json")
    }

    override fun displayType(): String = "qWDTT"

    override fun build(ctx: BuildContext): BuildResult {
        val obj = JsonObject()
        obj["type"] = "socks"
        obj["server"] = "127.0.0.1"
        obj["server_port"] = socksPort
        if (socksAuth) {
            obj["username"] = socksUser
            obj["password"] = socksPass
        }
        return BuildResult(obj)
    }

    override fun parseFromJson(obj: JsonObject): Boolean {
        if (obj.string("type") != "qwdtt") return false
        super.parseFromJson(obj)
        if (obj.contains("password")) password = obj.string("password")
        if (obj.contains("vk_hashes")) vkHashes = obj.string("vk_hashes")
        if (obj.contains("workers")) workers = obj.int("workers")
        if (obj.contains("vk_auth_mode")) vkAuthMode = obj.string("vk_auth_mode")
        else if (obj.string("vk_hashes").isNotBlank()) vkAuthMode = "account"
        if (obj.contains("captcha_mode")) captchaMode = obj.string("captcha_mode")
        if (obj.contains("vk_creds_file")) vkCredsFile = obj.string("vk_creds_file")
        if (obj.contains("obfs")) obfs = obj.string("obfs")
        if (obj.contains("turn_transport")) turnTransport = obj.string("turn_transport")
        if (obj.contains("go_dns")) goDns = obj.string("go_dns")
        if (obj.contains("internal_port")) internalPort = obj.int("internal_port")
        if (obj.contains("socks_port")) socksPort = obj.int("socks_port")
        if (obj.contains("no_dtls")) noDtls = obj.bool("no_dtls")
        if (obj.contains("account_per_hash")) accountPerHash = obj.int("account_per_hash")
        if (obj.contains("turn_host")) turnHost = obj.string("turn_host")
        if (obj.contains("dns_fallback")) dnsFallback = obj.string("dns_fallback")
        if (obj.contains("socks_auth")) socksAuth = obj.bool("socks_auth")
        if (obj.contains("socks_user")) socksUser = obj.string("socks_user")
        if (obj.contains("socks_pass")) socksPass = obj.string("socks_pass")
        return true
    }

    override fun exportToJson(): JsonObject {
        val obj = JsonObject()
        obj["type"] = "qwdtt"
        obj.merge(baseExportToJson())
        obj["password"] = password
        obj["vk_hashes"] = vkHashes
        obj["workers"] = workers
        obj["vk_auth_mode"] = vkAuthMode
        obj["captcha_mode"] = captchaMode
        if (vkCredsFile.isNotEmpty()) obj["vk_creds_file"] = vkCredsFile
        obj["obfs"] = obfs
        obj["turn_transport"] = turnTransport
        obj["go_dns"] = goDns
        obj["internal_port"] = internalPort
        obj["socks_port"] = socksPort
        obj["no_dtls"] = noDtls
        obj["account_per_hash"] = accountPerHash
        if (turnHost.isNotEmpty()) obj["turn_host"] = turnHost
        if (dnsFallback.isNotEmpty()) obj["dns_fallback"] = dnsFallback
        obj["socks_auth"] = socksAuth
        if (socksUser.isNotEmpty()) obj["socks_user"] = socksUser
        if (socksPass.isNotEmpty()) obj["socks_pass"] = socksPass
        return obj
    }

    override fun parseFromLink(link: String): Boolean {
        val trimmed = link.trim()
        if (trimmed.startsWith("wdtt://", ignoreCase = true)) {
            // Legacy WDTT: wdtt://<server>:<dtls_port>:<wg_port>:<local_port>:<password>:<vk_hash>
            val parts = trimmed.substringAfter("wdtt://").split(":")
            if (parts.size < 6) return false
            val host = parts[0]
            server = host
            serverPort = parts[1].toIntOrNull() ?: 56000
            internalPort = parts[3].toIntOrNull() ?: 9000
            password = parts[4]
            vkHashes = parts.drop(5).joinToString(":")
            name = "WDTT $host"
            return host.isNotEmpty()
        }
        val normalized = if (trimmed.startsWith("qwdtt:config", ignoreCase = true)) {
            trimmed.replaceFirst("qwdtt:config", "qwdtt://config")
        } else {
            trimmed
        }
        val url = LinkParser.parse(normalized)
        if (!url.isValid) return false
        val q = url.query
        url.fragment?.let { name = it }
        if (q.value("name").isNotEmpty()) name = q.value("name")
        q.value("peer").takeIf { it.isNotEmpty() }?.let { peer ->
            val host = peer.substringBeforeLast(':', peer)
            val port = peer.substringAfterLast(':', "56000").toIntOrNull() ?: 56000
            server = host
            serverPort = port
        }
        q.value("dtls_port").ifEmpty { q.value("server_port") }.toIntOrNull()?.let { serverPort = it }
        vkHashes = q.value("hashes").ifEmpty { q.value("vk") }
        workers = q.value("workers").toIntOrNull() ?: workers
        password = q.value("pass").ifEmpty { q.value("password") }
        socksPort = q.value("socks").toIntOrNull() ?: socksPort
        internalPort = q.value("port").toIntOrNull() ?: internalPort
        return server.isNotEmpty()
    }

    /** The argv passed to libclient.so; the binary path is supplied by CarrierRuntime. */
    fun startArgs(
        context: Context,
        credsFileOverride: String? = null,
        hashesOverride: String? = null,
    ): Array<String> {
        if (server.isBlank()) error("qWDTT: server is empty")
        if (password.isBlank()) error("qWDTT: password is empty")
        val teams = vkAuthMode.equals("teams", ignoreCase = true)
        val hashes = hashesOverride?.takeIf { it.isNotBlank() } ?: vkHashes
        if (!teams && hashes.isBlank()) error("qWDTT: VK hashes are empty")

        val mode = when {
            teams -> "teams"
            vkAuthMode.equals("anonymous", ignoreCase = true) -> "anonymous"
            else -> "account"
        }
        val workerCount = if (teams) (workers.coerceIn(9, 54) / 9) * 9 else workers
        val args = mutableListOf(
            "-peer", "$server:$serverPort",
            "-vk", if (teams) "vkteams" else hashes,
            "-n", workerCount.toString(),
            "-listen", "127.0.0.1:$internalPort",
            "-device-id", Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown",
            "-password", password,
            "-go-dns", goDns,
            "-obfs", obfs,
            "-turn-transport", turnTransport,
            "-mode", "socks",
            "-socks", "127.0.0.1:$socksPort",
            "-vk-auth", mode,
            "-captcha-mode", captchaMode.ifBlank { "auto" },
        )
        if (teams) {
            args.add("-teams-cache")
            args.add(teamsCacheFile(context).absolutePath)
        }
        if (mode == "account") {
            args.add("-account-per-hash")
            args.add(accountPerHash.toString())
            val credsFile = credsFileOverride ?: vkCredsFile
            if (credsFile.isNotBlank()) {
                args.add("-vk-creds-file")
                args.add(credsFile)
            }
        }
        if (noDtls) args.add("-notls")
        if (turnHost.isNotBlank()) {
            args.add("-turn")
            args.add(turnHost)
        }
        if (dnsFallback.isNotBlank()) {
            args.add("-dns-fallback")
            args.add(dnsFallback)
        }
        if (socksAuth) {
            args.add("-socks-auth")
            if (socksUser.isNotBlank()) {
                args.add("-socks-user")
                args.add(socksUser)
            }
            if (socksPass.isNotBlank()) {
                args.add("-socks-pass")
                args.add(socksPass)
            }
        }
        return args.toTypedArray()
    }
}
