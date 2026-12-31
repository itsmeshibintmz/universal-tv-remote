package dev.shibin.remote

import com.google.protobuf.CodedInputStream
import com.google.protobuf.CodedOutputStream
import java.io.*
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

internal fun packet(block: CodedOutputStream.() -> Unit): ByteArray {
    val bytes = ByteArrayOutputStream()
    CodedOutputStream.newInstance(bytes, 128).apply(block).flush()
    return bytes.toByteArray()
}

internal fun CodedOutputStream.child(id: Int, block: CodedOutputStream.() -> Unit) =
    writeByteArray(id, packet(block))

internal class Fields(data: ByteArray) {
    private val numbers = mutableMapOf<Int, Int>()
    private val messages = mutableMapOf<Int, ByteArray>()
    init {
        val input = CodedInputStream.newInstance(data)
        while (!input.isAtEnd) {
            val tag = input.readTag()
            val id = tag ushr 3
            when (tag and 7) {
                0 -> numbers[id] = input.readInt32()
                2 -> messages[id] = input.readByteArray()
                1, 5 -> input.skipField(tag)
                else -> throw IOException("Invalid TV message")
            }
        }
    }
    fun number(id: Int) = numbers[id] ?: 0
    operator fun contains(id: Int) = id in messages
    operator fun get(id: Int) = Fields(messages[id] ?: byteArrayOf())
}

internal class Wire(private val input: InputStream, private val output: OutputStream) {
    @Synchronized fun send(data: ByteArray) {
        val stream = CodedOutputStream.newInstance(output)
        stream.writeByteArrayNoTag(data)
        stream.flush()
        output.flush()
    }

    fun read(): Fields {
        val first = input.read()
        if (first == -1) throw EOFException()
        val size = CodedInputStream.readRawVarint32(first, input)
        if (size !in 1..1048576) throw IOException("Invalid frame length")
        val frame = ByteArray(size)
        DataInputStream(input).readFully(frame)
        return Fields(frame)
    }

    private fun exchange(id: Int, reply: Int, content: CodedOutputStream.() -> Unit) {
        send(packet {
            writeInt32(1, 2)
            writeInt32(2, 200)
            child(id, content)
        })
        val answer = read()
        if (answer.number(2) != 200 || reply !in answer) throw IOException("Pairing declined")
    }

    fun beginPairing() {
        exchange(10, 11) { writeString(1, "atvremote"); writeString(2, "Universal TV Remote") }
        val hex = packet { writeInt32(1, 3); writeInt32(2, 6) }
        exchange(20, 20) { writeByteArray(1, hex); writeInt32(3, 1) }
        exchange(30, 31) { writeByteArray(1, hex); writeInt32(2, 1) }
    }

    fun confirm(proof: ByteArray) = exchange(40, 41) { writeByteArray(1, proof) }
}

internal fun pairingProof(client: RSAPublicKey, tv: RSAPublicKey, code: String): ByteArray? {
    if (!code.matches(Regex("[0-9A-Fa-f]{6}"))) return null
    val hash = MessageDigest.getInstance("SHA-256")
    // Polo encodes RSA components as unsigned big-endian integers.
    for (key in listOf(client, tv)) {
        for (value in listOf(key.modulus, key.publicExponent)) {
            val bytes = value.toByteArray()
            val start = if (bytes[0] == 0.toByte()) 1 else 0
            hash.update(bytes, start, bytes.size - start)
        }
    }
    hash.update(code.substring(2, 4).toInt(16).toByte())
    hash.update(code.substring(4).toInt(16).toByte())
    return hash.digest().takeIf { it.first() == code.take(2).toInt(16).toByte() }
}

internal class Remote {
    private var features = 1 or 2 or 4 or 32 or 64 or 512
    @Volatile private var ime = 0
    @Volatile private var field = 0

    fun respond(msg: Fields): ByteArray? = when {
        1 in msg -> {
            features = features and msg[1].number(1)
            if (features and 2 == 0) throw IOException("No remote key support")
            packet {
                child(1) {
                    writeInt32(1, features)
                    child(2) {
                        writeInt32(3, 1)
                        writeString(4, "1")
                        writeString(5, "dev.shibin.remote")
                        writeString(6, "1.0")
                    }
                }
            }
        }
        2 in msg -> packet { child(2) { writeInt32(1, features) } }
        8 in msg -> packet { child(9) { writeInt32(1, msg[8].number(1)) } }
        else -> {
            when {
                20 in msg -> {
                    ime = msg[20][1].number(1)
                    field = msg[20][2].number(1)
                }
                21 in msg -> {
                    if (ime == 0) ime = msg[21].number(1)
                    if (field == 0) field = msg[21].number(2)
                }
                22 in msg -> field = msg[22][2].number(1)
            }
            null
        }
    }

    fun text(value: String) = packet {
        child(21) {
            writeInt32(1, ime)
            writeInt32(2, field)
            child(3) {
                writeInt32(1, 1)
                child(2) {
                    writeInt32(1, value.length)
                    writeInt32(2, value.length)
                    writeString(3, value)
                }
            }
        }
    }
}

internal fun keyPress(code: Int) = packet { child(10) { writeInt32(1, code); writeInt32(2, 3) } }
internal fun launchApp(uri: String) = packet { child(90) { writeString(1, uri) } }
