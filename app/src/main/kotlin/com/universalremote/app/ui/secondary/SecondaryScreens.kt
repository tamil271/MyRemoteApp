package com.universalremote.app.ui.secondary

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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.universalremote.core.model.IrHardwareStatus
import com.universalremote.core.model.PairingState
import com.universalremote.core.security.ThemePreference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingScreen(
    onBack: () -> Unit,
    onPaired: (String) -> Unit,
    viewModel: PairingViewModel = hiltViewModel()
) {
    val device by viewModel.device.collectAsStateWithLifecycle()
    val pairingState by viewModel.pairingState.collectAsStateWithLifecycle()
    var pinInput by remember { mutableStateOf("") }

    LaunchedEffect(device?.id) {
        if (device != null && pairingState is PairingState.NotRequired) {
            viewModel.startPairing()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Pair Device", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            device?.let { dev ->
                Text(dev.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Protocol: ${dev.protocol.name} • Endpoint: ${dev.ipAddress ?: dev.bluetoothAddress ?: "Local"}")

                Button(onClick = { viewModel.startPairing() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Start Pairing Handshake")
                }

                when (val state = pairingState) {
                    is PairingState.AwaitingPin -> {
                        Text(state.prompt, style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(
                            value = pinInput,
                            onValueChange = { pinInput = it },
                            label = { Text("Pairing PIN / Pre-Shared Key") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Button(
                            onClick = { viewModel.submitPin(pinInput) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Verify & Save") }
                    }
                    is PairingState.AwaitingDeviceConfirmation -> {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Text(state.prompt, modifier = Modifier.padding(16.dp))
                        }
                    }
                    is PairingState.Paired -> {
                        Text("Paired successfully!", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                        Button(onClick = { onPaired(dev.id) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Open Remote")
                        }
                    }
                    is PairingState.Rejected -> {
                        Text("Pairing rejected: ${state.reason}", color = MaterialTheme.colorScheme.error)
                    }
                    is PairingState.Failed -> {
                        Text("Pairing failed: ${state.reason}", color = MaterialTheme.colorScheme.error)
                    }
                    PairingState.NotRequired -> {
                        Text("This device protocol does not require pairing or pairing has not started yet.")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceSettingsScreen(
    onBack: () -> Unit,
    onDeleted: () -> Unit,
    viewModel: DeviceSettingsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val device = state.device

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Device Settings", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        if (device == null) {
            Column(modifier = Modifier.padding(padding).padding(20.dp)) {
                Text("Device not found.")
            }
            return@Scaffold
        }

        var nameText by remember(device.id, device.name) { mutableStateOf(device.name) }
        var ipText by remember(device.id, device.ipAddress) { mutableStateOf(device.ipAddress ?: "") }
        var portText by remember(device.id, device.port) { mutableStateOf(device.port?.toString() ?: "") }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            state.feedbackMessage?.let { msg ->
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(msg, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = { nameText = it },
                    label = { Text("Device Name") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { viewModel.renameDevice(nameText) }) {
                    Text("Save Name")
                }
            }

            if (device.ipAddress != null || !device.protocol.name.startsWith("IR_")) {
                item {
                    OutlinedTextField(
                        value = ipText,
                        onValueChange = { ipText = it },
                        label = { Text("IP Address") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it },
                        label = { Text("Port") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { viewModel.updateEndpoint(ipText, portText.toIntOrNull()) }) {
                            Text("Update IP / Port")
                        }
                        Button(onClick = { viewModel.autoFindPort(ipText) }) {
                            Text("Auto-Find Port")
                        }
                    }
                }
            }

            if (device.protocol.name.startsWith("IR_")) {
                item {
                    Text("IR Profile & Testing", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Button(onClick = { viewModel.testIrSignal() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Send Test NEC IR Pulse")
                    }
                    Spacer(Modifier.height(8.dp))
                    state.irProfiles.forEach { profile ->
                        FilterChip(
                            selected = device.irProfileId == profile.id,
                            onClick = { viewModel.selectIrProfile(profile.id) },
                            label = { Text("${profile.name} (${if (profile.isHardwareVerified) "Verified" else "Unverified"})") }
                        )
                    }
                }
            }

            item {
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { viewModel.deleteDevice(onDeleted) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = null)
                    Text("  Remove Device")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    onBack: () -> Unit,
    viewModel: DiagnosticsViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val dateFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Connection Diagnostics", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Hardware & Transport Status", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text("Wi-Fi / LAN Connected: ${if (state.wifiConnected) "Yes" else "No"}")
                        Text(
                            "IR Hardware: " + when (val ir = state.irStatus) {
                                is IrHardwareStatus.Available -> "Built-in IR Blaster Available"
                                is IrHardwareStatus.ExternalUsbConnected -> "External USB-C IR (${ir.deviceName})"
                                IrHardwareStatus.NoBuiltInEmitter -> "Not present on this phone"
                            }
                        )
                        Text("Bluetooth: Supported=${state.bluetoothSupported}, Enabled=${state.bluetoothEnabled}")
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Connection & Command Logs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedButton(onClick = { viewModel.clearLogs() }) { Text("Clear") }
                }
            }

            items(state.logs, key = { it.id }) { log ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            "${dateFormat.format(Date(log.timestamp))} • ${log.eventType} [${log.status}]",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(log.details, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenDiagnostics: () -> Unit = {},
    onOpenIrDatabaseAdmin: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    var showAdvanced by remember { mutableStateOf(false) }
    var showAdmin by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Settings", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePreference.entries.forEach { theme ->
                        FilterChip(
                            selected = prefs.themePreference == theme,
                            onClick = { viewModel.setTheme(theme) },
                            label = { Text(theme.name) }
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Haptic Feedback", style = MaterialTheme.typography.titleSmall)
                        Text("Vibrate on remote button press", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = prefs.hapticFeedbackEnabled, onCheckedChange = { viewModel.setHaptics(it) })
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Optional Cloud Backup", style = MaterialTheme.typography.titleSmall)
                        Text("Disabled by default. Local control never requires cloud or login.", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = prefs.cloudBackupEnabled, onCheckedChange = { viewModel.setCloudBackup(it) })
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Help & About", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("My Remote v1.0.0 • Local-first Wi-Fi, IR & Bluetooth control.", style = MaterialTheme.typography.bodySmall)
                        Text("IR attribution: irdb by Simon Peter and contributors (https://github.com/probonopd/irdb).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { showAdvanced = !showAdvanced },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (showAdvanced) "Hide Advanced Settings" else "Advanced Settings")
                }
            }

            if (showAdvanced) {
                item {
                    OutlinedButton(
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Hardware & Connection Diagnostics")
                    }
                }
                item {
                    OutlinedButton(
                        onClick = { showAdmin = !showAdmin },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (showAdmin) "Hide Administrator Tools" else "Administrator Tools")
                    }
                }
                if (showAdmin) {
                    item {
                        Button(
                            onClick = onOpenIrDatabaseAdmin,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("IR Database Import & Management (Admin)")
                        }
                    }
                }
            }
        }
    }
}
