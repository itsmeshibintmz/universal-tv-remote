package dev.shibin.remote

import org.junit.Assert.*
import org.junit.Test
import java.io.*

class ProtocolTest {
    @Test fun addresses() {
        listOf("192.168.1.1","10.255.0.1","172.31.0.1").forEach { assertTrue(validIp(it)) }
        listOf("", "192.168.256.1", "192.168.00.1", "172.32.1.2", "example.org", "127.0.0.1")
            .forEach { assertFalse(validIp(it)) }
    }

    @Test fun shortPress() {
        assertArrayEquals(byteArrayOf(82,4,8,22,16,3), keyPress(22))
    }

    @Test fun tvInputUsesTheStandardShortPress() {
        val message = Fields(keyPress(android.view.KeyEvent.KEYCODE_TV_INPUT))
        assertEquals(178, message[10].number(1))
        assertEquals(3, message[10].number(2))
    }

    @Test fun handshakeAndHeartbeat() {
        val remote = Remote()
        val cfg = Fields(packet { child(1) { writeInt32(1, 1023) } })
        assertEquals(615, Fields(remote.respond(cfg)!!)[1].number(1))
        val ping = Fields(packet { child(8) { writeInt32(1, 912) } })
        assertEquals(912, Fields(remote.respond(ping)!!)[9].number(1))
    }

    @Test fun pairingSequence() {
        val responses = ByteArrayOutputStream()
        val server = Wire(ByteArrayInputStream(byteArrayOf()), responses)
        for (tag in listOf(11,20,31,41)) {
            server.send(packet { writeInt32(1,2); writeInt32(2,200); child(tag) {} })
        }
        val sent = ByteArrayOutputStream()
        val client = Wire(responses.toByteArray().inputStream(), sent)
        client.beginPairing()
        client.confirm(ByteArray(32))
        val reader = Wire(sent.toByteArray().inputStream(), responses)
        assertTrue(10 in reader.read())
        assertEquals(6, reader.read()[20][1].number(2))
        assertEquals(1, reader.read()[30].number(2))
        assertTrue(40 in reader.read())
    }

    @Test(expected = IOException::class) fun truncatedFrame() {
        Wire(byteArrayOf(10,1).inputStream(), ByteArrayOutputStream()).read()
    }
}
