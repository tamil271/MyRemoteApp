package com.universalremote.core.protocol.wifi

import com.universalremote.core.model.CompatibilityStatus
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.DiscoveryResult
import com.universalremote.core.model.ProtocolType

/**
 * Pure Kotlin parser for mDNS and SSDP responses.
 * Strictly separates network discovery from remote-control compatibility.
 */
object WifiDiscoveryParser {

    fun mapMdnsService(
        serviceName: String,
        serviceType: String,
        host: String,
        port: Int
    ): DiscoveryResult {
        val lowerName = serviceName.lowercase()
        val manufacturer: String
        val category: DeviceCategory
        val protocol: ProtocolType?
        val compat: CompatibilityStatus
        val reason: String

        when {
            serviceType.contains("adb") -> {
                manufacturer = if (lowerName.contains("amazon") || lowerName.contains("fire")) "Amazon" else "Android TV"
                category = if (manufacturer == "Amazon") DeviceCategory.FIRE_TV else DeviceCategory.ANDROID_TV
                protocol = ProtocolType.FIRE_TV_REMOTE
                compat = CompatibilityStatus.REQUIRES_PAIRING
                reason = "ADB service detected on port $port. Approve the on-screen debugging prompt to pair."
            }
            serviceType.contains("amzn-wplay") -> {
                manufacturer = "Amazon"
                category = DeviceCategory.FIRE_TV
                protocol = ProtocolType.FIRE_TV_REMOTE
                compat = CompatibilityStatus.REQUIRES_PAIRING
                reason = "Amazon Fire TV Stick detected. Enable ADB Debugging in Fire TV Settings and accept the on-screen prompt."
            }
            serviceType.contains("androidtvremote2") -> {
                manufacturer = when {
                    lowerName.contains("xiaomi") -> "Xiaomi"
                    lowerName.contains("tcl") -> "TCL"
                    lowerName.contains("sony") -> "Sony"
                    else -> "Google TV"
                }
                category = DeviceCategory.ANDROID_TV
                protocol = ProtocolType.ANDROID_TV_REMOTE
                compat = CompatibilityStatus.REQUIRES_PAIRING
                reason = "Android TV / Google TV Remote Service detected. Requires pairing verification."
            }
            serviceType.contains("sony-bravia") -> {
                manufacturer = "Sony"
                category = DeviceCategory.ANDROID_TV
                protocol = ProtocolType.SONY_BRAVIA_IRCC
                compat = CompatibilityStatus.REQUIRES_PAIRING
                reason = "Sony Bravia service detected. Requires Pre-Shared Key or PIN."
            }
            serviceType.contains("samsung") -> {
                manufacturer = "Samsung"
                category = DeviceCategory.SMART_TV
                protocol = ProtocolType.SAMSUNG_WS
                compat = CompatibilityStatus.REQUIRES_PAIRING
                reason = "Samsung Smart TV service detected. Requires on-TV approval."
            }
            serviceType.contains("googlecast") -> {
                manufacturer = "Google / Cast"
                category = DeviceCategory.GOOGLE_TV
                protocol = ProtocolType.ANDROID_TV_REMOTE
                compat = CompatibilityStatus.UNVERIFIED_COMPATIBILITY
                reason = "Cast receiver found; remote control requires Android TV Remote v2 or IR."
            }
            else -> {
                manufacturer = "Unknown"
                category = DeviceCategory.SMART_TV
                protocol = null
                compat = CompatibilityStatus.UNSUPPORTED
                reason = "Discovered via mDNS ($serviceType), but no supported remote-control protocol matched."
            }
        }

        val friendlyName = if (serviceName.startsWith("amzn.dmgr:", ignoreCase = true)) {
            "Amazon Fire TV ($host)"
        } else {
            serviceName
        }

        return DiscoveryResult(
            discoveryId = "mdns_${host}_$port",
            displayName = friendlyName,
            manufacturer = manufacturer,
            model = "Network Device",
            category = category,
            connectionMethod = ConnectionMethod.WIFI,
            serviceType = serviceType,
            ipAddress = host,
            port = if (protocol == ProtocolType.FIRE_TV_REMOTE) 5555 else port,
            detectedProtocol = protocol,
            compatibilityStatus = compat,
            compatibilityReason = reason
        )
    }

    fun parseSsdpResponse(host: String, raw: String): DiscoveryResult? {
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
                model = "Fire TV Stick",
                category = DeviceCategory.FIRE_TV,
                connectionMethod = ConnectionMethod.WIFI,
                serviceType = "SSDP",
                ipAddress = host,
                port = 5555,
                detectedProtocol = ProtocolType.FIRE_TV_REMOTE,
                compatibilityStatus = CompatibilityStatus.REQUIRES_PAIRING,
                compatibilityReason = "Fire TV detected on LAN. Enable ADB Debugging in Fire TV Developer Options and approve on-TV prompt."
            )
            else -> null
        }
    }
}
