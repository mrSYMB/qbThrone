package io.nekohasekai.sagernet.bg.carrier.byedpi

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ByeDpiArgsBuilderTest {

    private fun command(
        value: String,
        maxConnections: Int = ByeDpiArgsBuilder.DEFAULT_MAX_CONNECTIONS,
        disableUdp: Boolean = false,
        pidFile: String? = null,
    ) = ByeDpiArgsBuilder.fromCommand(value, "127.0.0.1", 1080, maxConnections, disableUdp, pidFile)

    @Test
    fun `address in the command is replaced by the profile listener`() {
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "--max-conn", "2048", "-d1", "-At,r,s,c"),
            command("ciadpi --ip 0.0.0.0 --port 1234 -d1 -At,r,s,c"),
        )
    }

    @Test
    fun `short address options are dropped with their values`() {
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "--max-conn", "2048", "-d1"),
            command("-i 1.2.3.4 -p 9 -d1"),
        )
    }

    @Test
    fun `attached short address options are dropped`() {
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "--max-conn", "2048", "-d1"),
            command("-i1.2.3.4 -p9 -d1"),
        )
    }

    @Test
    fun `a combined option is not mistaken for the port`() {
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "--max-conn", "2048", "-dp1", "-d1"),
            command("-dp1 -d1"),
        )
    }

    @Test
    fun `a plain strategy is passed through`() {
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "--max-conn", "2048", "--disorder", "1"),
            command("--disorder 1"),
        )
    }

    @Test
    fun `daemon pidfile transparent and abbreviated port flags are stripped`() {
        val argv = command("-D -E -w /tmp/evil.pid --daemon --transparent --po=9999 -Np7777 --disorder 1")
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "--max-conn", "2048", "-N", "--disorder", "1"),
            argv,
        )
    }

    @Test
    fun `user max-conn is preserved and disableUdp plus pidFile are injected`() {
        val argv = command("-c 4096 --disorder 1", maxConnections = 2048, disableUdp = true, pidFile = "/data/p.pid")
        assertTrue("--pidfile" in argv && "/data/p.pid" in argv)
        assertTrue("--no-udp" in argv)
        assertFalse("--max-conn" in argv)
        assertTrue("-c" in argv && "4096" in argv)
    }
    @Test
    fun `kept flag value starting with dash is preserved verbatim`() {
        val argv = command("-e -D --disorder 1 -- --keep-me")
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "--max-conn", "2048", "-e", "-D", "--disorder", "1", "--", "--keep-me"),
            argv,
        )
    }

    @Test
    fun `ui mode keeps protocols when hostsMode is disable and hosts is non-blank`() {
        val argv = ByeDpiArgsBuilder.build(
            ByeDpiSettings(
                mode = "ui",
                ip = "127.0.0.1",
                port = 1082,
                maxConnections = 2048,
                hostsMode = "disable",
                hosts = "example.com",
                desyncHttp = true,
                desyncHttps = true,
                desyncUdp = true,
                disableUdp = true,
            ),
        )
        assertTrue("-Kt,h" in argv)
        assertTrue("--no-udp" in argv)
        assertFalse("-Ku" in argv)
        assertTrue("-c2048" in argv)
        assertFalse("--max-conn" in argv)
    }
}
