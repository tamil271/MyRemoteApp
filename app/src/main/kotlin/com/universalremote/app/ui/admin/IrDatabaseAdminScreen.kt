package com.universalremote.app.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.protocol.ir.IrImportFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IrDatabaseAdminScreen(
    onBack: () -> Unit,
    viewModel: IrDatabaseAdminViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedFormat by remember { mutableStateOf(IrImportFormat.CSV) }
    var selectedSourceId by remember { mutableStateOf("probonopd_irdb") }
    var brandName by remember { mutableStateOf("Haier") }
    var modelPattern by remember { mutableStateOf("LE32K6000") }
    var remoteModelNumber by remember { mutableStateOf("HTR-A18M") }
    var rawInput by remember {
        mutableStateOf(
            "functionname,protocol,device,subdevice,function\n" +
                "KEY_POWER,NEC,4,-1,8\n" +
                "KEY_VOLUMEUP,NEC,4,-1,2\n" +
                "KEY_VOLUMEDOWN,NEC,4,-1,3\n" +
                "KEY_MUTE,NEC,4,-1,9"
        )
    }

    val selectedSource = state.sources.firstOrNull { it.id == selectedSourceId }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("IR Database Admin", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Database Version: ${state.databaseVersion}", fontWeight = FontWeight.SemiBold)
                        Text("Stored Profiles: ${state.profiles.size} • Offline-First Room DB", style = MaterialTheme.typography.bodySmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { viewModel.checkLocalIntegrityAndUpdates() }) {
                                Text("Verify / Check Updates")
                            }
                            OutlinedButton(onClick = { viewModel.exportPermitted() }) {
                                Text("Export Permitted")
                            }
                        }
                    }
                }
            }

            state.statusMessage?.let { msg ->
                item {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }

            item {
                Text("Source & Licence Attribution", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.sources.forEach { src ->
                        FilterChip(
                            selected = src.id == selectedSourceId,
                            onClick = { selectedSourceId = src.id },
                            label = { Text("${src.name} (${src.licence})") }
                        )
                    }
                }
                selectedSource?.let { src ->
                    Text(
                        "Attribution: ${src.attributionText} • Commercial redistribution: ${if (src.commercialRedistributionAllowed) "Allowed" else "Restricted"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                Text("Import Dataset", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IrImportFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = fmt == selectedFormat,
                            onClick = { selectedFormat = fmt },
                            label = { Text(fmt.name) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = brandName, onValueChange = { brandName = it }, label = { Text("Brand") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = modelPattern, onValueChange = { modelPattern = it }, label = { Text("Device Model") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(value = remoteModelNumber, onValueChange = { remoteModelNumber = it }, label = { Text("Remote Model Number") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = { rawInput = it },
                    label = { Text("Dataset (${selectedFormat.name})") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            viewModel.previewImport(
                                format = selectedFormat,
                                content = rawInput,
                                brandId = brandName.lowercase().replace(" ", "_"),
                                brandName = brandName,
                                modelPattern = modelPattern,
                                remoteModelNumber = remoteModelNumber,
                                category = DeviceCategory.TRADITIONAL_TV,
                                source = selectedSource
                            )
                        }
                    ) { Text("Preview Import") }

                    Button(
                        enabled = (state.preview?.validRecords?.isNotEmpty() == true),
                        onClick = { viewModel.commitPreview() }
                    ) { Text("Commit Valid") }
                }
            }

            state.preview?.let { p ->
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Preview Summary", fontWeight = FontWeight.SemiBold)
                            Text("Valid: ${p.validRecords.size} • Invalid: ${p.invalidRecords.size} • Duplicates: ${p.duplicateRecords.size}")
                            p.invalidRecords.take(3).forEach { inv ->
                                Text("Line ${inv.lineNumber}: ${inv.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            state.exportedJson?.let { exported ->
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("Permitted Export Preview (JSON)", fontWeight = FontWeight.SemiBold)
                            Text(exported.take(500), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            item {
                Text("Import History & Rollback", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }

            items(state.importJobs, key = { it.id }) { job ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${job.sourceName} • ${job.format} [${job.status}]", fontWeight = FontWeight.SemiBold)
                        Text("Valid: ${job.validRows}, Invalid: ${job.invalidRows}, Duplicates: ${job.duplicateRows}", style = MaterialTheme.typography.bodySmall)
                        if (job.status == "COMMITTED") {
                            OutlinedButton(onClick = { viewModel.rollbackJob(job.id) }) {
                                Text("Rollback Import")
                            }
                        }
                    }
                }
            }
        }
    }
}
