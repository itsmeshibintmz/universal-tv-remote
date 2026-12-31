package dev.shibin.remote

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException

internal data class Tv(val ip: String, val name: String = ip)
internal enum class Stage { PICK, CONNECT, CODE, READY }
internal data class Screen(val stage: Stage = Stage.PICK, val tv: Tv? = null, val notice: String = "", val attempt: Int = 0)

internal fun validIp(ip: String): Boolean {
    val parts = ip.split('.')
    return parts.size == 4 && parts.all {
        it.length in 1..3 && it.all { c -> c in '0'..'9' } &&
            it.toInt() <= 255 && it.toInt().toString() == it
    } && parts.first().toInt() in listOf(10, 172, 192, 169) && when (parts.first()) {
        "10" -> true
        "172" -> parts[1].toInt() in 16..31
        "192" -> parts[1] == "168"
        else -> parts[1] == "254"
    }
}

internal class TvModel(app: Application) : AndroidViewModel(app) {
    val prefs = app.getSharedPreferences("remote", 0)
    val screen = MutableStateFlow(Screen())
    val discoveryHint = MutableStateFlow("Looking for nearby TVs…")
    val found = MutableStateFlow<Map<String, Tv>>(emptyMap())
    val saved = MutableStateFlow(savedTvs())
    private var job: Job? = null
    private var current: Connection? = null
    private var codes = Channel<String>(1)
    private var outgoing = Channel<ByteArray>(16)
    private var remote = Remote()
    private var resumeTv: Tv? = null
    private var initial = true

    private fun savedTvs() = prefs.all.keys.filter { it.startsWith("pin:") }.map {
        val ip = it.removePrefix("pin:")
        Tv(ip, prefs.getString("name:$ip", null) ?: ip)
    }

    fun resume() {
        if (initial) {
            initial = false
            resumeTv = saved.value.find { it.ip == prefs.getString("last", null) }
        }
        resumeTv?.let { resumeTv = null; select(it) }
    }

    fun pause() {
        if (screen.value.stage == Stage.READY) resumeTv = screen.value.tv
        if (screen.value.stage != Stage.PICK) stop()
    }

    fun forget(tv: Tv) {
        prefs.edit().remove("pin:${tv.ip}").remove("name:${tv.ip}").apply()
        saved.value = savedTvs()
    }

    fun stop() {
        job?.cancel()
        current?.close()
        current = null
        screen.value = Screen()
    }

    override fun onCleared() = stop()

    fun code(value: String) { codes.trySend(value) }
    fun key(id: Int) = enqueue(keyPress(id))
    fun open(uri: String) = enqueue(launchApp(uri))
    fun type(text: String) = enqueue(remote.text(text))
    private fun enqueue(data: ByteArray) {
        if (screen.value.stage == Stage.READY && outgoing.trySend(data).isFailure) {
            stop()
            screen.value = Screen(notice = "Connection stalled. Select your TV again.")
        }
    }

    fun select(tv: Tv) {
        if (!validIp(tv.ip)) return
        stop()
        val input = Channel<String>(1)
        codes = input
        val known = saved.value.find { it.ip == tv.ip } ?: saved.value.singleOrNull { it.name == tv.name }
        val pin = known?.let { prefs.getString("pin:${it.ip}", null) }
        screen.value = Screen(Stage.CONNECT, tv)
        job = viewModelScope.launch {
            try {
                val verified = pin ?: pair(tv, input)
                repeat(3) { attempt ->
                    try {
                        control(tv, verified, known)
                        return@launch
                    } catch (e: IOException) {
                        ensureActive()
                        if (attempt == 2 || e is SSLException) throw e
                        screen.value = Screen(Stage.CONNECT, tv, "Reconnecting…")
                        delay(1000L * (attempt + 1))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                Log.w("Remote", "Connection ended: ${e.javaClass.simpleName}")
                val message = when {
                    e is SecurityException -> "Allow local network access and try again."
                    e is SSLException -> "Could not verify this TV. Check its address, then forget and pair again."
                    e is SocketTimeoutException -> "TV timed out. Check the network and try again."
                    pin == null -> "Pairing failed. Check Android TV Remote Service and try again."
                    else -> "TV unreachable. Check its address and wake the TV."
                }
                screen.value = Screen(notice = message)
            }
        }
    }

    private suspend fun pair(tv: Tv, input: Channel<String>): String {
        val connection = Connection()
        current = connection
        return withContext(Dispatchers.IO) {
            connection.use {
                val wire = it.connect(tv.ip, null)
                wire.beginPairing()
                var attempt = 0
                while (true) {
                    withContext(Dispatchers.Main) {
                        val hint = if (attempt == 0) "" else "Code mismatch. Check the TV and try again."
                        screen.value = Screen(Stage.CODE, tv, hint, attempt)
                    }
                    val code = withTimeoutOrNull(90000) { input.receive() } ?: throw SocketTimeoutException()
                    val proof = it.proof(code)
                    if (proof != null) {
                        wire.confirm(proof)
                        break
                    }
                    attempt++
                }
                it.pin
            }
        }
    }

    private suspend fun control(tv: Tv, pin: String, known: Tv?) {
        val connection = Connection()
        current = connection
        val queue = Channel<ByteArray>(16)
        val session = Remote()
        withContext(Dispatchers.IO) {
            connection.use {
                val wire = it.connect(tv.ip, pin)
                val writer = launch {
                    try {
                        for (data in queue) wire.send(data)
                    } finally {
                        connection.close()
                    }
                }
                try {
                    var connected = false
                    while (isActive) {
                        val msg = wire.read()
                        session.respond(msg)?.let(wire::send)
                        if (!connected && 40 in msg) {
                            connected = true
                            withContext(Dispatchers.Main) {
                                if (known != null && known.ip != tv.ip) forget(known)
                                prefs.edit().putString("last", tv.ip).putString("pin:${tv.ip}", pin)
                                    .putString("name:${tv.ip}", tv.name).apply()
                                saved.value = savedTvs()
                                remote = session
                                outgoing = queue
                                screen.value = Screen(Stage.READY, tv)
                            }
                        }
                    }
                } finally {
                    writer.cancel()
                }
            }
        }
    }
}
