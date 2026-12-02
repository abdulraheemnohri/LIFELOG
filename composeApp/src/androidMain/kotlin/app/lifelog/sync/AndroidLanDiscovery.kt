package app.lifelog.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Android Network Service Discovery for peers on the current Wi-Fi LAN. */
class AndroidLanDiscovery(context: Context) {
    private val manager = context.applicationContext.getSystemService(NsdManager::class.java)
        ?: error("Android network service discovery is unavailable.")

    fun advertise(port: Int, deviceId: String, onStatus: (String) -> Unit = {}): AutoCloseable {
        require(port in 1..65535)
        val info = NsdServiceInfo().apply {
            require(deviceId.matches(Regex("[A-Za-z0-9_-]{8,80}")))
            serviceName = "LIFELOG-" + deviceId
            serviceType = SERVICE_TYPE
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                onStatus("Visible on local Wi-Fi as " + serviceInfo.serviceName)
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                onStatus("Local Wi-Fi visibility failed (code " + errorCode + ").")
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                onStatus("No longer visible on local Wi-Fi.")
            }
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                onStatus("Could not stop local Wi-Fi visibility (code " + errorCode + ").")
            }
        }
        manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        return AutoCloseable { runCatching { manager.unregisterService(listener) } }
    }

    suspend fun discoverPeers(scanDurationMs: Long = 8_000): List<NearbySyncPeer> =
        withContext(Dispatchers.Main) {
            require(scanDurationMs in 1_000..30_000)
            val peers = linkedMapOf<String, NearbySyncPeer>()
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    runCatching { manager.stopServiceDiscovery(this) }
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    if (serviceInfo.serviceType != SERVICE_TYPE) return
                    manager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(resolved: NsdServiceInfo) {
                            val host = resolved.host?.hostAddress ?: return
                            val name = resolved.serviceName
                            if (name.startsWith("LIFELOG-")) {
                                val deviceId = name.removePrefix("LIFELOG-")
                                if (deviceId.matches(Regex("[A-Za-z0-9_-]{8,80}"))) peers[deviceId] = NearbySyncPeer(name, host, resolved.port, deviceId)
                            }
                        }
                    })
                }
                override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                    peers.remove(serviceInfo.serviceName.removePrefix("LIFELOG-"))
                }
            }
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            try {
                delay(scanDurationMs)
            } finally {
                runCatching { manager.stopServiceDiscovery(listener) }
            }
            peers.values.toList()
        }

    private companion object {
        const val SERVICE_TYPE = "_lifelog-sync._tcp."
    }
}
