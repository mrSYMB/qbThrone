package io.nekohasekai.sagernet.bg.carrier.byedpi

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class ByeDpiArgsBuilderTest {

    private fun command(value: String) = ByeDpiArgsBuilder.fromCommand(value, "127.0.0.1", 1080)

    @Test
    fun `address in the command is replaced by the profile listener`() {
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "-d1", "-At,r,s,c"),
            command("ciadpi --ip 0.0.0.0 --port 1234 -d1 -At,r,s,c"),
        )
    }

    @Test
    fun `short address options are dropped with their values`() {
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "-d1"),
            command("-i 1.2.3.4 -p 9 -d1"),
        )
    }

    @Test
    fun `attached short address options are dropped`() {
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "-d1"),
            command("-i1.2.3.4 -p9 -d1"),
        )
    }

    @Test
    fun `a combined option is not mistaken for the port`() {
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "-dp1", "-d1"),
            command("-dp1 -d1"),
        )
    }

    @Test
    fun `a plain strategy is passed through`() {
        assertArrayEquals(
            arrayOf("ciadpi", "--ip", "127.0.0.1", "--port", "1080", "--disorder", "1"),
            command("--disorder 1"),
        )
    }
}
