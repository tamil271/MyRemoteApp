package com.universalremote.core.protocol.ir

import com.universalremote.core.database.dao.CatalogDao
import com.universalremote.core.database.dao.IrDatabaseManagementDao
import com.universalremote.core.database.dao.IrProfileDao
import com.universalremote.core.database.entity.DeviceBrandEntity
import com.universalremote.core.database.entity.IRCodeEntity
import com.universalremote.core.database.entity.IRImportJobEntity
import com.universalremote.core.database.entity.IRTestResultEntity
import com.universalremote.core.database.entity.RemoteProfileEntity
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.IRVerificationStatus
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommandType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

enum class IrImportFormat {
    CSV,
    JSON,
    PRONTO_HEX,
    RAW_TIMINGS
}

data class ParsedIrCommand(
    val commandType: RemoteCommandType,
    val originalButtonName: String,
    val protocol: ProtocolType,
    val irProtocolName: String,
    val frequencyHz: Int,
    val patternMicros: List<Int>,
    val deviceCode: Int? = null,
    val subdeviceCode: Int? = null,
    val functionCode: Int? = null,
    val prontoHex: String? = null
)

data class InvalidIrRecord(
    val lineNumber: Int,
    val rawLine: String,
    val reason: String
)

data class ImportPreview(
    val jobId: String,
    val format: IrImportFormat,
    val brandId: String,
    val brandName: String,
    val modelPattern: String,
    val remoteModelNumber: String,
    val category: DeviceCategory,
    val sourceId: String,
    val sourceName: String,
    val licence: String,
    val databaseVersion: String,
    val totalRows: Int,
    val validRecords: List<ParsedIrCommand>,
    val invalidRecords: List<InvalidIrRecord>,
    val duplicateRecords: List<ParsedIrCommand>
)

@Serializable
data class ExportedIrProfile(
    val profileId: String,
    val brandId: String,
    val name: String,
    val modelPattern: String,
    val remoteModelNumber: String,
    val sourceId: String,
    val licence: String,
    val verificationStatus: String,
    val commands: List<ExportedIrCommand>
)

@Serializable
data class ExportedIrCommand(
    val commandType: String,
    val originalButtonName: String,
    val protocol: String,
    val frequencyHz: Int,
    val patternMicros: List<Int>,
    val prontoHex: String? = null
)

