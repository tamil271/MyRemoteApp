package com.universalremote.core.command

import com.universalremote.core.database.dao.IrProfileDao
import com.universalremote.core.database.entity.IRCodeEntity
import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.PairingState
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommand
import com.universalremote.core.model.RemoteCommandType
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCapabilityRegistryTest {

    private val irProfileDao: IrProfileDao = mockk()

    @Test
    fun `resolves Fire TV capabilities without unsupported channel buttons`() = runTest {
        val fireAdapter = object : CommunicationAdapter {
            override val supportedProtocols = setOf(ProtocolType.FIRE_TV_REMOTE)
            override val connectionMethod = ConnectionMethod.WIFI
            override suspend fun connect(device: Device) = ConnectionStatus.CONNECTED
            override suspend fun disconnect(device: Device) = Unit
            override suspend fun startPairing(device: Device) = PairingState.NotRequired
            override suspend fun submitPairingPin(device: Device, pin: String) = PairingState.NotRequired
            override suspend fun sendCommand(device: Device, command: RemoteCommand) = CommandResult.Success()
            override fun supportedCommandsFor(protocol: ProtocolType) = setOf(
                RemoteCommandType.POWER, RemoteCommandType.HOME, RemoteCommandType.BACK,
                RemoteCommandType.OK, RemoteCommandType.PLAY, RemoteCommandType.TEXT_INPUT
            )
        }
        val registry = DeviceCapabilityRegistry(setOf(fireAdapter), irProfileDao)
        val fireDevice = Device(
            id = "f1", name = "Fire TV", manufacturer = "Amazon", model = "4K",
            category = DeviceCategory.FIRE_TV, connectionMethod = ConnectionMethod.WIFI,
            protocol = ProtocolType.FIRE_TV_REMOTE, ipAddress = "192.168.1.2"
        )

        val caps = registry.resolveCapabilities(fireDevice)
        assertTrue(caps.supportsTextInput)
        assertTrue(caps.supportsMediaControls)
        assertFalse(caps.supportsChannelControls)
        assertTrue(caps.requiresPairing)
    }

    @Test
    fun `intersects Traditional IR TV capabilities with stored IR profile codes`() = runTest {
        val irAdapter = object : CommunicationAdapter {
            override val supportedProtocols = setOf(ProtocolType.IR_NEC)
            override val connectionMethod = ConnectionMethod.IR_BUILTIN
            override suspend fun connect(device: Device) = ConnectionStatus.CONNECTED
            override suspend fun disconnect(device: Device) = Unit
            override suspend fun startPairing(device: Device) = PairingState.NotRequired
            override suspend fun submitPairingPin(device: Device, pin: String) = PairingState.NotRequired
            override suspend fun sendCommand(device: Device, command: RemoteCommand) = CommandResult.Success()
            override fun supportedCommandsFor(protocol: ProtocolType) = setOf(
                RemoteCommandType.POWER, RemoteCommandType.VOLUME_UP, RemoteCommandType.VOLUME_DOWN,
                RemoteCommandType.CHANNEL_UP, RemoteCommandType.HOME, RemoteCommandType.PLAY
            )
        }
        coEvery { irProfileDao.getCodesForProfile("p-ir") } returns listOf(
            IRCodeEntity("c1", "p-ir", RemoteCommandType.POWER, "NEC", 38_000, listOf(9000, 4500), false),
            IRCodeEntity("c2", "p-ir", RemoteCommandType.VOLUME_UP, "NEC", 38_000, listOf(9000, 4500), false)
        )
        val registry = DeviceCapabilityRegistry(setOf(irAdapter), irProfileDao)
        val irDevice = Device(
            id = "ir1", name = "Haier", manufacturer = "Haier", model = "TV",
            category = DeviceCategory.TRADITIONAL_TV, connectionMethod = ConnectionMethod.IR_BUILTIN,
            protocol = ProtocolType.IR_NEC, irProfileId = "p-ir"
        )

        val caps = registry.resolveCapabilities(irDevice)
        assertEquals(setOf(RemoteCommandType.POWER, RemoteCommandType.VOLUME_UP), caps.supportedCommands)
        assertFalse(caps.supportsMediaControls)
        assertFalse(caps.supportsChannelControls)
        assertTrue(caps.supportsVolumeControls)
    }
}
