package com.universalremote.app.ui.discovery

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.universalremote.core.command.CommandRouter
import com.universalremote.core.database.DeviceRepository
import com.universalremote.core.database.dao.IrProfileDao
import com.universalremote.core.database.entity.DeviceBrandEntity
import com.universalremote.core.database.entity.DeviceModelEntity
import com.universalremote.core.database.entity.RemoteProfileEntity
import com.universalremote.core.database.entity.RoomEntity
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.DiscoveryResult
import com.universalremote.core.model.IrHardwareStatus
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommandType
import com.universalremote.core.protocol.bluetooth.BluetoothDiscoveryManager
import com.universalremote.core.protocol.ir.IrHardwareDetector
import com.universalremote.core.protocol.ir.UniversalIrImporter
import com.universalremote.core.protocol.wifi.WifiDiscoveryManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class DiscoveryUiState(
    val isScanningWifi: Boolean = false,
    val wifiConnected: Boolean = false,
    val wifiResults: List<DiscoveryResult> = emptyList(),
    val bluetoothResults: List<DiscoveryResult> = emptyList(),
    val brands: List<DeviceBrandEntity> = emptyList(),
    val selectedBrandId: String? = null,
    val modelsForBrand: List<DeviceModelEntity> = emptyList(),
    val irProfilesForBrand: List<RemoteProfileEntity> = emptyList(),
    val profileSearchQuery: String = "",
    val searchedProfiles: List<RemoteProfileEntity> = emptyList(),
    val rooms: List<RoomEntity> = emptyList(),
    val irHardwareStatus: IrHardwareStatus = IrHardwareStatus.NoBuiltInEmitter,
    val statusMessage: String? = null
)