object CommandNameMapper {
    fun map(rawName: String): RemoteCommandType? {
        val norm = rawName.trim()
            .uppercase()
            .removePrefix("KEY_")
            .removePrefix("BTN_")
            .replace("-", "_")
            .replace(" ", "_")
        return when (norm) {
            "POWER", "PWR", "POWER_TOGGLE" -> RemoteCommandType.POWER
            "POWER_ON", "PWR_ON", "ON" -> RemoteCommandType.POWER_ON
            "POWER_OFF", "PWR_OFF", "OFF", "STANDBY" -> RemoteCommandType.POWER_OFF
            "VOLUME_UP", "VOL_UP", "VOLUMEUP", "VOLUP", "VOL+", "V+" -> RemoteCommandType.VOLUME_UP
            "VOLUME_DOWN", "VOL_DOWN", "VOL_DN", "VOLUMEDOWN", "VOLDOWN", "VOL-", "V-" -> RemoteCommandType.VOLUME_DOWN
            "MUTE", "VOL_MUTE", "SILENCE" -> RemoteCommandType.MUTE
            "CHANNEL_UP", "CH_UP", "CHANNELUP", "CH+", "PROG_UP" -> RemoteCommandType.CHANNEL_UP
            "CHANNEL_DOWN", "CH_DOWN", "CH_DN", "CHANNELDOWN", "CH-", "PROG_DOWN" -> RemoteCommandType.CHANNEL_DOWN
            "HOME", "SMART", "SMART_HUB" -> RemoteCommandType.HOME
            "MENU", "SETUP", "OPTIONS" -> RemoteCommandType.MENU
            "BACK", "RETURN", "PREV" -> RemoteCommandType.BACK
            "OK", "ENTER", "SELECT", "CENTER", "DPAD_CENTER" -> RemoteCommandType.OK
            "UP", "DPAD_UP", "CURSOR_UP" -> RemoteCommandType.UP
            "DOWN", "DPAD_DOWN", "CURSOR_DOWN" -> RemoteCommandType.DOWN
            "LEFT", "DPAD_LEFT", "CURSOR_LEFT" -> RemoteCommandType.LEFT
            "RIGHT", "DPAD_RIGHT", "CURSOR_RIGHT" -> RemoteCommandType.RIGHT
            "SOURCE", "INPUT", "INPUT_SOURCE", "AV", "HDMI" -> RemoteCommandType.INPUT_SOURCE
            "GUIDE", "EPG", "PROGRAM_GUIDE" -> RemoteCommandType.GUIDE
            "INFO", "DISPLAY", "STATUS" -> RemoteCommandType.INFO
            "PLAY" -> RemoteCommandType.PLAY
            "PAUSE" -> RemoteCommandType.PAUSE
            "STOP" -> RemoteCommandType.STOP
            "REWIND", "REW", "FB" -> RemoteCommandType.REWIND
            "FAST_FORWARD", "FF", "FFWD", "FWD" -> RemoteCommandType.FAST_FORWARD
            "0", "DIGIT_0", "NUM_0", "NUMBER_0" -> RemoteCommandType.NUMBER_0
            "1", "DIGIT_1", "NUM_1", "NUMBER_1" -> RemoteCommandType.NUMBER_1
            "2", "DIGIT_2", "NUM_2", "NUMBER_2" -> RemoteCommandType.NUMBER_2
            "3", "DIGIT_3", "NUM_3", "NUMBER_3" -> RemoteCommandType.NUMBER_3
            "4", "DIGIT_4", "NUM_4", "NUMBER_4" -> RemoteCommandType.NUMBER_4
            "5", "DIGIT_5", "NUM_5", "NUMBER_5" -> RemoteCommandType.NUMBER_5
            "6", "DIGIT_6", "NUM_6", "NUMBER_6" -> RemoteCommandType.NUMBER_6
            "7", "DIGIT_7", "NUM_7", "NUMBER_7" -> RemoteCommandType.NUMBER_7
            "8", "DIGIT_8", "NUM_8", "NUMBER_8" -> RemoteCommandType.NUMBER_8
            "9", "DIGIT_9", "NUM_9", "NUMBER_9" -> RemoteCommandType.NUMBER_9
            "EXIT" -> RemoteCommandType.EXIT
            "SETTINGS" -> RemoteCommandType.SETTINGS
            else -> null
        }
    }
}

object ProntoHexParser {
    fun parse(prontoHex: String): Result<Pair<Int, List<Int>>> {
        val tokens = prontoHex.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.size < 6) {
            return Result.failure(IllegalArgumentException("Pronto Hex too short (${tokens.size} words)"))
        }
        val words = tokens.map {
            it.toIntOrNull(16) ?: return Result.failure(IllegalArgumentException("Invalid hex word '$it'"))
        }
        if (words[0] != 0x0000) {
            return Result.failure(IllegalArgumentException("Only raw Pronto format (0000) is supported; got ${tokens[0]}"))
        }
        val freqDivider = words[1]
        if (freqDivider <= 0) {
            return Result.failure(IllegalArgumentException("Invalid Pronto frequency divider: $freqDivider"))
        }
        val freqHz = (1_000_000.0 / (freqDivider * 0.241246)).roundToInt()
        if (freqHz !in 15_000..65_000) {
            return Result.failure(IllegalArgumentException("Carrier frequency $freqHz Hz outside valid IR range"))
        }
        val pairCount1 = words[2]
        val pairCount2 = words[3]
        val expectedDataWords = (pairCount1 + pairCount2) * 2
        val availableData = words.drop(4)
        if (availableData.size < expectedDataWords || expectedDataWords < 4) {
            return Result.failure(IllegalArgumentException("Pronto burst count mismatch (expected $expectedDataWords, got ${availableData.size})"))
        }
        val unitMicros = 1_000_000.0 / freqHz
        val pattern = availableData.take(expectedDataWords).map { (it * unitMicros).roundToInt().coerceAtLeast(1) }
        return Result.success(freqHz to pattern)
    }
}

