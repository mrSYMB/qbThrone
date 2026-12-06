package io.nekohasekai.sagernet.bg.carrier

import android.os.SystemClock
import io.nekohasekai.sagernet.outbound.types.Qwdtt
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

/**
 * Latency of a carrier's loopback SOCKS endpoint.
 *
 * The core's URL test sends the probe request through the bypass, so a ByeDPI strategy that
 * alters the first packet can make the test server answer 400 or abort the TLS handshake while
 * the tunnel itself works. A SOCKS5 CONNECT measures the round trip to the test host without
 * sending any HTTP or TLS payload through the desync.
 */
object CarrierProbe {

    fun latency(spec: CarrierSpec, testUrl: String, timeoutMs: Int): Int {
        val (host, port) = target(testUrl)
        val timeout = timeoutMs.coerceAtLeast(1_000)
        val started = SystemClock.elapsedRealtime()
        Socket().use { socket ->
            socket.soTimeout = timeout
            socket.connect(InetSocketAddress("127.0.0.1", spec.port), timeout)
            val input = DataInputStream(socket.getInputStream())
            val output = socket.getOutputStream()
            negotiate(input, output, spec.outbound as? Qwdtt)
            connect(input, output, host, port)
        }
        return (SystemClock.elapsedRealtime() - started).toInt()
    }

    private fun target(url: String): Pair<String, Int> {
        val uri = runCatching { URI(url) }.getOrNull()
            ?: throw IOException("Latency test URL is not valid: $url")
        val host = uri.host?.takeIf { it.isNotEmpty() }
            ?: throw IOException("Latency test URL has no host: $url")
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
        if (input.readUnsignedByte() != 5) throw IOException("carrier SOCKS: unexpected version")
        when (val method = input.readUnsignedByte()) {
            0 -> Unit
            2 -> {
                if (auth == null || !auth.socksAuth) {
                    throw IOException("carrier SOCKS: password authentication required")
                }
                val user = auth.socksUser.toByteArray()
                val pass = auth.socksPass.toByteArray()
                if (user.size > 255 || pass.size > 255) {
                    throw IOException("carrier SOCKS: credentials are too long")
                }
                output.write(byteArrayOf(1, user.size.toByte()) + user + byteArrayOf(pass.size.toByte()) + pass)
                output.flush()
                if (input.readUnsignedByte() != 1 || input.readUnsignedByte() != 0) {
                    throw IOException("carrier SOCKS: authentication rejected")
                }
            }
            else -> throw IOException("carrier SOCKS: method $method not supported")
        }
    }

    private fun connect(input: DataInputStream, output: OutputStream, host: String, port: Int) {
        val hostBytes = host.toByteArray(Charsets.UTF_8)
        if (hostBytes.size > 255) throw IOException("carrier SOCKS: host name is too long")
        output.write(
            byteArrayOf(5, 1, 0, 3, hostBytes.size.toByte()) + hostBytes +
                byteArrayOf((port ushr 8).toByte(), port.toByte()),
        )
        output.flush()
        if (input.readUnsignedByte() != 5) throw IOException("carrier SOCKS: unexpected version")
        val status = input.readUnsignedByte()
        input.readUnsignedByte() // reserved
        if (status != 0) {
            val reason = when (status) {
                1 -> "general failure"
                2 -> "not allowed"
                3 -> "network unreachable"
                4 -> "host unreachable"
                5 -> "connection refused"
                6 -> "TTL expired"
                7 -> "command not supported"
                8 -> "address type not supported"
                else -> "error $status"
            }
            throw IOException("carrier SOCKS: connect to $host:$port failed: $reason")
        }
        when (val atyp = input.readUnsignedByte()) {
            1 -> input.readFully(ByteArray(4 + 2))
            3 -> input.readFully(ByteArray(input.readUnsignedByte() + 2))
            4 -> input.readFully(ByteArray(16 + 2))
            else -> throw IOException("carrier SOCKS: address type $atyp not supported")
        }
    }
}
