package com.universalremote.app.ui.discovery

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.universalremote.core.command.DeviceCapabilityRegistry
import com.universalremote.core.model.CompatibilityStatus
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.DiscoveryResult
import com.universalremote.core.model.IrHardwareStatus
import com.universalremote.core.model.ProtocolType
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveryScreen(
    onBack: () -> Unit,
    onDeviceSaved: (deviceId: String, requiresPairing: Boolean) -> Unit,
    viewModel: DiscoveryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    val wifiPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { viewModel.startWifiScan() }

    val btPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { viewModel.scanBluetoothDevices() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = { Text("Add Device", fontWeight = FontWeight.Bold) }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Wi-Fi Scan") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Bluetooth") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Manual / IR") })
            }

            state.statusMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }

            when (selectedTab) {
                0 -> WifiDiscoveryTab(
                    state = state,
                    onScan = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            wifiPermLauncher.launch(arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES))
                        } else {
                            viewModel.startWifiScan()
                        }
                    },
                    onStop = { viewModel.stopWifiScan() },
                    onSelectResult = { result ->
                        scope.launch {
                            val saved = viewModel.saveDiscoveredDevice(result, roomId = "living_room")
                            if (saved != null) {
                                onDeviceSaved(saved.id, result.compatibilityStatus == CompatibilityStatus.REQUIRES_PAIRING)
                            }
                        }
                    }
                )
                1 -> BluetoothDiscoveryTab(
                    state = state,
                    onScan = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            btPermLauncher.launch(
                                arrayOf(
                                    Manifest.permission.BLUETOOTH_SCAN,
                                    Manifest.permission.BLUETOOTH_CONNECT
                                )
                            )
                        } else {
                            viewModel.scanBluetoothDevices()
                        }
                    },
                    onSelectResult = { result ->
                        scope.launch {
                            val saved = viewModel.saveDiscoveredDevice(result, roomId = "living_room")
                            if (saved != null) {
                                onDeviceSaved(saved.id, false)
                            }
                        }
                    }
                )
                2 -> ManualAndIrSetupTab(
                    state = state,
                    onSelectBrand = { viewModel.selectBrand(it) },
                    onSearchProfile = { viewModel.updateProfileSearchQuery(it) },
                    onTestProfilePower = { viewModel.testIrProfilePower(it) },
                    onVerifyProfile = { profileId, model, responded ->
                        viewModel.recordProfileVerification(profileId, model, "", responded)
                    },
                    onSaveManual = { name, brandName, modelName, category, protocol, ip, port, irProfileId ->
                        scope.launch {
                            val saved = viewModel.addManualDevice(
                                name = name,
                                manufacturer = brandName,
                                model = modelName,
                                category = category,
                                protocol = protocol,
                                ipAddress = ip,
                                port = port,
                                irProfileId = irProfileId,
                                roomId = "living_room"
                            )
                            val needsPairing = !protocol.name.startsWith("IR_")
                            onDeviceSaved(saved.id, needsPairing)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun WifiDiscoveryTab(
    state: DiscoveryUiState,
    onScan: () -> Unit,
    onStop: () -> Unit,
    onSelectResult: (DiscoveryResult) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onScan, modifier = Modifier.weight(1f)) {
                    Text(if (state.isScanningWifi) "Rescan Wi-Fi" else "Scan Local Network")
                }
                if (state.isScanningWifi) {
                    OutlinedButton(onClick = onStop) { Text("Stop") }
                }
            }
        }
        items(state.wifiResults, key = { it.discoveryId }) { result ->
            DiscoveryResultCard(result = result, onClick = { onSelectResult(result) })
        }
    }
}

@Composable
private fun BluetoothDiscoveryTab(
    state: DiscoveryUiState,
    onScan: () -> Unit,
    onSelectResult: (DiscoveryResult) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Button(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
                Text("Check Paired Bluetooth Devices")
            }
        }
        items(state.bluetoothResults, key = { it.discoveryId }) { result ->
            DiscoveryResultCard(result = result, onClick = { onSelectResult(result) })
        }
    }
}

