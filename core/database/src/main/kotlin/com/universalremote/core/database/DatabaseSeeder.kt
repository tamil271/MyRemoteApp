package com.universalremote.core.database

import com.universalremote.core.database.entity.DeviceBrandEntity
import com.universalremote.core.database.entity.DeviceModelEntity
import com.universalremote.core.database.entity.DeviceProtocolEntity
import com.universalremote.core.database.entity.RemoteProfileEntity
import com.universalremote.core.database.entity.RoomEntity
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.ProtocolType
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Populates the local catalog of brands, models, protocols, and default rooms.
 * Note: Never seeds fabricated paired devices or unverified IR codes as verified.
 */
@Singleton
class DatabaseSeeder @Inject constructor(
    private val database: UniversalRemoteDatabase
) {
    suspend fun seedInitialCatalogIfNeeded() {
        val roomDao = database.roomDao()
        val catalogDao = database.catalogDao()
        val irProfileDao = database.irProfileDao()

        roomDao.insertAllIgnore(
            listOf(
                RoomEntity(id = "living_room", name = "Living Room", iconName = "weekend", sortOrder = 0),
                RoomEntity(id = "bedroom", name = "Bedroom", iconName = "bed", sortOrder = 1),
                RoomEntity(id = "office", name = "Office", iconName = "desk", sortOrder = 2)
            )
        )

        catalogDao.insertProtocols(
            listOf(
                DeviceProtocolEntity(
                    protocolType = ProtocolType.SAMSUNG_WS,
                    displayName = "Samsung Smart TV (WebSocket)",
                    connectionMethod = ConnectionMethod.WIFI,
                    requiresPairing = true,
                    supportsDiscovery = true,
                    description = "Local network WebSocket remote control (ports 8001/8002) with on-TV pairing approval."
                ),
                DeviceProtocolEntity(
                    protocolType = ProtocolType.LG_WEBOS_SSAP,
                    displayName = "LG webOS (SSAP)",
                    connectionMethod = ConnectionMethod.WIFI,
                    requiresPairing = true,
                    supportsDiscovery = true,
                    description = "LG Simple Service Access Protocol over WebSocket (ports 3000/3001)."
                ),
                DeviceProtocolEntity(
                    protocolType = ProtocolType.SONY_BRAVIA_IRCC,
                    displayName = "Sony Bravia (IRCC-IP / REST)",
                    connectionMethod = ConnectionMethod.WIFI,
                    requiresPairing = true,
                    supportsDiscovery = true,
                    description = "Sony Bravia local HTTP/SOAP IRCC control with Pre-Shared Key or PIN pairing."
                ),
                DeviceProtocolEntity(
                    protocolType = ProtocolType.ANDROID_TV_REMOTE,
                    displayName = "Android TV / Google TV Remote",
                    connectionMethod = ConnectionMethod.WIFI,
                    requiresPairing = true,
                    supportsDiscovery = true,
                    description = "Google TV / Android TV Remote Service v2 over TLS (_androidtvremote2._tcp)."
                ),
                DeviceProtocolEntity(
                    protocolType = ProtocolType.FIRE_TV_REMOTE,
                    displayName = "Amazon Fire TV",
                    connectionMethod = ConnectionMethod.WIFI,
                    requiresPairing = true,
                    supportsDiscovery = true,
                    description = "Local network Fire TV control integration (requires device-side authorization)."
                ),
                DeviceProtocolEntity(
                    protocolType = ProtocolType.XIAOMI_TV_WIFI,
                    displayName = "Xiaomi TV (Wi-Fi / Android TV)",
                    connectionMethod = ConnectionMethod.WIFI,
                    requiresPairing = true,
                    supportsDiscovery = true,
                    description = "Xiaomi PatchWall / Android TV local control."
                ),
                DeviceProtocolEntity(
                    protocolType = ProtocolType.TCL_TV_WIFI,
                    displayName = "TCL TV (Wi-Fi / Google TV)",
                    connectionMethod = ConnectionMethod.WIFI,
                    requiresPairing = true,
                    supportsDiscovery = true,
                    description = "TCL Google TV / Smart TV local network control."
                ),
                DeviceProtocolEntity(
                    protocolType = ProtocolType.IR_NEC,
                    displayName = "Infrared (NEC)",
                    connectionMethod = ConnectionMethod.IR_BUILTIN,
                    requiresPairing = false,
                    supportsDiscovery = false,
                    description = "38 kHz NEC IR protocol via ConsumerIrManager or external USB-C IR."
                ),
                DeviceProtocolEntity(
                    protocolType = ProtocolType.IR_SONY_SIRC,
                    displayName = "Infrared (Sony SIRC)",
                    connectionMethod = ConnectionMethod.IR_BUILTIN,
                    requiresPairing = false,
                    supportsDiscovery = false,
                    description = "40 kHz Sony SIRC IR protocol."
                ),
                DeviceProtocolEntity(
                    protocolType = ProtocolType.IR_SAMSUNG32,
                    displayName = "Infrared (Samsung32)",
                    connectionMethod = ConnectionMethod.IR_BUILTIN,
                    requiresPairing = false,
                    supportsDiscovery = false,
                    description = "38 kHz Samsung32 IR protocol."
                ),
                DeviceProtocolEntity(
                    protocolType = ProtocolType.BT_HID_DEVICE,
                    displayName = "Bluetooth HID Remote",
                    connectionMethod = ConnectionMethod.BLUETOOTH,
                    requiresPairing = true,
                    supportsDiscovery = true,
                    description = "Standard Bluetooth HID profile for compatible Android TV / media devices."
                )
            )
        )

        val brands = listOf(
            DeviceBrandEntity("samsung", "Samsung", supportsWifi = true, supportsIr = true, supportsBluetooth = true),
            DeviceBrandEntity("lg", "LG", supportsWifi = true, supportsIr = true, supportsBluetooth = true),
            DeviceBrandEntity("sony", "Sony", supportsWifi = true, supportsIr = true, supportsBluetooth = true),
            DeviceBrandEntity("panasonic", "Panasonic", supportsWifi = false, supportsIr = true, supportsBluetooth = false),
            DeviceBrandEntity("tcl", "TCL", supportsWifi = true, supportsIr = true, supportsBluetooth = true),
            DeviceBrandEntity("xiaomi", "Xiaomi", supportsWifi = true, supportsIr = true, supportsBluetooth = true),
            DeviceBrandEntity("amazon", "Amazon Fire TV", supportsWifi = true, supportsIr = false, supportsBluetooth = true),
            DeviceBrandEntity("google", "Google TV / Android TV", supportsWifi = true, supportsIr = false, supportsBluetooth = true),
            DeviceBrandEntity("tata_play", "Tata Play", supportsWifi = false, supportsIr = true, supportsBluetooth = false),
            DeviceBrandEntity("airtel", "Airtel Digital TV", supportsWifi = false, supportsIr = true, supportsBluetooth = false),
            DeviceBrandEntity("dish_tv", "Dish TV", supportsWifi = false, supportsIr = true, supportsBluetooth = false),
            DeviceBrandEntity("sun_direct", "Sun Direct", supportsWifi = false, supportsIr = true, supportsBluetooth = false),
            DeviceBrandEntity("videocon_d2h", "Videocon d2h", supportsWifi = false, supportsIr = true, supportsBluetooth = false)
        )
        catalogDao.insertBrands(brands)

        val models = listOf(
            DeviceModelEntity("samsung_smart_tv", "samsung", "Smart TV (Tizen)", DeviceCategory.SMART_TV, ProtocolType.SAMSUNG_WS),
            DeviceModelEntity("samsung_ir_tv", "samsung", "Traditional / IR TV", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_SAMSUNG32),
            DeviceModelEntity("lg_webos", "lg", "webOS Smart TV", DeviceCategory.SMART_TV, ProtocolType.LG_WEBOS_SSAP),
            DeviceModelEntity("lg_ir_tv", "lg", "Traditional / IR TV", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC),
            DeviceModelEntity("sony_bravia", "sony", "Bravia Android / Smart TV", DeviceCategory.ANDROID_TV, ProtocolType.SONY_BRAVIA_IRCC),
            DeviceModelEntity("sony_ir_tv", "sony", "Traditional / IR TV", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_SONY_SIRC),
            DeviceModelEntity("panasonic_ir", "panasonic", "Viera / IR TV", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_PANASONIC),
            DeviceModelEntity("tcl_google_tv", "tcl", "Google TV / Smart TV", DeviceCategory.GOOGLE_TV, ProtocolType.ANDROID_TV_REMOTE),
            DeviceModelEntity("tcl_ir_tv", "tcl", "IR TV", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC),
            DeviceModelEntity("xiaomi_tv", "xiaomi", "Mi TV / PatchWall", DeviceCategory.ANDROID_TV, ProtocolType.ANDROID_TV_REMOTE),
            DeviceModelEntity("xiaomi_ir_tv", "xiaomi", "IR TV", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC),
            DeviceModelEntity("fire_tv_stick", "amazon", "Fire TV Stick / Cube", DeviceCategory.FIRE_TV, ProtocolType.FIRE_TV_REMOTE),
            DeviceModelEntity("google_tv_generic", "google", "Google TV / Chromecast", DeviceCategory.GOOGLE_TV, ProtocolType.ANDROID_TV_REMOTE),
            DeviceModelEntity("tata_play_stb", "tata_play", "Tata Play HD / Binge+ STB", DeviceCategory.DTH_SET_TOP_BOX, ProtocolType.IR_NEC),
            DeviceModelEntity("airtel_stb", "airtel", "Airtel Xstream / HD STB", DeviceCategory.DTH_SET_TOP_BOX, ProtocolType.IR_NEC),
            DeviceModelEntity("dish_tv_stb", "dish_tv", "DishTV NXT / HD STB", DeviceCategory.DTH_SET_TOP_BOX, ProtocolType.IR_NEC),
            DeviceModelEntity("sun_direct_stb", "sun_direct", "Sun Direct HD STB", DeviceCategory.DTH_SET_TOP_BOX, ProtocolType.IR_NEC),
            DeviceModelEntity("videocon_d2h_stb", "videocon_d2h", "d2h HD STB", DeviceCategory.DTH_SET_TOP_BOX, ProtocolType.IR_NEC)
        )
        catalogDao.insertModels(models)

        // Register profile templates; marked isHardwareVerified = false until verified against real hardware.
        irProfileDao.upsertProfiles(
            listOf(
                RemoteProfileEntity("ir_samsung_tv_1", "samsung", "Samsung TV (Standard)", "Samsung IR Profile #1", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_SAMSUNG32, false, "Pending physical hardware verification"),
                RemoteProfileEntity("ir_lg_tv_1", "lg", "LG TV (NEC)", "LG IR Profile #1", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC, false, "Pending physical hardware verification"),
                RemoteProfileEntity("ir_sony_tv_1", "sony", "Sony TV (SIRC 12-bit)", "Sony IR Profile #1", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_SONY_SIRC, false, "Pending physical hardware verification"),
                RemoteProfileEntity("ir_panasonic_tv_1", "panasonic", "Panasonic TV", "Panasonic IR Profile #1", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_PANASONIC, false, "Pending physical hardware verification"),
                RemoteProfileEntity("ir_tcl_tv_1", "tcl", "TCL TV", "TCL IR Profile #1", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC, false, "Pending physical hardware verification"),
                RemoteProfileEntity("ir_xiaomi_tv_1", "xiaomi", "Xiaomi Mi TV", "Xiaomi IR Profile #1", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC, false, "Pending physical hardware verification"),
                RemoteProfileEntity("ir_tata_play_1", "tata_play", "Tata Play STB", "Tata Play IR Profile #1", DeviceCategory.DTH_SET_TOP_BOX, ProtocolType.IR_NEC, false, "Pending physical hardware verification"),
                RemoteProfileEntity("ir_airtel_1", "airtel", "Airtel Digital TV STB", "Airtel IR Profile #1", DeviceCategory.DTH_SET_TOP_BOX, ProtocolType.IR_NEC, false, "Pending physical hardware verification"),
                RemoteProfileEntity("ir_dish_tv_1", "dish_tv", "Dish TV STB", "Dish TV IR Profile #1", DeviceCategory.DTH_SET_TOP_BOX, ProtocolType.IR_NEC, false, "Pending physical hardware verification"),
                RemoteProfileEntity("ir_sun_direct_1", "sun_direct", "Sun Direct STB", "Sun Direct IR Profile #1", DeviceCategory.DTH_SET_TOP_BOX, ProtocolType.IR_NEC, false, "Pending physical hardware verification"),
                RemoteProfileEntity("ir_videocon_1", "videocon_d2h", "Videocon d2h STB", "Videocon d2h IR Profile #1", DeviceCategory.DTH_SET_TOP_BOX, ProtocolType.IR_NEC, false, "Pending physical hardware verification")
            )
        )
    }
}
