package com.universalremote.core.protocol.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.universalremote.core.command.CommunicationAdapter
import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.model.PairingState
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommand
import com.universalremote.core.model.RemoteCommandType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BluetoothRemoteAdapter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val discoveryManager: BluetoothDiscoveryManager
) : CommunicationAdapter {

    override val supportedProtocols: Set<ProtocolType> = setOf(
        ProtocolType.BT_HID_DEVICE,
        ProtocolType.BT_BLE_GATT_REMOTE,
        ProtocolType.BT_CLASSIC_SPP
    )

    override val connectionMethod: ConnectionMethod = ConnectionMethod.BLUETOOTH

    private val bluetoothAdapter: BluetoothAdapter? by lazy {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    }

    @Volatile
    private var hidDeviceProxy: BluetoothHidDevice? = null

    @Volatile
    private var isHidAppRegistered: Boolean = false

    @Volatile
    private var connectedHostAddress: String? = null

    @Volatile
    private var registerWaiter: CompletableDeferred<Boolean>? = null

    @Volatile
    private var hostConnectWaiter: CompletableDeferred<Boolean>? = null

    @SuppressLint("MissingPermission")
    override suspend fun connect(device: Device): ConnectionStatus {
        if (!discoveryManager.hasConnectPermission()) return ConnectionStatus.ERROR
        val adapter = bluetoothAdapter ?: return ConnectionStatus.UNSUPPORTED
        if (!adapter.isEnabled) return ConnectionStatus.DISCONNECTED
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return ConnectionStatus.UNSUPPORTED

        val address = device.bluetoothAddress ?: return ConnectionStatus.ERROR
        val remote = runCatching { adapter.getRemoteDevice(address) }.getOrNull()
            ?: return ConnectionStatus.ERROR

        if (remote.bondState != BluetoothDevice.BOND_BONDED) {
            return ConnectionStatus.PAIRING_REQUIRED
        }

        val proxy = obtainHidProxy(adapter) ?: return ConnectionStatus.ERROR
        if (!ensureHidAppRegistered(proxy)) {
            return ConnectionStatus.ERROR
        }

        if (connectedHostAddress == remote.address &&
            proxy.getConnectionState(remote) == BluetoothProfile.STATE_CONNECTED
        ) {
            return ConnectionStatus.CONNECTED
        }

        val waiter = CompletableDeferred<Boolean>()
        hostConnectWaiter = waiter
        val initiated = runCatching { proxy.connect(remote) }.getOrDefault(false)
        if (!initiated) {
            hostConnectWaiter = null
            return ConnectionStatus.ERROR
        }

        val connected = withTimeoutOrNull(3500L) { waiter.await() } ?: false
        hostConnectWaiter = null
        return if (connected) ConnectionStatus.CONNECTED else ConnectionStatus.DISCONNECTED
    }

    @SuppressLint("MissingPermission")
    override suspend fun disconnect(device: Device) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val adapter = bluetoothAdapter ?: return
        val proxy = hidDeviceProxy ?: return
        device.bluetoothAddress?.let { addr ->
            runCatching { adapter.getRemoteDevice(addr) }.getOrNull()?.let { remote ->
                runCatching { proxy.disconnect(remote) }
            }
        }
        if (isHidAppRegistered) {
            runCatching { proxy.unregisterApp() }
            isHidAppRegistered = false
        }
        connectedHostAddress = null
        runCatching { adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy) }
        hidDeviceProxy = null
    }

    @SuppressLint("MissingPermission")
    override suspend fun startPairing(device: Device): PairingState {
        if (!discoveryManager.hasConnectPermission()) {
            return PairingState.Failed("Bluetooth connect permission is required.")
        }
        val address = device.bluetoothAddress
            ?: return PairingState.Failed("Missing Bluetooth MAC address.")
        val remote = runCatching { bluetoothAdapter?.getRemoteDevice(address) }.getOrNull()
            ?: return PairingState.Failed("Invalid Bluetooth address.")

        return if (remote.bondState == BluetoothDevice.BOND_BONDED) {
            PairingState.Paired(address)
        } else {
            val initiated = remote.createBond()
            if (initiated) {
                PairingState.AwaitingDeviceConfirmation("Confirm Bluetooth pairing on your phone and target device.")
            } else {
                PairingState.Failed("Android could not initiate Bluetooth bonding.")
            }
        }
    }

    override suspend fun submitPairingPin(device: Device, pin: String): PairingState =
        PairingState.NotRequired

    @SuppressLint("MissingPermission")
    override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult {
        if (!discoveryManager.hasConnectPermission()) {
            return CommandResult.PermissionDenied(
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    android.Manifest.permission.BLUETOOTH_CONNECT
                } else {
                    android.Manifest.permission.BLUETOOTH
                }
            )
        }

        val adapter = bluetoothAdapter
            ?: return CommandResult.Failure("Bluetooth hardware unavailable", recoverable = false)
        if (!adapter.isEnabled) {
            return CommandResult.Failure("Bluetooth is turned off.")
        }

        val address = device.bluetoothAddress
            ?: return CommandResult.Failure("No Bluetooth address configured for ${device.name}.")
        val remote = runCatching { adapter.getRemoteDevice(address) }.getOrNull()
            ?: return CommandResult.Failure("Invalid Bluetooth device address: $address")

        if (remote.bondState != BluetoothDevice.BOND_BONDED) {
            return CommandResult.PairingRequired("Pair ${device.name} in Bluetooth settings first.")
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return CommandResult.Failure(
                reason = "Bluetooth HID Device remote control requires Android 9 (API 28) or higher.",
                errorCode = "BT_HID_UNSUPPORTED_API",
                recoverable = false
            )
        }

        val hidUsage = mapHidConsumerUsage(command.type)
            ?: return CommandResult.UnsupportedCommand(command.type, device.protocol)

        var proxy = hidDeviceProxy
        if (proxy == null || !isHidAppRegistered ||
            proxy.getConnectionState(remote) != BluetoothProfile.STATE_CONNECTED
        ) {
            val status = connect(device)
            if (status != ConnectionStatus.CONNECTED) {
                return CommandResult.Failure(
                    reason = "${device.name} is not connected as a Bluetooth HID host ($status). Ensure the TV/device is awake and accepts Bluetooth HID remotes.",
                    errorCode = "BT_HID_NOT_CONNECTED"
                )
            }
            proxy = hidDeviceProxy
        }

        if (proxy == null || !isHidAppRegistered) {
            return CommandResult.Failure(
                reason = "Bluetooth HID profile failed to register on this phone.",
                errorCode = "BT_HID_REGISTER_FAILED"
            )
        }

        val report = encodeConsumerReport(hidUsage)
        val sent = runCatching { proxy.sendReport(remote, REPORT_ID_CONSUMER, report) }.getOrDefault(false)
        if (!sent) {
            return CommandResult.Failure(
                reason = "Bluetooth HID report rejected by ${device.name}. Connection may have dropped.",
                errorCode = "BT_HID_SEND_REJECTED"
            )
        }

        // Hold briefly so target HID host registers press before key-up release report
        delay(35)
        runCatching { proxy.sendReport(remote, REPORT_ID_CONSUMER, RELEASE_REPORT) }
        return CommandResult.Success("Bluetooth HID: ${command.type.name}")
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private suspend fun obtainHidProxy(adapter: BluetoothAdapter): BluetoothHidDevice? {
        hidDeviceProxy?.let { return it }
        val deferred = CompletableDeferred<BluetoothHidDevice?>()
        adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                val hid = proxy as? BluetoothHidDevice
                hidDeviceProxy = hid
                deferred.complete(hid)
            }

            override fun onServiceDisconnected(profile: Int) {
                hidDeviceProxy = null
                isHidAppRegistered = false
                connectedHostAddress = null
            }
        }, BluetoothProfile.HID_DEVICE)
        return withTimeoutOrNull(2500L) { deferred.await() }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    @SuppressLint("MissingPermission")
    private suspend fun ensureHidAppRegistered(proxy: BluetoothHidDevice): Boolean {
        if (isHidAppRegistered) return true
        val waiter = CompletableDeferred<Boolean>()
        registerWaiter = waiter
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "My Remote",
            "Universal Consumer Control Remote",
            "My Remote",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            CONSUMER_CONTROL_DESCRIPTOR
        )
        val callback = object : BluetoothHidDevice.Callback() {
            override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                isHidAppRegistered = registered
                registerWaiter?.complete(registered)
            }

            override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
                if (state == BluetoothProfile.STATE_CONNECTED) {
                    connectedHostAddress = device?.address
                    hostConnectWaiter?.complete(true)
                } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                    if (device?.address == connectedHostAddress) {
                        connectedHostAddress = null
                    }
                    hostConnectWaiter?.complete(false)
                }
            }
        }
        val accepted = runCatching {
            proxy.registerApp(sdp, null, null, ContextCompat.getMainExecutor(context), callback)
        }.getOrDefault(false)
        if (!accepted) {
            registerWaiter = null
            return false
        }
        val ok = withTimeoutOrNull(2500L) { waiter.await() } ?: false
        registerWaiter = null
        return ok
    }

    override fun supportedCommandsFor(protocol: ProtocolType): Set<RemoteCommandType> = setOf(
        RemoteCommandType.POWER,
        RemoteCommandType.UP, RemoteCommandType.DOWN, RemoteCommandType.LEFT, RemoteCommandType.RIGHT,
        RemoteCommandType.OK, RemoteCommandType.BACK, RemoteCommandType.HOME, RemoteCommandType.MENU,
        RemoteCommandType.VOLUME_UP, RemoteCommandType.VOLUME_DOWN, RemoteCommandType.MUTE,
        RemoteCommandType.PLAY, RemoteCommandType.PAUSE, RemoteCommandType.STOP,
        RemoteCommandType.REWIND, RemoteCommandType.FAST_FORWARD
    )

    internal fun encodeConsumerReport(usage: Int): ByteArray =
        byteArrayOf((usage and 0xFF).toByte(), ((usage shr 8) and 0xFF).toByte())

    internal fun mapHidConsumerUsage(type: RemoteCommandType): Int? = when (type) {
        RemoteCommandType.POWER -> 0x0030
        RemoteCommandType.MENU -> 0x0040
        RemoteCommandType.OK -> 0x0041
        RemoteCommandType.UP -> 0x0042
        RemoteCommandType.DOWN -> 0x0043
        RemoteCommandType.LEFT -> 0x0044
        RemoteCommandType.RIGHT -> 0x0045
        RemoteCommandType.HOME -> 0x0223
        RemoteCommandType.BACK -> 0x0224
        RemoteCommandType.VOLUME_UP -> 0x00E9
        RemoteCommandType.VOLUME_DOWN -> 0x00EA
        RemoteCommandType.MUTE -> 0x00E2
        RemoteCommandType.PLAY -> 0x00B0
        RemoteCommandType.PAUSE -> 0x00B1
        RemoteCommandType.STOP -> 0x00B7
        RemoteCommandType.FAST_FORWARD -> 0x00B3
        RemoteCommandType.REWIND -> 0x00B4
        else -> null
    }

    companion object {
        const val REPORT_ID_CONSUMER = 1
        private val RELEASE_REPORT = byteArrayOf(0x00, 0x00)

        /**
         * Standard USB HID Consumer Control Descriptor (Report ID 1, 16-bit Usage 0x0000..0x02FF).
         * Supports Volume Increment (0xE9), Volume Decrement (0xEA), Mute (0xE2), Power (0x30),
         * D-Pad, Home (0x223), Back (0x224), and Media Transport keys.
         */
        val CONSUMER_CONTROL_DESCRIPTOR = byteArrayOf(
            0x05, 0x0C,       // Usage Page (Consumer Devices)
            0x09, 0x01,       // Usage (Consumer Control)
            0xA1.toByte(), 0x01, // Collection (Application)
            0x85.toByte(), REPORT_ID_CONSUMER.toByte(), // Report ID (1)
            0x19, 0x00,       // Usage Minimum (0x0000)
            0x2A, 0xFF.toByte(), 0x02, // Usage Maximum (0x02FF)
            0x15, 0x00,       // Logical Minimum (0)
            0x26, 0xFF.toByte(), 0x02, // Logical Maximum (0x02FF)
            0x75, 0x10,       // Report Size (16 bits)
            0x95.toByte(), 0x01, // Report Count (1)
            0x81.toByte(), 0x00, // Input (Data, Array, Absolute)
            0xC0.toByte()     // End Collection
        )
    }
}