@Composable
private fun DiscoveryResultCard(result: DiscoveryResult, onClick: () -> Unit) {
    val clickable = result.detectedProtocol != null && result.compatibilityStatus != CompatibilityStatus.UNSUPPORTED
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(result.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "${result.manufacturer} • ${result.ipAddress ?: result.bluetoothAddress ?: ""} • ${result.compatibilityStatus.name}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                result.compatibilityReason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ManualAndIrSetupTab(
    state: DiscoveryUiState,
    onSelectBrand: (String) -> Unit,
    onSearchProfile: (String) -> Unit,
    onTestProfilePower: (String) -> Unit,
    onVerifyProfile: (profileId: String, model: String, responded: Boolean) -> Unit,
    onSaveManual: (
        name: String,
        brand: String,
        model: String,
        category: DeviceCategory,
        protocol: ProtocolType,
        ip: String?,
        port: Int?,
        irProfileId: String?
    ) -> Unit
) {
    var deviceName by remember { mutableStateOf("") }
    var ipAddress by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("") }
    var selectedModelId by remember { mutableStateOf<String?>(null) }
    var selectedIrProfileId by remember { mutableStateOf<String?>(null) }
    var selectedCategoryFilter by remember { mutableStateOf("All") }
    var showAdvanced by remember { mutableStateOf(false) }

    val selectedBrand = state.brands.firstOrNull { it.id == state.selectedBrandId }
    val selectedModel = state.modelsForBrand.firstOrNull { it.id == selectedModelId }

    LaunchedEffect(state.modelsForBrand) {
        if (selectedModelId == null || state.modelsForBrand.none { it.id == selectedModelId }) {
            selectedModelId = state.modelsForBrand.firstOrNull()?.id
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            val irText = when (val ir = state.irHardwareStatus) {
                is IrHardwareStatus.Available -> "Built-in IR blaster detected"
                is IrHardwareStatus.ExternalUsbConnected -> "External USB-C IR detected: ${ir.deviceName}"
                IrHardwareStatus.NoBuiltInEmitter -> "No built-in IR blaster detected on this phone"
            }
            Text(irText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.profileSearchQuery,
                onValueChange = onSearchProfile,
                label = { Text("Search IR brand, model, or remote #") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            if (state.profileSearchQuery.isNotBlank() && state.searchedProfiles.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                state.searchedProfiles.take(5).forEach { p ->
                    Card(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${p.name} • ${p.protocol.name} [${p.verificationStatus.name}]", style = MaterialTheme.typography.labelLarge)
                            Text("Source: ${p.sourceId} • Model: ${p.modelPattern}", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(onClick = { onTestProfilePower(p.id) }) { Text("Test Power") }
                                OutlinedButton(onClick = { onVerifyProfile(p.id, p.modelPattern, true) }) { Text("Mark Working") }
                                Button(onClick = {
                                    onSaveManual(
                                        deviceName.ifBlank { p.name },
                                        p.brandId,
                                        p.modelPattern,
                                        p.category,
                                        p.protocol,
                                        null,
                                        null,
                                        p.id
                                    )
                                }) { Text("Use") }
                            }
                        }
                    }
                }
            }
        }

        item {
            Text("Device Type", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("All", "TV", "Streaming", "DTH Box").forEach { cat ->
                    FilterChip(
                        selected = selectedCategoryFilter == cat,
                        onClick = { selectedCategoryFilter = cat },
                        label = { Text(cat) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("1. Select Brand", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            val filteredBrands = when (selectedCategoryFilter) {
                "DTH Box" -> state.brands.filter { it.id in setOf("tata_play", "airtel", "dish_tv", "sun_direct", "videocon_d2h") }
                "Streaming" -> state.brands.filter { it.id in setOf("amazon", "google") }
                "TV" -> state.brands.filter { it.id !in setOf("tata_play", "airtel", "dish_tv", "sun_direct", "videocon_d2h", "amazon", "google") }
                else -> state.brands
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                filteredBrands.chunked(3).forEach { rowBrands ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowBrands.forEach { brand ->
                            FilterChip(
                                selected = brand.id == state.selectedBrandId,
                                onClick = {
                                    onSelectBrand(brand.id)
                                    selectedModelId = null
                                    selectedIrProfileId = null
                                },
                                label = { Text(brand.name) }
                            )
                        }
                    }
                }
            }
        }

        if (state.modelsForBrand.isNotEmpty()) {
            item {
                Text("2. Select Model / Type", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.modelsForBrand.forEach { model ->
                        FilterChip(
                            selected = model.id == selectedModelId,
                            onClick = { selectedModelId = model.id },
                            label = { Text("${model.modelName} • ${DeviceCapabilityRegistry.friendlyProtocolLabel(model.defaultProtocol)}") }
                        )
                    }
                }
            }
        }

        if (selectedModel != null) {
            item {
                OutlinedButton(
                    onClick = { showAdvanced = !showAdvanced },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (showAdvanced) "Hide Advanced Options" else "Advanced Options (IP, Port & IR Profiles)")
                }
            }
        }

        if (showAdvanced && selectedModel != null && selectedModel.defaultProtocol.name.startsWith("IR_") && state.irProfilesForBrand.isNotEmpty()) {
            item {
                Text("Select IR Profile", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                state.irProfilesForBrand.forEach { profile ->
                    FilterChip(
                        selected = profile.id == selectedIrProfileId,
                        onClick = { selectedIrProfileId = profile.id },
                        label = { Text("${profile.name} • ${if (profile.isHardwareVerified) "Verified" else "Unverified"}") }
                    )
                }
            }
        }

        if (showAdvanced && selectedModel != null && !selectedModel.defaultProtocol.name.startsWith("IR_")) {
            item {
                OutlinedTextField(
                    value = ipAddress,
                    onValueChange = { ipAddress = it },
                    label = { Text("Device IP Address (e.g. 192.168.1.50)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it },
                    label = { Text("Port (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
            }
        }

        item {
            OutlinedTextField(
                value = deviceName,
                onValueChange = { deviceName = it },
                label = { Text("Custom Device Name (optional)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Spacer(Modifier.height(12.dp))
            Button(
                enabled = (selectedBrand != null && selectedModel != null) || deviceName.isNotBlank(),
                onClick = {
                    if (selectedBrand != null && selectedModel != null) {
                        onSaveManual(
                            deviceName,
                            selectedBrand.name,
                            selectedModel.modelName,
                            selectedModel.category,
                            selectedModel.defaultProtocol,
                            ipAddress.takeIf { it.isNotBlank() },
                            portText.toIntOrNull(),
                            selectedIrProfileId ?: state.irProfilesForBrand.firstOrNull()?.id
                        )
                    } else if (deviceName.isNotBlank()) {
                        onSaveManual(
                            deviceName.trim(),
                            deviceName.trim(),
                            "Normal TV Remote (NEC 38kHz)",
                            DeviceCategory.TRADITIONAL_TV,
                            ProtocolType.IR_NEC,
                            null,
                            null,
                            "ir_normal_tv_nec"
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save Device")
            }
        }
    }
}
