package io.nekohasekai.sagernet.bg.carrier

import io.nekohasekai.sagernet.database.ProxyEntity
import io.nekohasekai.sagernet.outbound.types.Qwdtt
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

/**
 * A short note for a failed URL test of a direct carrier profile. The normal test still goes
 * through the core; this only tells a dead tunnel apart from a strategy that breaks TLS.
 */
object CarrierDiagnostics {

    fun describe(profile: ProxyEntity, testUrl: String, timeoutMs: Int): String? {
        val carrier = CarrierPlan.directCarrier(profile) ?: return null
        val target = target(testUrl) ?: return null
        val (host, port) = target
        val timeout = timeoutMs.coerceIn(1_000, 5_000)
        val socket = Socket()
        try {
            try {
                socket.soTimeout = timeout
                socket.connect(InetSocketAddress("127.0.0.1", carrier.port), timeout)
            } catch (_: ConnectException) {
                return "carrier is not listening on 127.0.0.1:${carrier.port}"
            } catch (e: Exception) {
                return "carrier is unreachable on 127.0.0.1:${carrier.port}: ${e.message}"
            }
            val input = DataInputStream(socket.getInputStream())
            val output = socket.getOutputStream()
            negotiate(input, output, carrier.outbound as? Qwdtt)
            try {
                connect(input, output, host, port)
            } catch (e: Exception) {
                return "carrier could not reach $host:$port: ${e.message}"
            }
            return "carrier TCP to $host:$port works; the URL test failed at TLS/HTTP, so the strategy breaks TLS"
        } catch (e: Exception) {
            return "carrier check failed: ${e.message ?: e.javaClass.simpleName}"
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun target(url: String): Pair<String, Int>? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        val host = uri.host?.takeIf { it.isNotEmpty() } ?: return null
        val port = when {
            uri.port > 0 -> uri.port
            uri.scheme.equals("http", ignoreCase = true) -> 80
            else -> 443
        }
        return host to port
    }

    private fun negotiate(input: DataInputStream, output: OutputStream, auth: Qwdtt?) {
        if (auth != null && auth.socksAuth) {
            output.write(byteArrayOf(5, 2, 0, 2))
        } else {
            output.write(byteArrayOf(5, 1, 0))
        }
        output.flush()
        if (input.readUnsignedByte() != 5) throw IOException("unexpected SOCKS version")
        when (val method = input.readUnsignedByte()) {
            0 -> Unit
            2 -> {
                if (auth == null || !auth.socksAuth) {
                    throw IOException("password authentication required")
                }
                val user = auth.socksUser.toByteArray()
                val pass = auth.socksPass.toByteArray()
                if (user.size > 255 || pass.size > 255) throw IOException("credentials are too long")
                output.write(byteArrayOf(1, user.size.toByte()) + user + byteArrayOf(pass.size.toByte()) + pass)
                output.flush()
                if (input.readUnsignedByte() != 1 || input.readUnsignedByte() != 0) {
                    throw IOException("authentication rejected")
                }
            }
            else -> throw IOException("SOCKS method $method not supported")
        }
    }

    private fun connect(input: DataInputStream, output: OutputStream, host: String, port: Int) {
        val hostBytes = host.toByteArray(Charsets.UTF_8)
        if (hostBytes.size > 255) throw IOException("host name is too long")
        output.write(
            byteArrayOf(5, 1, 0, 3, hostBytes.size.toByte()) + hostBytes +
                byteArrayOf((port ushr 8).toByte(), port.toByte()),
        )
        output.flush()
        if (input.readUnsignedByte() != 5) throw IOException("unexpected SOCKS version")
        val status = input.readUnsignedByte()
        input.readUnsignedByte() // reserved
        if (status != 0) {
            val reason = when (status) {
                1 -> "general failure"
                2 -> "not allowed"
                3 -> "network unreachable"
                4 -> "host unreachable or DNS failed"
                5 -> "connection refused"
                6 -> "TTL expired"
                7 -> "command not supported"
                8 -> "address type not supported"
                else -> "error $status"
            }
            throw IOException(reason)
        }
        when (val atyp = input.readUnsignedByte()) {
            1 -> input.readFully(ByteArray(4 + 2))
            3 -> input.readFully(ByteArray(input.readUnsignedByte() + 2))
            4 -> input.readFully(ByteArray(16 + 2))
            else -> throw IOException("address type $atyp not supported")
        }
    }
}
