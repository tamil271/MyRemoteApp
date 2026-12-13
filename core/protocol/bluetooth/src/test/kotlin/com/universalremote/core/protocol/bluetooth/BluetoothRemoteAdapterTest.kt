package com.universalremote.core.protocol.bluetooth

import android.content.Context
import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.Device
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommand
import com.universalremote.core.model.RemoteCommandType
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothRemoteAdapterTest {

    private val context: Context = mockk(relaxed = true)
    private val discoveryManager: BluetoothDiscoveryManager = mockk(relaxed = true)
    private val adapter = BluetoothRemoteAdapter(context, discoveryManager)

    private val btDevice = Device(
        id = "bt-1",
        name = "Living Room BT TV",
        manufacturer = "Bluetooth",
        model = "AA:BB:CC:DD:EE:FF",
        category = DeviceCategory.BLUETOOTH_DEVICE,
        connectionMethod = ConnectionMethod.BLUETOOTH,
        protocol = ProtocolType.BT_HID_DEVICE,
        bluetoothAddress = "AA:BB:CC:DD:EE:FF"
    )

    @Test
    fun `maps and encodes Consumer Control HID reports for Volume Up, Volume Down, and Mute`() {
        assertEquals(0x00E9, adapter.mapHidConsumerUsage(RemoteCommandType.VOLUME_UP))
        assertEquals(0x00EA, adapter.mapHidConsumerUsage(RemoteCommandType.VOLUME_DOWN))
        assertEquals(0x00E2, adapter.mapHidConsumerUsage(RemoteCommandType.MUTE))

        assertArrayEquals(byteArrayOf(0xE9.toByte(), 0x00), adapter.encodeConsumerReport(0x00E9))
        assertArrayEquals(byteArrayOf(0xEA.toByte(), 0x00), adapter.encodeConsumerReport(0x00EA))
        assertArrayEquals(byteArrayOf(0xE2.toByte(), 0x00), adapter.encodeConsumerReport(0x00E2))
    }

    @Test
    fun `HID descriptor declares Consumer Control page 0x0C and Report ID 1`() {
        val desc = BluetoothRemoteAdapter.CONSUMER_CONTROL_DESCRIPTOR
        assertEquals(0x05.toByte(), desc[0])
        assertEquals(0x0C.toByte(), desc[1])
        assertEquals(0x85.toByte(), desc[6])
        assertEquals(BluetoothRemoteAdapter.REPORT_ID_CONSUMER.toByte(), desc[7])
        assertEquals(0xC0.toByte(), desc.last())
    }

    @Test
    fun `supportedCommandsFor includes Volume Up, Volume Down, and Mute`() {
        val supported = adapter.supportedCommandsFor(ProtocolType.BT_HID_DEVICE)
        assertTrue(RemoteCommandType.VOLUME_UP in supported)
        assertTrue(RemoteCommandType.VOLUME_DOWN in supported)
        assertTrue(RemoteCommandType.MUTE in supported)
    }

    @Test
    fun `sendCommand returns PermissionDenied when Bluetooth Connect permission is missing`() = runTest {
        every { discoveryManager.hasConnectPermission() } returns false
        val res = adapter.sendCommand(btDevice, RemoteCommand(RemoteCommandType.VOLUME_UP))
        assertTrue(res is CommandResult.PermissionDenied)
    }
}
