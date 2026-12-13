package com.universalremote.core.protocol.wifi

import com.universalremote.core.model.ProtocolType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Probes candidate TCP ports on a local-network device to automatically find
 * the active remote-control port (never fabricates open ports).
 */
object PortProber {

    fun candidatePortsFor(protocol: ProtocolType): List<Int> = when (protocol) {
        ProtocolType.FIRE_TV_REMOTE -> listOf(5555, 5556, 5557, 8080)
        ProtocolType.SAMSUNG_WS -> listOf(8001, 8002)
        ProtocolType.LG_WEBOS_SSAP -> listOf(3000, 3001)
        ProtocolType.SONY_BRAVIA_IRCC -> listOf(80, 443)
        ProtocolType.ANDROID_TV_REMOTE,
        ProtocolType.XIAOMI_TV_WIFI,
        ProtocolType.TCL_TV_WIFI -> listOf(6466, 6467, 5555)
        ProtocolType.GENERIC_NETWORK_STB -> listOf(8080, 80, 5555)
        else -> emptyList()
    }

    suspend fun findFirstOpenPort(
        host: String,
        candidatePorts: List<Int>,
        timeoutMs: Int = 900
    ): Int? = withContext(Dispatchers.IO) {
        for (port in candidatePorts) {
            val open = runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, port), timeoutMs)
                    true
                }
            }.getOrDefault(false)
            if (open) return@withContext port
        }
        null
    }
}
