package com.universalremote.app.ui.remote

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.universalremote.core.command.CommandRouter
import com.universalremote.core.command.DeviceCapabilities
import com.universalremote.core.command.DeviceCapabilityRegistry
import com.universalremote.core.database.DeviceRepository
import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.Device
import com.universalremote.core.model.RemoteCommand
import com.universalremote.core.model.RemoteCommandType
import com.universalremote.core.security.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RemoteUiState(
    val device: Device? = null,
    val allDevices: List<Device> = emptyList(),
    val statusBanner: String? = null,
    val isError: Boolean = false,
    val isConnecting: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val showNumberPad: Boolean = false,
    val showKeyboardSheet: Boolean = false,
    val capabilities: DeviceCapabilities? = null
)

@HiltViewModel
class RemoteViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val deviceRepository: DeviceRepository,
    private val commandRouter: CommandRouter,
    private val capabilityRegistry: DeviceCapabilityRegistry,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val initialDeviceId: String = savedStateHandle["deviceId"] ?: ""
    private val activeDeviceId = MutableStateFlow(initialDeviceId)
    private val statusBanner = MutableStateFlow<String?>(null)
    private val isError = MutableStateFlow(false)
    private val isConnecting = MutableStateFlow(false)
    private val showNumberPad = MutableStateFlow(false)
    private val showKeyboardSheet = MutableStateFlow(false)
    private var lastCommandType: RemoteCommandType? = null
    private var lastCommandAtMs: Long = 0L

    @OptIn(ExperimentalCoroutinesApi::class)
    private val capabilitiesFlow = combine(
        activeDeviceId,
        deviceRepository.observeAllDevices()
    ) { devId, all ->
        all.firstOrNull { it.id == devId } ?: all.firstOrNull()
    }.distinctUntilChanged().mapLatest { dev ->
        dev?.let { capabilityRegistry.resolveCapabilities(it) }
    }

    val uiState: StateFlow<RemoteUiState> = combine(
        activeDeviceId,
        deviceRepository.observeAllDevices(),
        statusBanner,
        isError,
        isConnecting,
        preferencesRepository.preferences,
        showNumberPad,
        showKeyboardSheet,
        capabilitiesFlow
    ) { values ->
        val devId = values[0] as String
        @Suppress("UNCHECKED_CAST")
        val all = values[1] as List<Device>
        val banner = values[2] as String?
        val err = values[3] as Boolean
        val connecting = values[4] as Boolean
        val prefs = values[5] as com.universalremote.core.security.UserPreferences
        val numPad = values[6] as Boolean
        val keyboard = values[7] as Boolean
        val caps = values[8] as DeviceCapabilities?

        val selected = all.firstOrNull { it.id == devId } ?: all.firstOrNull()
        RemoteUiState(
            device = selected,
            allDevices = all,
            statusBanner = banner,
            isError = err,
            isConnecting = connecting,
            hapticsEnabled = prefs.hapticFeedbackEnabled,
            showNumberPad = numPad,
            showKeyboardSheet = keyboard,
            capabilities = caps
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), RemoteUiState())

    fun selectDevice(deviceId: String) {
        activeDeviceId.value = deviceId
        statusBanner.value = null
        isError.value = false
        viewModelScope.launch {
            preferencesRepository.setLastSelectedDeviceId(deviceId)
        }
    }

    fun connectDevice() {
        val device = uiState.value.device ?: return
        viewModelScope.launch {
            isConnecting.value = true
            statusBanner.value = "Connecting to ${device.name}..."
            isError.value = false
            val status = commandRouter.connect(device)
            isConnecting.value = false
            statusBanner.value = "Status: ${status.name}"
            isError.value = status.name == "ERROR" || status.name == "UNSUPPORTED"
        }
    }

    fun sendCommand(type: RemoteCommandType, payload: String? = null) {
        val device = uiState.value.device ?: return
        val now = System.currentTimeMillis()
        val debounceMs = if (type == RemoteCommandType.VOLUME_UP || type == RemoteCommandType.VOLUME_DOWN) 80L else 220L
        if (payload == null && type == lastCommandType && (now - lastCommandAtMs) < debounceMs) {
            return
        }
        lastCommandType = type
        lastCommandAtMs = now
        viewModelScope.launch {
            val result = commandRouter.dispatch(device, RemoteCommand(type = type, payload = payload))
            when (result) {
                is CommandResult.Success -> {
                    statusBanner.value = result.message ?: "${type.name} sent"
                    isError.value = false
                }
                is CommandResult.Failure -> {
                    statusBanner.value = result.reason
                    isError.value = true
                }
                is CommandResult.Timeout -> {
                    statusBanner.value = "Command timed out (${result.timeoutMs}ms)"
                    isError.value = true
                }
                is CommandResult.UnsupportedCommand -> {
                    statusBanner.value = "${type.name} is not supported by ${device.protocol.name}"
                    isError.value = true
                }
                is CommandResult.PairingRequired -> {
                    statusBanner.value = result.reason
                    isError.value = true
                }
                is CommandResult.PermissionDenied -> {
                    statusBanner.value = "Permission required: ${result.permission}"
                    isError.value = true
                }
            }
        }
    }

    fun toggleNumberPad() {
        showNumberPad.value = !showNumberPad.value
    }

    fun setKeyboardSheetVisible(visible: Boolean) {
        showKeyboardSheet.value = visible
    }

    fun sendText(text: String) {
        if (text.isNotBlank()) {
            sendCommand(RemoteCommandType.TEXT_INPUT, payload = text)
        }
    }

    fun showVoiceError(message: String) {
        statusBanner.value = message
        isError.value = true
    }

    fun handleVoiceTranscript(transcript: String) {
        val lower = transcript.lowercase().trim()
        when {
            lower.contains("volume up") || lower.contains("louder") -> sendCommand(RemoteCommandType.VOLUME_UP)
            lower.contains("volume down") || lower.contains("quieter") -> sendCommand(RemoteCommandType.VOLUME_DOWN)
            lower.contains("mute") -> sendCommand(RemoteCommandType.MUTE)
            lower.contains("power") || lower.contains("turn off") || lower.contains("sleep") -> sendCommand(RemoteCommandType.POWER)
            lower.contains("home") -> sendCommand(RemoteCommandType.HOME)
            lower.contains("back") -> sendCommand(RemoteCommandType.BACK)
            lower.contains("menu") -> sendCommand(RemoteCommandType.MENU)
            lower.contains("ok") || lower.contains("select") || lower.contains("enter") -> sendCommand(RemoteCommandType.OK)
            lower.contains("up") -> sendCommand(RemoteCommandType.UP)
            lower.contains("down") -> sendCommand(RemoteCommandType.DOWN)
            lower.contains("left") -> sendCommand(RemoteCommandType.LEFT)
            lower.contains("right") -> sendCommand(RemoteCommandType.RIGHT)
            lower.contains("pause") -> sendCommand(RemoteCommandType.PAUSE)
            lower.contains("play") -> sendCommand(RemoteCommandType.PLAY)
            lower.contains("stop") -> sendCommand(RemoteCommandType.STOP)
            lower.contains("rewind") -> sendCommand(RemoteCommandType.REWIND)
            lower.contains("fast forward") || lower.contains("forward") -> sendCommand(RemoteCommandType.FAST_FORWARD)
            lower.contains("channel up") -> sendCommand(RemoteCommandType.CHANNEL_UP)
            lower.contains("channel down") -> sendCommand(RemoteCommandType.CHANNEL_DOWN)
            else -> {
                val cleaned = transcript.trim()
                    .replace(Regex("^(alexa|hey google|ok google)\\s+", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("^(search for|search|find|open|play)\\s+", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { transcript.trim() }
                sendCommand(RemoteCommandType.VOICE_SEARCH, payload = cleaned)
            }
        }
    }
}