@HiltViewModel
class DiscoveryViewModel @Inject constructor(
    private val wifiDiscoveryManager: WifiDiscoveryManager,
    private val bluetoothDiscoveryManager: BluetoothDiscoveryManager,
    private val irHardwareDetector: IrHardwareDetector,
    private val deviceRepository: DeviceRepository,
    private val irProfileDao: IrProfileDao,
    private val irImporter: UniversalIrImporter,
    private val commandRouter: CommandRouter
) : ViewModel() {

    private val isScanningWifi = MutableStateFlow(false)
    private val wifiResults = MutableStateFlow<List<DiscoveryResult>>(emptyList())
    private val bluetoothResults = MutableStateFlow<List<DiscoveryResult>>(emptyList())
    private val selectedBrandId = MutableStateFlow<String?>(null)
    private val profileSearchQuery = MutableStateFlow("")
    private val statusMessage = MutableStateFlow<String?>(null)
    private var wifiScanJob: Job? = null

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val searchedProfilesFlow = profileSearchQuery.flatMapLatest { q ->
        irProfileDao.searchProfiles(q.trim())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val modelsFlow = selectedBrandId.flatMapLatest { brandId ->
        if (brandId == null) flowOf(emptyList()) else deviceRepository.observeModelsForBrand(brandId)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val irProfilesFlow = selectedBrandId.flatMapLatest { brandId ->
        if (brandId == null) flowOf(emptyList()) else deviceRepository.observeIrProfilesForBrand(brandId)
    }

    val uiState: StateFlow<DiscoveryUiState> = combine(
        isScanningWifi,
        wifiResults,
        bluetoothResults,
        deviceRepository.observeBrands(),
        selectedBrandId,
        modelsFlow,
        irProfilesFlow,
        profileSearchQuery,
        searchedProfilesFlow,
        deviceRepository.observeRooms(),
        statusMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        DiscoveryUiState(
            isScanningWifi = values[0] as Boolean,
            wifiConnected = wifiDiscoveryManager.isWifiConnected(),
            wifiResults = values[1] as List<DiscoveryResult>,
            bluetoothResults = values[2] as List<DiscoveryResult>,
            brands = values[3] as List<DeviceBrandEntity>,
            selectedBrandId = values[4] as String?,
            modelsForBrand = values[5] as List<DeviceModelEntity>,
            irProfilesForBrand = values[6] as List<RemoteProfileEntity>,
            profileSearchQuery = values[7] as String,
            searchedProfiles = values[8] as List<RemoteProfileEntity>,
            rooms = values[9] as List<RoomEntity>,
            irHardwareStatus = irHardwareDetector.getHardwareStatus(),
            statusMessage = values[10] as String?
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DiscoveryUiState())

    fun startWifiScan() {
        if (!wifiDiscoveryManager.isWifiConnected()) {
            statusMessage.value = "Not connected to Wi-Fi. Connect to your home network to scan for Smart TVs."
            return
        }
        wifiScanJob?.cancel()
        isScanningWifi.value = true
        statusMessage.value = "Scanning local network via mDNS & SSDP..."
        wifiScanJob = viewModelScope.launch {
            wifiDiscoveryManager.discoverDevices().collect { list ->
                wifiResults.value = list
                if (list.isEmpty()) {
                    statusMessage.value = "Scanning... No compatible Wi-Fi TVs detected yet. You can also add by IP manually."
                } else {
                    statusMessage.value = "Found ${list.size} local network device(s)."
                }
            }
        }
    }

    fun stopWifiScan() {
        wifiScanJob?.cancel()
        isScanningWifi.value = false
    }

    fun scanBluetoothDevices() {
        if (!bluetoothDiscoveryManager.isBluetoothSupported()) {
            statusMessage.value = "Bluetooth is not supported on this phone."
            return
        }
        if (!bluetoothDiscoveryManager.isBluetoothEnabled()) {
            statusMessage.value = "Turn on Bluetooth to check paired devices."
            return
        }
        if (!bluetoothDiscoveryManager.hasConnectPermission()) {
            statusMessage.value = "Bluetooth Connect permission is required."
            return
        }
        val list = bluetoothDiscoveryManager.getBondedDevicesWithCompatibility()
        bluetoothResults.value = list
        statusMessage.value = if (list.isEmpty()) {
            "No bonded Bluetooth devices found. Pair your TV/media box in Android Bluetooth settings first."
        } else {
            "Evaluated ${list.size} bonded Bluetooth device(s) for remote-control compatibility."
        }
    }

    fun selectBrand(brandId: String) {
        selectedBrandId.value = brandId
    }

    fun updateProfileSearchQuery(query: String) {
        profileSearchQuery.value = query
    }

    fun testIrProfilePower(profileId: String) {
        viewModelScope.launch {
            val code = irProfileDao.getCode(profileId, RemoteCommandType.POWER)
            if (code == null) {
                statusMessage.value = "No POWER IR code stored for profile $profileId."
                return@launch
            }
            val result = irHardwareDetector.transmitBuiltIn(code.frequencyHz, code.patternMicros.toIntArray())
            statusMessage.value = result.fold(
                onSuccess = { "Sent test POWER pulse (${code.frequencyHz} Hz). If TV responded, tap 'Mark Working'." },
                onFailure = { err -> "IR test failed: ${err.message}" }
            )
        }
    }

    fun recordProfileVerification(profileId: String, deviceModel: String, remoteNumber: String, responded: Boolean) {
        viewModelScope.launch {
            irImporter.recordHardwareVerification(
                profileId = profileId,
                deviceModel = deviceModel.ifBlank { "Unknown" },
                remoteModelNumber = remoteNumber,
                commandType = RemoteCommandType.POWER,
                deviceResponded = responded
            )
            statusMessage.value = if (responded) {
                "Marked profile $profileId as HARDWARE_VERIFIED."
            } else {
                "Recorded test failure for profile $profileId."
            }
        }
    }

    suspend fun saveDiscoveredDevice(result: DiscoveryResult, roomId: String?): Device? {
        val protocol = result.detectedProtocol ?: return null
        val device = Device(
            id = UUID.randomUUID().toString(),
            name = result.displayName,
            manufacturer = result.manufacturer,
            model = result.model,
            category = result.category,
            connectionMethod = result.connectionMethod,
            protocol = protocol,
            ipAddress = result.ipAddress,
            port = result.port,
            bluetoothAddress = result.bluetoothAddress,
            roomId = roomId,
            connectionStatus = ConnectionStatus.DISCONNECTED
        )
        deviceRepository.saveDevice(device)
        return device
    }

    suspend fun addManualDevice(
        name: String,
        manufacturer: String,
        model: String,
        category: DeviceCategory,
        protocol: ProtocolType,
        ipAddress: String?,
        port: Int?,
        irProfileId: String?,
        roomId: String?
    ): Device {
        val connectionMethod = when {
            protocol.name.startsWith("IR_") -> ConnectionMethod.IR_BUILTIN
            protocol.name.startsWith("BT_") -> ConnectionMethod.BLUETOOTH
            else -> ConnectionMethod.WIFI
        }
        val device = Device(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "$manufacturer $model" },
            manufacturer = manufacturer,
            model = model,
            category = category,
            connectionMethod = connectionMethod,
            protocol = protocol,
            ipAddress = ipAddress?.takeIf { it.isNotBlank() },
            port = port,
            irProfileId = irProfileId,
            roomId = roomId,
            connectionStatus = ConnectionStatus.DISCONNECTED
        )
        deviceRepository.saveDevice(device)
        if (connectionMethod == ConnectionMethod.WIFI && device.ipAddress != null) {
            commandRouter.connect(device)
        }
        return device
    }
}
