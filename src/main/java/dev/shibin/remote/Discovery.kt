package dev.shibin.remote

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.net.Inet4Address
import java.util.concurrent.Executor

internal class Discovery(private val nsd: NsdManager, private val model: TvModel) :
    NsdManager.DiscoveryListener {
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executor { handler.post(it) }
    private val callbacks = mutableMapOf<String, () -> Unit>()
    private val pending = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    @Volatile private var stopped = false
    private var requested = false

    fun start() {
        try {
            nsd.discoverServices("_androidtvremote2._tcp.", NsdManager.PROTOCOL_DNS_SD, this)
            requested = true
        } catch (e: SecurityException) {
            model.discoveryHint.value = "Allow local network access to find TVs."
        }
    }

    fun stop() {
        stopped = true
        if (requested) nsd.stopServiceDiscovery(this)
        callbacks.values.forEach { it() }
        callbacks.clear()
        model.found.value = emptyMap()
    }

    override fun onStartDiscoveryFailed(type: String, error: Int) {
        handler.post {
            if (!stopped) {
                requested = false
                model.discoveryHint.value = "Discovery unavailable. Enter the TV address below."
            }
        }
    }
    override fun onStopDiscoveryFailed(type: String, error: Int) {
        android.util.Log.w("Discovery", "Stop failed: $error")
    }
    override fun onDiscoveryStarted(type: String) = Unit
    override fun onDiscoveryStopped(type: String) = Unit

    override fun onServiceLost(info: NsdServiceInfo) {
        handler.post {
            if (!stopped) {
                callbacks.remove(info.serviceName)?.invoke()
                model.found.value -= info.serviceName
            }
        }
    }

    private fun publish(name: String, ip: String?) {
        if (!stopped && ip != null && validIp(ip)) model.found.value += name to Tv(ip, name)
    }

    override fun onServiceFound(info: NsdServiceInfo) {
        handler.post {
            val name = info.serviceName
            if (stopped || name in callbacks) return@post
            if (Build.VERSION.SDK_INT >= 34) {
                val callback = object : NsdManager.ServiceInfoCallback {
                    override fun onServiceUpdated(data: NsdServiceInfo) {
                        publish(name, data.hostAddresses.filterIsInstance<Inet4Address>().firstOrNull()?.hostAddress)
                    }
                    override fun onServiceLost() {
                        if (!stopped) model.found.value -= name
                    }
                    override fun onServiceInfoCallbackRegistrationFailed(error: Int) {
                        callbacks.remove(name)
                    }
                    override fun onServiceInfoCallbackUnregistered() = Unit
                }
                nsd.registerServiceInfoCallback(info, executor, callback)
                callbacks[name] = { nsd.unregisterServiceInfoCallback(callback) }
            } else {
                pending.addLast(info)
                resolveNext()
            }
        }
    }

    // Earlier Android versions only allow a single outstanding resolve request.
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (stopped || resolving || pending.isEmpty()) return
        resolving = true
        nsd.resolveService(pending.removeFirst(), object : NsdManager.ResolveListener {
            override fun onResolveFailed(data: NsdServiceInfo, error: Int) = finish(null)
            override fun onServiceResolved(data: NsdServiceInfo) = finish(data)
            private fun finish(data: NsdServiceInfo?) {
                handler.post {
                    if (data != null) publish(data.serviceName, data.host?.hostAddress)
                    resolving = false
                    resolveNext()
                }
            }
        })
    }
}
