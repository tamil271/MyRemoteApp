package com.universalremote.core.database

import com.universalremote.core.database.entity.DeviceBrandEntity
import com.universalremote.core.database.entity.DeviceModelEntity
import com.universalremote.core.database.entity.DeviceProtocolEntity
import com.universalremote.core.database.entity.IRCodeEntity
import com.universalremote.core.database.entity.IRSourceEntity
import com.universalremote.core.database.entity.RemoteProfileEntity
import com.universalremote.core.database.entity.RoomEntity
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommandType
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
        val irManagementDao = database.irManagementDao()

        irManagementDao.upsertSources(
            listOf(
                IRSourceEntity(
                    id = "probonopd_irdb",
                    name = "probonopd/irdb",
                    repositoryUrl = "https://github.com/probonopd/irdb",
                    licence = "Permissive (Attribution Required)",
                    attributionRequired = true,
                    attributionText = "irdb by Simon Peter and contributors (https://github.com/probonopd/irdb)",
                    commercialRedistributionAllowed = true,
                    format = "CSV (functionname,protocol,device,subdevice,function)",
                    notes = "Crowdsourced protocol/device/subdevice/function CSV repository."
                ),
                IRSourceEntity(
                    id = "maxpi_irdb",
                    name = "MaxPi-Dude/irdb-infrared-remote-control-codes",
                    repositoryUrl = "https://github.com/MaxPi-Dude/irdb-infrared-remote-control-codes",
                    licence = "Community / Fork of probonopd/irdb",
                    attributionRequired = true,
                    attributionText = "MaxPi-Dude & probonopd/irdb contributors",
                    commercialRedistributionAllowed = true,
                    format = "JSON / Pronto Hex / Text",
                    notes = "Community fork/mirror with Pronto Hex and JSON wrappers."
                ),
                IRSourceEntity(
                    id = "openinfrared",
                    name = "openinfrared/database",
                    repositoryUrl = "https://github.com/openinfrared/database",
                    licence = "GPL-2.0 (Copyleft)",
                    attributionRequired = true,
                    attributionText = "openinfrared/database (GPL-2.0)",
                    commercialRedistributionAllowed = false,
                    format = "JSON (Pronto Hex)",
                    notes = "GPL-2.0 copyleft dataset; user-initiated local import only unless app is GPL-2.0."
                ),
                IRSourceEntity(
                    id = "irremote_esp8266",
                    name = "crankyoldgit/IRremoteESP8266",
                    repositoryUrl = "https://github.com/crankyoldgit/IRremoteESP8266",
                    licence = "LGPL-2.1",
                    attributionRequired = true,
                    attributionText = "IRremoteESP8266 contributors (LGPL-2.1)",
                    commercialRedistributionAllowed = true,
                    format = "Protocol Spec / Raw / State-Based AC",
                    notes = "Protocol timing reference including state-based AC encoders."
                )
            )
        )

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
            DeviceBrandEntity("normal_tv", "Normal TV (IR)", supportsWifi = false, supportsIr = true, supportsBluetooth = false),
            DeviceBrandEntity("haier", "Haier", supportsWifi = true, supportsIr = true, supportsBluetooth = true),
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
            DeviceModelEntity("normal_tv_nec", "normal_tv", "Normal TV Remote (NEC 38kHz)", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC),
            DeviceModelEntity("normal_tv_samsung", "normal_tv", "Normal TV Remote (Samsung32)", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_SAMSUNG32),
            DeviceModelEntity("normal_tv_sony", "normal_tv", "Normal TV Remote (Sony SIRC)", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_SONY_SIRC),
            DeviceModelEntity("haier_ir_tv", "haier", "Haier TV (IR Remote)", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC),
            DeviceModelEntity("haier_android_tv", "haier", "Haier Android / Google TV (Wi-Fi)", DeviceCategory.ANDROID_TV, ProtocolType.ANDROID_TV_REMOTE),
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
                RemoteProfileEntity("ir_normal_tv_nec", "normal_tv", "Normal TV (Standard NEC)", "Standard NEC 38kHz TV Remote", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC, false, "Standard NEC template; verify with your TV"),
                RemoteProfileEntity("ir_normal_tv_samsung", "normal_tv", "Normal TV (Samsung32)", "Standard Samsung32 TV Remote", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_SAMSUNG32, false, "Standard Samsung32 template; verify with your TV"),
                RemoteProfileEntity("ir_haier_tv_1", "haier", "Haier TV (Code Set 1 - 0x00)", "Haier NEC 0x00FF TV Profile", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC, false, "Haier NEC 0x00 code set"),
                RemoteProfileEntity("ir_haier_tv_2", "haier", "Haier TV (Code Set 2 - 0x04)", "Haier NEC 0x04 TV Profile", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC, false, "Haier NEC 0x04 code set"),
                RemoteProfileEntity("ir_haier_tv_3", "haier", "Haier TV (Code Set 3 - 0xBF)", "Haier NEC 0xBF TV Profile", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC, false, "Haier NEC 0xBF OEM code set"),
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

        val necCommands = mapOf(
            RemoteCommandType.POWER to 0x08,
            RemoteCommandType.INPUT_SOURCE to 0x0B,
            RemoteCommandType.VOLUME_UP to 0x02,
            RemoteCommandType.VOLUME_DOWN to 0x03,
            RemoteCommandType.MUTE to 0x09,
            RemoteCommandType.CHANNEL_UP to 0x00,
            RemoteCommandType.CHANNEL_DOWN to 0x01,
            RemoteCommandType.UP to 0x40,
            RemoteCommandType.DOWN to 0x41,
            RemoteCommandType.LEFT to 0x07,
            RemoteCommandType.RIGHT to 0x06,
            RemoteCommandType.OK to 0x44,
            RemoteCommandType.BACK to 0x28,
            RemoteCommandType.HOME to 0x79,
            RemoteCommandType.MENU to 0x43,
            RemoteCommandType.NUMBER_0 to 0x10,
            RemoteCommandType.NUMBER_1 to 0x11,
            RemoteCommandType.NUMBER_2 to 0x12,
            RemoteCommandType.NUMBER_3 to 0x13,
            RemoteCommandType.NUMBER_4 to 0x14,
            RemoteCommandType.NUMBER_5 to 0x15,
            RemoteCommandType.NUMBER_6 to 0x16,
            RemoteCommandType.NUMBER_7 to 0x17,
            RemoteCommandType.NUMBER_8 to 0x18,
            RemoteCommandType.NUMBER_9 to 0x19
        )
        irProfileDao.upsertIrCodes(
            necCommands.map { (cmd, code) ->
                IRCodeEntity(
                    id = "ir_normal_tv_nec_${cmd.name}",
                    profileId = "ir_normal_tv_nec",
                    commandType = cmd,
                    irProtocol = "NEC",
                    frequencyHz = 38_000,
                    patternMicros = encodeStandardNec(address = 0x04, command = code),
                    isHardwareVerified = false
                )
            }
        )

        val haierSet1 = mapOf(
            RemoteCommandType.POWER to 0x45,
            RemoteCommandType.MUTE to 0x47,
            RemoteCommandType.VOLUME_UP to 0x09,
            RemoteCommandType.VOLUME_DOWN to 0x15,
            RemoteCommandType.CHANNEL_UP to 0x46,
            RemoteCommandType.CHANNEL_DOWN to 0x44,
            RemoteCommandType.UP to 0x40,
            RemoteCommandType.DOWN to 0x19,
            RemoteCommandType.LEFT to 0x07,
            RemoteCommandType.RIGHT to 0x0D,
            RemoteCommandType.OK to 0x1C,
            RemoteCommandType.BACK to 0x43,
            RemoteCommandType.MENU to 0x4A,
            RemoteCommandType.HOME to 0x42,
            RemoteCommandType.INPUT_SOURCE to 0x52,
            RemoteCommandType.NUMBER_0 to 0x16,
            RemoteCommandType.NUMBER_1 to 0x0C,
            RemoteCommandType.NUMBER_2 to 0x18,
            RemoteCommandType.NUMBER_3 to 0x5E,
            RemoteCommandType.NUMBER_4 to 0x08,
            RemoteCommandType.NUMBER_5 to 0x1C,
            RemoteCommandType.NUMBER_6 to 0x5A,
            RemoteCommandType.NUMBER_7 to 0x42,
            RemoteCommandType.NUMBER_8 to 0x52,
            RemoteCommandType.NUMBER_9 to 0x4A
        )
        irProfileDao.upsertIrCodes(
            haierSet1.map { (cmd, code) ->
                IRCodeEntity(
                    id = "ir_haier_tv_1_${cmd.name}",
                    profileId = "ir_haier_tv_1",
                    commandType = cmd,
                    irProtocol = "NEC",
                    frequencyHz = 38_000,
                    patternMicros = encodeStandardNec(address = 0x00, command = code),
                    isHardwareVerified = false
                )
            }
        )

        val haierSet2 = necCommands + (RemoteCommandType.POWER to 0x18)
        irProfileDao.upsertIrCodes(
            haierSet2.map { (cmd, code) ->
                IRCodeEntity(
                    id = "ir_haier_tv_2_${cmd.name}",
                    profileId = "ir_haier_tv_2",
                    commandType = cmd,
                    irProtocol = "NEC",
                    frequencyHz = 38_000,
                    patternMicros = encodeStandardNec(address = 0x04, command = code),
                    isHardwareVerified = false
                )
            }
        )

        irProfileDao.upsertIrCodes(
            necCommands.map { (cmd, code) ->
                IRCodeEntity(
                    id = "ir_haier_tv_3_${cmd.name}",
                    profileId = "ir_haier_tv_3",
                    commandType = cmd,
                    irProtocol = "NEC",
                    frequencyHz = 38_000,
                    patternMicros = encodeStandardNec(address = 0xBF, command = code),
                    isHardwareVerified = false
                )
            }
        )
    }

    private fun encodeStandardNec(address: Int, command: Int): List<Int> {
        val frame = (address and 0xFF) or
            (((address.inv()) and 0xFF) shl 8) or
            ((command and 0xFF) shl 16) or
            (((command.inv()) and 0xFF) shl 24)
        val out = ArrayList<Int>(67)
        out.add(9000)
        out.add(4500)
        for (i in 0 until 32) {
            out.add(560)
            out.add(if (((frame ushr i) and 1) == 1) 1690 else 560)
        }
        out.add(560)
        return out
    }
}