@Singleton
class UniversalIrImporter @Inject constructor(
    private val catalogDao: CatalogDao,
    private val irProfileDao: IrProfileDao,
    private val irManagementDao: IrDatabaseManagementDao
) {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun previewImport(
        format: IrImportFormat,
        content: String,
        brandId: String,
        brandName: String,
        modelPattern: String,
        remoteModelNumber: String = "",
        category: DeviceCategory = DeviceCategory.TRADITIONAL_TV,
        sourceId: String = "probonopd_irdb",
        sourceName: String = "probonopd/irdb",
        licence: String = "Permissive (Attribution Required)",
        databaseVersion: String = "2.0.0"
    ): ImportPreview {
        val valid = mutableListOf<ParsedIrCommand>()
        val invalid = mutableListOf<InvalidIrRecord>()
        val duplicates = mutableListOf<ParsedIrCommand>()
        val seenCommands = mutableSetOf<RemoteCommandType>()
        var totalRows = 0

        fun acceptParsed(parsed: ParsedIrCommand) {
            if (!seenCommands.add(parsed.commandType)) {
                duplicates.add(parsed)
            } else {
                valid.add(parsed)
            }
        }

        when (format) {
            IrImportFormat.CSV -> {
                val lines = content.lines()
                lines.forEachIndexed { idx, raw ->
                    val line = raw.trim()
                    if (line.isBlank() || line.startsWith("#")) return@forEachIndexed
                    if (idx == 0 && line.lowercase().startsWith("functionname")) return@forEachIndexed
                    totalRows++
                    val cols = line.split(",").map { it.trim() }
                    if (cols.size < 5) {
                        invalid.add(InvalidIrRecord(idx + 1, line, "Expected 5 CSV columns: functionname,protocol,device,subdevice,function"))
                        return@forEachIndexed
                    }
                    val btnName = cols[0]
                    val protoName = cols[1]
                    val device = cols[2].toIntOrNull()
                    val subdevice = cols[3].toIntOrNull() ?: -1
                    val function = cols[4].toIntOrNull()
                    val cmdType = CommandNameMapper.map(btnName)
                    if (cmdType == null) {
                        invalid.add(InvalidIrRecord(idx + 1, line, "Unmapped button name '$btnName'"))
                        return@forEachIndexed
                    }
                    if (device == null || function == null || device !in 0..255 || function !in 0..255) {
                        invalid.add(InvalidIrRecord(idx + 1, line, "Invalid device/function code (${cols[2]}, ${cols[4]})"))
                        return@forEachIndexed
                    }
                    val encoded = encodeProtocol(protoName, device, subdevice, function)
                    if (encoded == null) {
                        invalid.add(InvalidIrRecord(idx + 1, line, "Unsupported IR protocol '$protoName'"))
                        return@forEachIndexed
                    }
                    val (protoEnum, freqHz, pattern) = encoded
                    acceptParsed(
                        ParsedIrCommand(
                            commandType = cmdType,
                            originalButtonName = btnName,
                            protocol = protoEnum,
                            irProtocolName = protoName.uppercase(),
                            frequencyHz = freqHz,
                            patternMicros = pattern,
                            deviceCode = device,
                            subdeviceCode = subdevice,
                            functionCode = function
                        )
                    )
                }
            }

            IrImportFormat.PRONTO_HEX -> {
                val lines = content.lines()
                lines.forEachIndexed { idx, raw ->
                    val line = raw.trim()
                    if (line.isBlank() || line.startsWith("#")) return@forEachIndexed
                    totalRows++
                    val sepIdx = line.indexOfAny(charArrayOf(':', '=', ','))
                    if (sepIdx <= 0) {
                        invalid.add(InvalidIrRecord(idx + 1, line, "Expected 'BUTTON: 0000 ...' format"))
                        return@forEachIndexed
                    }
                    val btnName = line.substring(0, sepIdx).trim()
                    val pronto = line.substring(sepIdx + 1).trim()
                    val cmdType = CommandNameMapper.map(btnName)
                    if (cmdType == null) {
                        invalid.add(InvalidIrRecord(idx + 1, line, "Unmapped button name '$btnName'"))
                        return@forEachIndexed
                    }
                    ProntoHexParser.parse(pronto).fold(
                        onSuccess = { (freq, pattern) ->
                            acceptParsed(
                                ParsedIrCommand(
                                    commandType = cmdType,
                                    originalButtonName = btnName,
                                    protocol = ProtocolType.IR_RAW_TIMING,
                                    irProtocolName = "PRONTO_HEX",
                                    frequencyHz = freq,
                                    patternMicros = pattern,
                                    prontoHex = pronto
                                )
                            )
                        },
                        onFailure = { err ->
                            invalid.add(InvalidIrRecord(idx + 1, line, err.message ?: "Invalid Pronto Hex"))
                        }
                    )
                }
            }

            IrImportFormat.RAW_TIMINGS -> {
                val lines = content.lines()
                lines.forEachIndexed { idx, raw ->
                    val line = raw.trim()
                    if (line.isBlank() || line.startsWith("#")) return@forEachIndexed
                    totalRows++
                    val cols = line.split(",").map { it.trim() }
                    if (cols.size < 6) {
                        invalid.add(InvalidIrRecord(idx + 1, line, "Expected 'BUTTON,freqHz,t1,t2,...' (>=4 timings)"))
                        return@forEachIndexed
                    }
                    val btnName = cols[0]
                    val freq = cols[1].toIntOrNull()
                    val timings = cols.drop(2).mapNotNull { it.toIntOrNull() }
                    val cmdType = CommandNameMapper.map(btnName)
                    if (cmdType == null) {
                        invalid.add(InvalidIrRecord(idx + 1, line, "Unmapped button name '$btnName'"))
                        return@forEachIndexed
                    }
                    if (freq == null || freq !in 15_000..65_000) {
                        invalid.add(InvalidIrRecord(idx + 1, line, "Invalid carrier frequency '${cols[1]}'"))
                        return@forEachIndexed
                    }
                    if (timings.size != cols.size - 2 || timings.any { it <= 0 } || timings.size < 4) {
                        invalid.add(InvalidIrRecord(idx + 1, line, "Invalid raw microsecond timings"))
                        return@forEachIndexed
                    }
                    acceptParsed(
                        ParsedIrCommand(
                            commandType = cmdType,
                            originalButtonName = btnName,
                            protocol = ProtocolType.IR_RAW_TIMING,
                            irProtocolName = "RAW",
                            frequencyHz = freq,
                            patternMicros = timings
                        )
                    )
                }
            }

            IrImportFormat.JSON -> {
                val root = runCatching { json.parseToJsonElement(content) }.getOrElse {
                    invalid.add(InvalidIrRecord(1, content.take(80), "Invalid JSON: ${it.message}"))
                    return ImportPreview(
                        jobId = UUID.randomUUID().toString(),
                        format = format,
                        brandId = brandId,
                        brandName = brandName,
                        modelPattern = modelPattern,
                        remoteModelNumber = remoteModelNumber,
                        category = category,
                        sourceId = sourceId,
                        sourceName = sourceName,
                        licence = licence,
                        databaseVersion = databaseVersion,
                        totalRows = 1,
                        validRecords = emptyList(),
                        invalidRecords = invalid,
                        duplicateRecords = emptyList()
                    )
                }
                val items = if (root is kotlinx.serialization.json.JsonArray) {
                    root
                } else {
                    root.jsonObject["commands"]?.jsonArray ?: kotlinx.serialization.json.JsonArray(emptyList())
                }
                items.forEachIndexed { idx, el ->
                    totalRows++
                    val obj = el.jsonObject
                    val btnName = obj["command"]?.jsonPrimitive?.content
                        ?: obj["button"]?.jsonPrimitive?.content
                        ?: obj["functionname"]?.jsonPrimitive?.content
                        ?: ""
                    val cmdType = CommandNameMapper.map(btnName)
                    if (cmdType == null) {
                        invalid.add(InvalidIrRecord(idx + 1, el.toString().take(80), "Unmapped button '$btnName'"))
                        return@forEachIndexed
                    }
                    val pronto = obj["prontoHex"]?.jsonPrimitive?.content
                    val rawTimings = obj["patternMicros"]?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull }
                    val freq = obj["frequencyHz"]?.jsonPrimitive?.intOrNull ?: 38_000
                    when {
                        !pronto.isNullOrBlank() -> {
                            ProntoHexParser.parse(pronto).fold(
                                onSuccess = { (pFreq, pattern) ->
                                    acceptParsed(ParsedIrCommand(cmdType, btnName, ProtocolType.IR_RAW_TIMING, "PRONTO_HEX", pFreq, pattern, prontoHex = pronto))
                                },
                                onFailure = { err -> invalid.add(InvalidIrRecord(idx + 1, el.toString().take(80), err.message ?: "Bad Pronto Hex")) }
                            )
                        }
                        rawTimings != null && rawTimings.size >= 4 && rawTimings.all { it > 0 } && freq in 15_000..65_000 -> {
                            acceptParsed(ParsedIrCommand(cmdType, btnName, ProtocolType.IR_RAW_TIMING, "RAW", freq, rawTimings))
                        }
                        else -> {
                            val proto = obj["protocol"]?.jsonPrimitive?.content ?: ""
                            val dev = obj["device"]?.jsonPrimitive?.intOrNull
                            val sub = obj["subdevice"]?.jsonPrimitive?.intOrNull ?: -1
                            val fn = obj["function"]?.jsonPrimitive?.intOrNull
                            val enc = if (dev != null && fn != null) encodeProtocol(proto, dev, sub, fn) else null
                            if (enc != null) {
                                acceptParsed(ParsedIrCommand(cmdType, btnName, enc.first, proto.uppercase(), enc.second, enc.third, dev, sub, fn))
                            } else {
                                invalid.add(InvalidIrRecord(idx + 1, el.toString().take(80), "Missing valid Pronto Hex, raw timings, or supported protocol/device/function"))
                            }
                        }
                    }
                }
            }
        }

        return ImportPreview(
            jobId = UUID.randomUUID().toString(),
            format = format,
            brandId = brandId,
            brandName = brandName,
            modelPattern = modelPattern,
            remoteModelNumber = remoteModelNumber,
            category = category,
            sourceId = sourceId,
            sourceName = sourceName,
            licence = licence,
            databaseVersion = databaseVersion,
            totalRows = totalRows,
            validRecords = valid,
            invalidRecords = invalid,
            duplicateRecords = duplicates
        )
    }

    suspend fun commitImport(preview: ImportPreview): IRImportJobEntity {
        val now = System.currentTimeMillis()
        val profileId = "imp_${preview.brandId.lowercase()}_${preview.jobId.take(8)}"
        val primaryProtocol = preview.validRecords.firstOrNull()?.protocol ?: ProtocolType.IR_NEC

        catalogDao.insertBrands(
            listOf(
                DeviceBrandEntity(
                    id = preview.brandId.lowercase(),
                    name = preview.brandName,
                    supportsWifi = false,
                    supportsIr = true,
                    supportsBluetooth = false
                )
            )
        )

        if (preview.validRecords.isNotEmpty()) {
            irProfileDao.upsertProfiles(
                listOf(
                    RemoteProfileEntity(
                        id = profileId,
                        brandId = preview.brandId.lowercase(),
                        modelPattern = preview.modelPattern,
                        name = "${preview.brandName} ${preview.modelPattern} (${preview.sourceName})",
                        category = preview.category,
                        protocol = primaryProtocol,
                        isHardwareVerified = false,
                        verificationNotes = "Imported from ${preview.sourceName} (${preview.licence}); pending hardware test",
                        remoteModelNumber = preview.remoteModelNumber,
                        sourceId = preview.sourceId,
                        licence = preview.licence,
                        databaseVersion = preview.databaseVersion,
                        verificationStatus = IRVerificationStatus.VALIDATED,
                        importJobId = preview.jobId,
                        importedAt = now
                    )
                )
            )

            irProfileDao.upsertIrCodes(
                preview.validRecords.map { cmd ->
                    IRCodeEntity(
                        id = "${profileId}_${cmd.commandType.name}",
                        profileId = profileId,
                        commandType = cmd.commandType,
                        irProtocol = cmd.irProtocolName,
                        frequencyHz = cmd.frequencyHz,
                        patternMicros = cmd.patternMicros,
                        isHardwareVerified = false,
                        originalButtonName = cmd.originalButtonName,
                        deviceCode = cmd.deviceCode,
                        subdeviceCode = cmd.subdeviceCode,
                        functionCode = cmd.functionCode,
                        prontoHex = cmd.prontoHex,
                        importJobId = preview.jobId,
                        verificationStatus = IRVerificationStatus.VALIDATED
                    )
                }
            )
        }

        val job = IRImportJobEntity(
            id = preview.jobId,
            sourceId = preview.sourceId,
            sourceName = preview.sourceName,
            format = preview.format.name,
            databaseVersion = preview.databaseVersion,
            importedAt = now,
            totalRows = preview.totalRows,
            validRows = preview.validRecords.size,
            invalidRows = preview.invalidRecords.size,
            duplicateRows = preview.duplicateRecords.size,
            status = if (preview.validRecords.isNotEmpty()) "COMMITTED" else "REJECTED_EMPTY",
            summaryNotes = "${preview.brandName} ${preview.modelPattern} (${preview.licence})"
        )
        irManagementDao.insertImportJob(job)
        return job
    }

    suspend fun rollbackImport(jobId: String) {
        irManagementDao.deleteCodesForJob(jobId)
        irManagementDao.deleteProfilesForJob(jobId)
        irManagementDao.updateImportJobStatus(jobId, "ROLLED_BACK")
    }

    suspend fun recordHardwareVerification(
        profileId: String,
        deviceModel: String,
        remoteModelNumber: String,
        commandType: RemoteCommandType,
        deviceResponded: Boolean,
        notes: String = ""
    ) {
        val status = if (deviceResponded) IRVerificationStatus.HARDWARE_VERIFIED else IRVerificationStatus.FAILED
        irManagementDao.insertTestResult(
            IRTestResultEntity(
                id = UUID.randomUUID().toString(),
                profileId = profileId,
                deviceModel = deviceModel,
                remoteModelNumber = remoteModelNumber,
                commandType = commandType,
                testedAt = System.currentTimeMillis(),
                deviceResponded = deviceResponded,
                status = status,
                notes = notes
            )
        )
        irProfileDao.updateCodeVerification(profileId, commandType, deviceResponded, status)
        if (deviceResponded) {
            irProfileDao.updateProfileVerification(
                profileId = profileId,
                verified = true,
                status = IRVerificationStatus.HARDWARE_VERIFIED,
                notes = "Hardware verified on $deviceModel ($commandType)"
            )
        }
    }

    suspend fun exportPermittedProfilesJson(profiles: List<RemoteProfileEntity>): String {
        val allCodes = irManagementDao.getAllIrCodes().groupBy { it.profileId }
        val permitted = profiles.filterNot { it.licence.contains("GPL-2.0", ignoreCase = true) }
        val exported = permitted.map { p ->
            ExportedIrProfile(
                profileId = p.id,
                brandId = p.brandId,
                name = p.name,
                modelPattern = p.modelPattern,
                remoteModelNumber = p.remoteModelNumber,
                sourceId = p.sourceId,
                licence = p.licence,
                verificationStatus = p.verificationStatus.name,
                commands = allCodes[p.id].orEmpty().map { c ->
                    ExportedIrCommand(
                        commandType = c.commandType.name,
                        originalButtonName = c.originalButtonName,
                        protocol = c.irProtocol,
                        frequencyHz = c.frequencyHz,
                        patternMicros = c.patternMicros,
                        prontoHex = c.prontoHex
                    )
                }
            )
        }
        return json.encodeToString(exported)
    }

    private fun encodeProtocol(
        protocolName: String,
        device: Int,
        subdevice: Int,
        function: Int
    ): Triple<ProtocolType, Int, List<Int>>? {
        return when (protocolName.trim().uppercase()) {
            "NEC", "NEC1", "NEC2", "NECX2" -> {
                val (freq, pattern) = IrProtocolEncoder.encodeNec(device, function)
                Triple(ProtocolType.IR_NEC, freq, pattern.toList())
            }
            "SAMSUNG", "SAMSUNG32" -> {
                val (freq, pattern) = IrProtocolEncoder.encodeSamsung32(device, function)
                Triple(ProtocolType.IR_SAMSUNG32, freq, pattern.toList())
            }
            "SONY", "SONY12", "SIRC" -> {
                val (freq, pattern) = IrProtocolEncoder.encodeSonySirc12(device, function)
                Triple(ProtocolType.IR_SONY_SIRC, freq, pattern.toList())
            }
            else -> null
        }
    }
}
