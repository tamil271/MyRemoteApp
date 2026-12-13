package com.universalremote.core.protocol.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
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

    @SuppressLint("MissingPermission")
    override suspend fun connect(device: Device): ConnectionStatus {
        if (!discoveryManager.hasConnectPermission()) return ConnectionStatus.ERROR
        val adapter = bluetoothAdapter ?: return ConnectionStatus.UNSUPPORTED
        if (!adapter.isEnabled) return ConnectionStatus.DISCONNECTED

        val address = device.bluetoothAddress ?: return ConnectionStatus.ERROR
        val remote = runCatching { adapter.getRemoteDevice(address) }.getOrNull()
            ?: return ConnectionStatus.ERROR

        if (remote.bondState != android.bluetooth.BluetoothDevice.BOND_BONDED) {
            return ConnectionStatus.PAIRING_REQUIRED
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && hidDeviceProxy == null) {
            val deferred = CompletableDeferred<Boolean>()
            adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
                    hidDeviceProxy = proxy as? BluetoothHidDevice
                    deferred.complete(hidDeviceProxy != null)
                }

                override fun onServiceDisconnected(profile: Int) {
                    hidDeviceProxy = null
                }
            }, BluetoothProfile.HID_DEVICE)
            withTimeoutOrNull(2500L) { deferred.await() }
        }

        return ConnectionStatus.CONNECTED
    }

    override suspend fun disconnect(device: Device) {
        val adapter = bluetoothAdapter ?: return
        hidDeviceProxy?.let { proxy ->
            runCatching { adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy) }
        }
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

        return if (remote.bondState == android.bluetooth.BluetoothDevice.BOND_BONDED) {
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

        if (remote.bondState != android.bluetooth.BluetoothDevice.BOND_BONDED) {
            return CommandResult.PairingRequired("Pair ${device.name} in Bluetooth settings first.")
        }

        val hidUsage = mapHidConsumerUsage(command.type)
            ?: return CommandResult.UnsupportedCommand(command.type, device.protocol)

        val proxy = hidDeviceProxy
            ?: return CommandResult.Failure(
                reason = "Bluetooth HID Device profile is not registered with ${device.name}. Ensure the target accepts Bluetooth HID input.",
                errorCode = "BT_HID_NOT_ACTIVE"
            )

        val report = byteArrayOf((hidUsage and 0xFF).toByte(), ((hidUsage shr 8) and 0xFF).toByte())
        val sent = runCatching {
            proxy.sendReport(remote, 1, report)
        }.getOrDefault(false)

        return if (sent) {
            // Release key
            runCatching { proxy.sendReport(remote, 1, byteArrayOf(0, 0)) }
            CommandResult.Success("Sent Bluetooth HID report")
        } else {
            CommandResult.Failure("Bluetooth HID report rejected or device not connected as HID host.")
        }
    }

    override fun supportedCommandsFor(protocol: ProtocolType): Set<RemoteCommandType> = setOf(
        RemoteCommandType.POWER,
        RemoteCommandType.UP, RemoteCommandType.DOWN, RemoteCommandType.LEFT, RemoteCommandType.RIGHT,
        RemoteCommandType.OK, RemoteCommandType.BACK, RemoteCommandType.HOME, RemoteCommandType.MENU,
        RemoteCommandType.VOLUME_UP, RemoteCommandType.VOLUME_DOWN, RemoteCommandType.MUTE,
        RemoteCommandType.PLAY, RemoteCommandType.PAUSE, RemoteCommandType.STOP,
        RemoteCommandType.REWIND, RemoteCommandType.FAST_FORWARD
    )

    private fun mapHidConsumerUsage(type: RemoteCommandType): Int? = when (type) {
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
}
