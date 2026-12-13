package com.universalremote.core.protocol.ir

import com.universalremote.core.database.dao.CatalogDao
import com.universalremote.core.database.dao.IrDatabaseManagementDao
import com.universalremote.core.database.dao.IrProfileDao
import com.universalremote.core.database.entity.RemoteProfileEntity
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.IRVerificationStatus
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommandType
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalIrImporterTest {

    private val catalogDao: CatalogDao = mockk(relaxed = true)
    private val irProfileDao: IrProfileDao = mockk(relaxed = true)
    private val irManagementDao: IrDatabaseManagementDao = mockk(relaxed = true)
    private val importer = UniversalIrImporter(catalogDao, irProfileDao, irManagementDao)

    @Test
    fun `previewImport parses probonopd irdb CSV, detects duplicates and rejects invalid rows`() {
        val csv = """
            functionname,protocol,device,subdevice,function
            KEY_POWER,NEC,4,-1,8
            KEY_POWER,NEC,4,-1,8
            KEY_VOLUP,NEC,4,-1,2
            UNKNOWN_BTN,NEC,4,-1,99
            KEY_MUTE,UNKNOWN_PROTO,4,-1,9
            BAD_ROW,NEC
        """.trimIndent()

        val preview = importer.previewImport(
            format = IrImportFormat.CSV,
            content = csv,
            brandId = "haier",
            brandName = "Haier",
            modelPattern = "LE32K6000"
        )

        assertEquals(6, preview.totalRows)
        assertEquals(2, preview.validRecords.size)
        assertEquals(1, preview.duplicateRecords.size)
        assertEquals(3, preview.invalidRecords.size)
        assertEquals(RemoteCommandType.POWER, preview.validRecords[0].commandType)
        assertEquals("KEY_POWER", preview.validRecords[0].originalButtonName)
        assertEquals(38_000, preview.validRecords[0].frequencyHz)
    }

    @Test
    fun `previewImport parses Pronto Hex and rejects invalid frequency or format`() {
        val validPronto = "POWER: 0000 006D 0002 0000 0155 00AA 0016 0016"
        val badFormat = "MUTE: 0100 006D 0002 0000 0155 00AA 0016 0016"

        val preview = importer.previewImport(
            format = IrImportFormat.PRONTO_HEX,
            content = "$validPronto\n$badFormat",
            brandId = "lg",
            brandName = "LG",
            modelPattern = "TV"
        )

        assertEquals(1, preview.validRecords.size)
        assertEquals(1, preview.invalidRecords.size)
        assertTrue(preview.validRecords[0].frequencyHz in 37_500..38_500)
        assertEquals(4, preview.validRecords[0].patternMicros.size)
    }

    @Test
    fun `previewImport parses RAW_TIMINGS and JSON formats`() {
        val raw = "VOLUME_UP,38000,9000,4500,560,560"
        val rawPreview = importer.previewImport(IrImportFormat.RAW_TIMINGS, raw, "sony", "Sony", "Bravia")
        assertEquals(1, rawPreview.validRecords.size)
        assertEquals(listOf(9000, 4500, 560, 560), rawPreview.validRecords[0].patternMicros)

        val json = """
            {
              "commands": [
                {"command": "DIGIT_5", "protocol": "NEC", "device": 4, "subdevice": -1, "function": 21},
                {"command": "SOURCE", "protocol": "Samsung32", "device": 7, "subdevice": 7, "function": 1}
              ]
            }
        """.trimIndent()
        val jsonPreview = importer.previewImport(IrImportFormat.JSON, json, "samsung", "Samsung", "QLED")
        assertEquals(2, jsonPreview.validRecords.size)
        assertEquals(RemoteCommandType.NUMBER_5, jsonPreview.validRecords[0].commandType)
        assertEquals(RemoteCommandType.INPUT_SOURCE, jsonPreview.validRecords[1].commandType)
    }

    @Test
    fun `commitImport and rollbackImport persist and revert job records`() = runTest {
        val preview = importer.previewImport(
            format = IrImportFormat.CSV,
            content = "KEY_POWER,NEC,4,-1,8",
            brandId = "haier",
            brandName = "Haier",
            modelPattern = "LE32K6000"
        )
        val job = importer.commitImport(preview)
        assertEquals("COMMITTED", job.status)
        coVerify { irProfileDao.upsertProfiles(any()) }
        coVerify { irProfileDao.upsertIrCodes(any()) }
        coVerify { irManagementDao.insertImportJob(any()) }

        importer.rollbackImport(job.id)
        coVerify { irManagementDao.deleteCodesForJob(job.id) }
        coVerify { irManagementDao.deleteProfilesForJob(job.id) }
        coVerify { irManagementDao.updateImportJobStatus(job.id, "ROLLED_BACK") }
    }

    @Test
    fun `exportPermittedProfilesJson excludes GPL-2_0 copyleft profiles`() = runTest {
        io.mockk.coEvery { irManagementDao.getAllIrCodes() } returns emptyList()
        val profiles = listOf(
            RemoteProfileEntity("p1", "haier", "M1", "Permitted", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC, false, "", licence = "Permissive (Attribution Required)", verificationStatus = IRVerificationStatus.VALIDATED),
            RemoteProfileEntity("p2", "lg", "M2", "Restricted", DeviceCategory.TRADITIONAL_TV, ProtocolType.IR_NEC, false, "", licence = "GPL-2.0 (Copyleft)", verificationStatus = IRVerificationStatus.IMPORTED)
        )
        val exported = importer.exportPermittedProfilesJson(profiles)
        assertTrue(exported.contains("Permitted"))
        assertTrue(!exported.contains("Restricted"))
    }
}
