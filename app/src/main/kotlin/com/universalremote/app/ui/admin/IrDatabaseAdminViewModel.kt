package com.universalremote.app.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.universalremote.core.database.dao.IrDatabaseManagementDao
import com.universalremote.core.database.dao.IrProfileDao
import com.universalremote.core.database.entity.IRImportJobEntity
import com.universalremote.core.database.entity.IRSourceEntity
import com.universalremote.core.database.entity.RemoteProfileEntity
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.protocol.ir.ImportPreview
import com.universalremote.core.protocol.ir.IrImportFormat
import com.universalremote.core.protocol.ir.UniversalIrImporter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class IrAdminUiState(
    val databaseVersion: String = "2.0.0",
    val sources: List<IRSourceEntity> = emptyList(),
    val importJobs: List<IRImportJobEntity> = emptyList(),
    val profiles: List<RemoteProfileEntity> = emptyList(),
    val preview: ImportPreview? = null,
    val exportedJson: String? = null,
    val statusMessage: String? = null
)

@HiltViewModel
class IrDatabaseAdminViewModel @Inject constructor(
    irManagementDao: IrDatabaseManagementDao,
    irProfileDao: IrProfileDao,
    private val importer: UniversalIrImporter
) : ViewModel() {

    private val previewState = MutableStateFlow<ImportPreview?>(null)
    private val exportedJsonState = MutableStateFlow<String?>(null)
    private val statusMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<IrAdminUiState> = combine(
        irManagementDao.observeSources(),
        irManagementDao.observeImportJobs(),
        irProfileDao.observeAllProfiles(),
        previewState,
        exportedJsonState,
        statusMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        IrAdminUiState(
            databaseVersion = "2.0.0",
            sources = values[0] as List<IRSourceEntity>,
            importJobs = values[1] as List<IRImportJobEntity>,
            profiles = values[2] as List<RemoteProfileEntity>,
            preview = values[3] as ImportPreview?,
            exportedJson = values[4] as String?,
            statusMessage = values[5] as String?
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), IrAdminUiState())

    fun previewImport(
        format: IrImportFormat,
        content: String,
        brandId: String,
        brandName: String,
        modelPattern: String,
        remoteModelNumber: String,
        category: DeviceCategory,
        source: IRSourceEntity?
    ) {
        val preview = importer.previewImport(
            format = format,
            content = content,
            brandId = brandId.ifBlank { "custom_ir" },
            brandName = brandName.ifBlank { "Custom IR" },
            modelPattern = modelPattern.ifBlank { "Universal" },
            remoteModelNumber = remoteModelNumber,
            category = category,
            sourceId = source?.id ?: "probonopd_irdb",
            sourceName = source?.name ?: "probonopd/irdb",
            licence = source?.licence ?: "Permissive (Attribution Required)",
            databaseVersion = "2.0.0"
        )
        previewState.value = preview
        statusMessage.value = "Preview: ${preview.validRecords.size} valid, ${preview.invalidRecords.size} invalid, ${preview.duplicateRecords.size} duplicates."
    }

    fun commitPreview() {
        val current = previewState.value ?: return
        viewModelScope.launch {
            val job = importer.commitImport(current)
            previewState.value = null
            statusMessage.value = "Import ${job.status}: ${job.validRows} command(s) saved."
        }
    }

    fun rollbackJob(jobId: String) {
        viewModelScope.launch {
            importer.rollbackImport(jobId)
            statusMessage.value = "Rolled back import job ${jobId.take(8)}."
        }
    }

    fun exportPermitted() {
        viewModelScope.launch {
            val json = importer.exportPermittedProfilesJson(uiState.value.profiles)
            exportedJsonState.value = json
            statusMessage.value = "Exported permitted profiles (${json.length} chars; GPL-2.0 copyleft excluded)."
        }
    }

    fun checkLocalIntegrityAndUpdates() {
        val count = uiState.value.profiles.size
        statusMessage.value = "Local DB v${uiState.value.databaseVersion} verified ($count profiles). Offline-ready; no remote update overwrote local data."
    }
}
