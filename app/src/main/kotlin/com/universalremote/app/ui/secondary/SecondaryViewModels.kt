package com.universalremote.app.ui.secondary

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.universalremote.core.command.CommandRouter
import com.universalremote.core.database.DeviceRepository
import com.universalremote.core.database.entity.DeviceConnectionLogEntity
import com.universalremote.core.database.entity.RemoteProfileEntity
import com.universalremote.core.database.entity.RoomEntity
import com.universalremote.core.model.Device
import com.universalremote.core.model.IrHardwareStatus
import com.universalremote.core.model.PairingState
import com.universalremote.core.protocol.bluetooth.BluetoothDiscoveryManager
import com.universalremote.core.protocol.ir.IrCommunicationAdapter
import com.universalremote.core.protocol.ir.IrHardwareDetector
import com.universalremote.core.protocol.ir.IrProtocolEncoder
import com.universalremote.core.protocol.wifi.PortProber
import com.universalremote.core.protocol.wifi.WifiDiscoveryManager
import com.universalremote.core.security.ThemePreference
import com.universalremote.core.security.UserPreferences
import com.universalremote.core.security.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {
    fun completeOnboarding() {
        viewModelScope.launch {
            preferencesRepository.setOnboardingCompleted(true)
        }
    }
}

@HiltViewModel
class PairingViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val deviceRepository: DeviceRepository,
    private val commandRouter: CommandRouter
) : ViewModel() {
    private val deviceId: String = savedStateHandle["deviceId"] ?: ""
    val device: StateFlow<Device?> = deviceRepository.observeDevice(deviceId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _pairingState = MutableStateFlow<PairingState>(PairingState.NotRequired)
    val pairingState: StateFlow<PairingState> = _pairingState

    fun startPairing() {
        val target = device.value ?: return
        viewModelScope.launch {
            _pairingState.value = commandRouter.startPairing(target)
        }
    }

    fun submitPin(pin: String) {
        val target = device.value ?: return
        viewModelScope.launch {
            _pairingState.value = commandRouter.submitPairingPin(target, pin)
        }
    }
}

data class DeviceSettingsUiState(
    val device: Device? = null,
    val rooms: List<RoomEntity> = emptyList(),
    val irProfiles: List<RemoteProfileEntity> = emptyList(),
    val irHardwareStatus: IrHardwareStatus = IrHardwareStatus.NoBuiltInEmitter,
    val feedbackMessage: String? = null
)

@HiltViewModel
class DeviceSettingsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val deviceRepository: DeviceRepository,
    private val irHardwareDetector: IrHardwareDetector,
    private val irAdapter: IrCommunicationAdapter
) : ViewModel() {
    private val deviceId: String = savedStateHandle["deviceId"] ?: ""
    private val feedback = MutableStateFlow<String?>(null)

    val uiState: StateFlow<DeviceSettingsUiState> = combine(
        deviceRepository.observeDevice(deviceId),
        deviceRepository.observeRooms(),
        deviceRepository.observeAllIrProfiles(),
        feedback
    ) { device, rooms, profiles, msg ->
        DeviceSettingsUiState(
            device = device,
            rooms = rooms,
            irProfiles = profiles,
            irHardwareStatus = irHardwareDetector.getHardwareStatus(),
            feedbackMessage = msg
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DeviceSettingsUiState())

    fun renameDevice(newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            deviceRepository.renameDevice(deviceId, newName)
            feedback.value = "Device renamed"
        }
    }

    fun updateEndpoint(ip: String, port: Int?) {
        viewModelScope.launch {
            deviceRepository.updateNetworkEndpoint(deviceId, ip.trim(), port)
            feedback.value = "Network endpoint updated"
        }
    }

    fun autoFindPort(ip: String) {
        val current = uiState.value.device ?: return
        val host = ip.trim().ifBlank { current.ipAddress.orEmpty() }
        if (host.isBlank()) {
            feedback.value = "Enter an IP address first to auto-find its open port."
            return
        }
        viewModelScope.launch {
            feedback.value = "Probing ports on $host..."
            val candidates = PortProber.candidatePortsFor(current.protocol)
            val openPort = PortProber.findFirstOpenPort(host, candidates)
            if (openPort != null) {
                deviceRepository.updateNetworkEndpoint(deviceId, host, openPort)
                feedback.value = "Found open port $openPort on $host and saved."
            } else {
                feedback.value = "No open control ports (${candidates.joinToString()}) responded on $host."
            }
        }
    }

    fun selectIrProfile(profileId: String) {
        val current = uiState.value.device ?: return
        viewModelScope.launch {
            deviceRepository.saveDevice(current.copy(irProfileId = profileId))
            feedback.value = "IR profile updated to $profileId"
        }
    }

    fun testIrSignal() {
        viewModelScope.launch {
            val (freq, pattern) = IrProtocolEncoder.encodeNec(0x00, 0x08)
            val result = irAdapter.testRawPattern(freq, pattern)
            feedback.value = result.toString()
        }
    }

    fun deleteDevice(onDeleted: () -> Unit) {
        viewModelScope.launch {
            deviceRepository.deleteDevice(deviceId)
            onDeleted()
        }
    }
}

data class DiagnosticsUiState(
    val wifiConnected: Boolean = false,
    val irStatus: IrHardwareStatus = IrHardwareStatus.NoBuiltInEmitter,
    val bluetoothSupported: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val logs: List<DeviceConnectionLogEntity> = emptyList()
)

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val deviceRepository: DeviceRepository,
    private val wifiDiscoveryManager: WifiDiscoveryManager,
    private val irHardwareDetector: IrHardwareDetector,
    private val bluetoothDiscoveryManager: BluetoothDiscoveryManager
) : ViewModel() {

    val uiState: StateFlow<DiagnosticsUiState> = deviceRepository.observeRecentLogs(100)
        .combine(MutableStateFlow(Unit)) { logs, _ ->
            DiagnosticsUiState(
                wifiConnected = wifiDiscoveryManager.isWifiConnected(),
                irStatus = irHardwareDetector.getHardwareStatus(),
                bluetoothSupported = bluetoothDiscoveryManager.isBluetoothSupported(),
                bluetoothEnabled = bluetoothDiscoveryManager.isBluetoothEnabled(),
                logs = logs
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DiagnosticsUiState())

    fun clearLogs() {
        viewModelScope.launch { deviceRepository.clearLogs() }
    }
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {
    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { preferencesRepository.setThemePreference(theme) }
    }

    fun setHaptics(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setHapticFeedbackEnabled(enabled) }
    }

    fun setCloudBackup(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setCloudBackupEnabled(enabled) }
    }
}
