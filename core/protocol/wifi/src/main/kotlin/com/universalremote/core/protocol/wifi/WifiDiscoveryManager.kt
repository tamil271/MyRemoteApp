package com.universalremote.core.protocol.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.universalremote.core.model.CompatibilityStatus
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.DiscoveryResult
import com.universalremote.core.model.ProtocolType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Discovers devices on the local Wi-Fi network using Android NSD (mDNS) and SSDP/UPnP.
 * Strictly separates discovery from control compatibility and never fabricates results.
 */
@Singleton
class WifiDiscoveryManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    fun isWifiConnected(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    fun discoverDevices(ssdpTimeoutMs: Int = 3500): Flow<List<DiscoveryResult>> = channelFlow {
        val results = ConcurrentHashMap<String, DiscoveryResult>()

        fun emitSnapshot() {
            trySend(results.values.sortedBy { it.displayName })
        }

        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
        val listeners = java.util.concurrent.CopyOnWriteArrayList<NsdManager.DiscoveryListener>()

        val nsdJob = launch(Dispatchers.IO) {
            if (nsdManager == null) return@launch
            val serviceTypes = listOf(
                "_amzn-wplay._tcp.",
                "_adb._tcp.",
                "_adb-tls-connect._tcp.",
                "_androidtvremote2._tcp.",
                "_googlecast._tcp.",
                "_sony-bravia._tcp.",
                "_samsung._tcp.",
                "_airplay._tcp."
            )
            for (serviceType in serviceTypes) {
                val listener = createNsdListener(nsdManager, serviceType) { discovered ->
                    results[discovered.discoveryId] = discovered
                    emitSnapshot()
                }
                listeners.add(listener)
                runCatching {
                    nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                }
            }
        }

        val ssdpJob = launch(Dispatchers.IO) {
            val ssdpDiscovered = runSsdpSearch(ssdpTimeoutMs)
            for (item in ssdpDiscovered) {
                results.putIfAbsent(item.discoveryId, item)
            }
            emitSnapshot()
        }

        awaitClose {
            nsdJob.cancel()
            ssdpJob.cancel()
            if (nsdManager != null) {
                listeners.forEach { listener ->
                    runCatching { nsdManager.stopServiceDiscovery(listener) }
                }
            }
        }
    }

    private fun createNsdListener(
        nsdManager: NsdManager,
        serviceType: String,
        onResolved: (DiscoveryResult) -> Unit
    ): NsdManager.DiscoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(regType: String) = Unit
        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        override fun onServiceLost(serviceInfo: NsdServiceInfo) = Unit

        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            runCatching {
                @Suppress("DEPRECATION")
                nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val host = info.host?.hostAddress ?: return
                        val port = info.port
                        val mapped = WifiDiscoveryParser.mapMdnsService(info.serviceName, serviceType, host, port)
                        val friendly = if (mapped.detectedProtocol == com.universalremote.core.model.ProtocolType.FIRE_TV_REMOTE) {
                            fetchDialFriendlyName(host) ?: mapped.displayName
                        } else {
                            mapped.displayName
                        }
                        onResolved(mapped.copy(displayName = friendly))
                    }
                })
            }
        }
    }

    private suspend fun runSsdpSearch(timeoutMs: Int): List<DiscoveryResult> = withContext(Dispatchers.IO) {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val multicastLock = wifiManager?.createMulticastLock("UniversalRemoteSSDP")?.apply {
            setReferenceCounted(false)
            runCatching { acquire() }
        }

        val found = mutableMapOf<String, DiscoveryResult>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket().apply {
                soTimeout = 1000
                broadcast = true
            }
            val query = buildString {
                append("M-SEARCH * HTTP/1.1\r\n")
                append("HOST: 239.255.255.250:1900\r\n")
                append("MAN: \"ssdp:discover\"\r\n")
                append("MX: 2\r\n")
                append("ST: ssdp:all\r\n\r\n")
            }.toByteArray(Charsets.UTF_8)

            val group = InetAddress.getByName("239.255.255.250")
            socket.send(DatagramPacket(query, query.size, group, 1900))

            val deadline = System.currentTimeMillis() + timeoutMs
            val buffer = ByteArray(4096)
            while (System.currentTimeMillis() < deadline) {
                try {
                    val packet = DatagramPacket(buffer, buffer.size)
                    socket.receive(packet)
                    val response = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val host = packet.address.hostAddress ?: continue
                    val parsed = WifiDiscoveryParser.parseSsdpResponse(host, response)
                    if (parsed != null) {
                        found.putIfAbsent(parsed.discoveryId, parsed)
                    }
                } catch (_: SocketTimeoutException) {
                    // Continue until deadline
                }
            }
        } catch (_: Throwable) {
            // Network or multicast isolation; return whatever was discovered cleanly.
        } finally {
            runCatching { socket?.close() }
            runCatching {
                if (multicastLock?.isHeld == true) multicastLock.release()
            }
        }
        found.values.toList()
    }

    private fun fetchDialFriendlyName(host: String): String? = runCatching {
        val conn = (java.net.URL("http://$host:8009/ssdp/device-desc.xml").openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 1000
            readTimeout = 1000
        }
        conn.inputStream.bufferedReader().use { reader ->
            val xml = reader.readText()
            Regex("<friendlyName>(.*?)</friendlyName>", RegexOption.IGNORE_CASE)
                .find(xml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        }
    }.getOrNull()

    internal fun mapMdnsService(
        serviceName: String,
        serviceType: String,
        host: String,
        port: Int
    ): DiscoveryResult {
        val lowerName = serviceName.lowercase()
        val (manufacturer, category, protocol, compat, reason) = when {
            serviceType.contains("androidtvremote2") -> listOf(
                if (lowerName.contains("xiaomi")) "Xiaomi"
                else if (lowerName.contains("tcl")) "TCL"
                else if (lowerName.contains("sony")) "Sony"
                else "Google TV",
                DeviceCategory.ANDROID_TV,
                ProtocolType.ANDROID_TV_REMOTE,
                CompatibilityStatus.REQUIRES_PAIRING,
                "Android TV / Google TV Remote Service detected. Requires pairing verification."
            )
            serviceType.contains("sony-bravia") -> listOf(
                "Sony",
                DeviceCategory.ANDROID_TV,
                ProtocolType.SONY_BRAVIA_IRCC,
                CompatibilityStatus.REQUIRES_PAIRING,
                "Sony Bravia service detected. Requires Pre-Shared Key or PIN."
            )
            serviceType.contains("samsung") -> listOf(
                "Samsung",
                DeviceCategory.SMART_TV,
                ProtocolType.SAMSUNG_WS,
                CompatibilityStatus.REQUIRES_PAIRING,
                "Samsung Smart TV service detected. Requires on-TV approval."
            )
            serviceType.contains("googlecast") -> listOf(
                "Google / Cast",
                DeviceCategory.GOOGLE_TV,
                ProtocolType.ANDROID_TV_REMOTE,
                CompatibilityStatus.UNVERIFIED_COMPATIBILITY,
                "Cast receiver found; remote control requires Android TV Remote v2 or IR."
            )
            else -> listOf(
                "Unknown",
                DeviceCategory.SMART_TV,
                null,
                CompatibilityStatus.UNSUPPORTED,
                "Discovered via mDNS ($serviceType), but no supported remote-control protocol matched."
            )
        }

        @Suppress("UNCHECKED_CAST")
        return DiscoveryResult(
            discoveryId = "mdns_${host}_$port",
            displayName = serviceName,
            manufacturer = manufacturer as String,
            model = "Network Device",
            category = category as DeviceCategory,
            connectionMethod = ConnectionMethod.WIFI,
            serviceType = serviceType,
            ipAddress = host,
            port = port,
            detectedProtocol = protocol as ProtocolType?,
            compatibilityStatus = compat as CompatibilityStatus,
            compatibilityReason = reason as String
        )
    }

    internal fun parseSsdpResponse(host: String, raw: String): DiscoveryResult? {
        val headers = raw.lines()
            .mapNotNull { line ->
                val idx = line.indexOf(':')
                if (idx <= 0) null
                else line.substring(0, idx).trim().lowercase() to line.substring(idx + 1).trim()
            }
            .toMap()

        val server = headers["server"].orEmpty()
        val st = headers["st"].orEmpty()
        val combined = "$server $st ${headers["location"].orEmpty()}".lowercase()

        if (combined.isBlank()) return null

        return when {
            combined.contains("samsung") -> DiscoveryResult(
                discoveryId = "ssdp_samsung_$host",
                displayName = "Samsung Smart TV ($host)",
                manufacturer = "Samsung",
                model = "Smart TV",
                category = DeviceCategory.SMART_TV,
                connectionMethod = ConnectionMethod.WIFI,
                serviceType = "SSDP",
                ipAddress = host,
                port = 8001,
                detectedProtocol = ProtocolType.SAMSUNG_WS,
                compatibilityStatus = CompatibilityStatus.REQUIRES_PAIRING,
                compatibilityReason = "Samsung Smart TV detected via SSDP. Pair via WebSocket (8001/8002)."
            )
            combined.contains("webos") || combined.contains("lge") -> DiscoveryResult(
                discoveryId = "ssdp_lg_$host",
                displayName = "LG webOS TV ($host)",
                manufacturer = "LG",
                model = "webOS TV",
                category = DeviceCategory.SMART_TV,
                connectionMethod = ConnectionMethod.WIFI,
                serviceType = "SSDP",
                ipAddress = host,
                port = 3000,
                detectedProtocol = ProtocolType.LG_WEBOS_SSAP,
                compatibilityStatus = CompatibilityStatus.REQUIRES_PAIRING,
                compatibilityReason = "LG webOS TV detected via SSDP. Pair via SSAP (3000)."
            )
            combined.contains("bravia") || combined.contains("sony") -> DiscoveryResult(
                discoveryId = "ssdp_sony_$host",
                displayName = "Sony Bravia TV ($host)",
                manufacturer = "Sony",
                model = "Bravia TV",
                category = DeviceCategory.ANDROID_TV,
                connectionMethod = ConnectionMethod.WIFI,
                serviceType = "SSDP",
                ipAddress = host,
                port = 80,
                detectedProtocol = ProtocolType.SONY_BRAVIA_IRCC,
                compatibilityStatus = CompatibilityStatus.REQUIRES_PAIRING,
                compatibilityReason = "Sony Bravia detected via SSDP. Configure PSK in TV Network Settings."
            )
            combined.contains("amazon") || combined.contains("fire") -> DiscoveryResult(
                discoveryId = "ssdp_firetv_$host",
                displayName = "Amazon Fire TV ($host)",
                manufacturer = "Amazon",
                model = "Fire TV",
                category = DeviceCategory.FIRE_TV,
                connectionMethod = ConnectionMethod.WIFI,
                serviceType = "SSDP",
                ipAddress = host,
                port = 8080,
                detectedProtocol = ProtocolType.FIRE_TV_REMOTE,
                compatibilityStatus = CompatibilityStatus.UNVERIFIED_COMPATIBILITY,
                compatibilityReason = "Fire TV detected on LAN; requires supported control integration."
            )
            else -> null
        }
    }
}
