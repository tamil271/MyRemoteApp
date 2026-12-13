package com.universalremote.core.command

import com.universalremote.core.database.DeviceRepository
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
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandRouterTest {

    private val deviceRepository: DeviceRepository = mockk(relaxed = true)

    private val sampleDevice = Device(
        id = "dev-1",
        name = "Living Room TV",
        manufacturer = "Samsung",
        model = "Tizen",
        category = DeviceCategory.SMART_TV,
        connectionMethod = ConnectionMethod.WIFI,
        protocol = ProtocolType.SAMSUNG_WS,
        ipAddress = "192.168.1.50"
    )

    @Test
    fun `dispatches supported command to matching adapter and updates usage`() = runTest {
        val adapter = object : CommunicationAdapter {
            override val supportedProtocols = setOf(ProtocolType.SAMSUNG_WS)
            override val connectionMethod = ConnectionMethod.WIFI
            override suspend fun connect(device: Device) = ConnectionStatus.CONNECTED
            override suspend fun disconnect(device: Device) = Unit
            override suspend fun startPairing(device: Device) = PairingState.NotRequired
            override suspend fun submitPairingPin(device: Device, pin: String) = PairingState.NotRequired
            override suspend fun sendCommand(device: Device, command: RemoteCommand) =
                CommandResult.Success("OK")
            override fun supportedCommandsFor(protocol: ProtocolType) = setOf(RemoteCommandType.POWER)
        }

        val router = CommandRouter(setOf(adapter), deviceRepository)
        val result = router.dispatch(sampleDevice, RemoteCommand(RemoteCommandType.POWER))

        assertTrue(result is CommandResult.Success)
        coVerify { deviceRepository.markDeviceUsed("dev-1") }
        coVerify { deviceRepository.updateConnectionStatus("dev-1", ConnectionStatus.CONNECTED) }
    }

    @Test
    fun `returns UnsupportedCommand when command not in adapter supported set`() = runTest {
        val adapter = object : CommunicationAdapter {
            override val supportedProtocols = setOf(ProtocolType.SAMSUNG_WS)
            override val connectionMethod = ConnectionMethod.WIFI
            override suspend fun connect(device: Device) = ConnectionStatus.CONNECTED
            override suspend fun disconnect(device: Device) = Unit
            override suspend fun startPairing(device: Device) = PairingState.NotRequired
            override suspend fun submitPairingPin(device: Device, pin: String) = PairingState.NotRequired
            override suspend fun sendCommand(device: Device, command: RemoteCommand) =
                CommandResult.Success("OK")
            override fun supportedCommandsFor(protocol: ProtocolType) = setOf(RemoteCommandType.POWER)
        }

        val router = CommandRouter(setOf(adapter), deviceRepository)
        val result = router.dispatch(sampleDevice, RemoteCommand(RemoteCommandType.TEXT_INPUT, "hello"))

        assertTrue(result is CommandResult.UnsupportedCommand)
    }

    @Test
    fun `returns Timeout when adapter exceeds timeout`() = runTest {
        val slowAdapter = object : CommunicationAdapter {
            override val supportedProtocols = setOf(ProtocolType.SAMSUNG_WS)
            override val connectionMethod = ConnectionMethod.WIFI
            override suspend fun connect(device: Device) = ConnectionStatus.CONNECTED
            override suspend fun disconnect(device: Device) = Unit
            override suspend fun startPairing(device: Device) = PairingState.NotRequired
            override suspend fun submitPairingPin(device: Device, pin: String) = PairingState.NotRequired
            override suspend fun sendCommand(device: Device, command: RemoteCommand): CommandResult {
                delay(500)
                return CommandResult.Success("Too late")
            }
            override fun supportedCommandsFor(protocol: ProtocolType) = setOf(RemoteCommandType.POWER)
        }

        val router = CommandRouter(setOf(slowAdapter), deviceRepository)
        val result = router.dispatch(sampleDevice, RemoteCommand(RemoteCommandType.POWER), timeoutMs = 50)

        assertTrue(result is CommandResult.Timeout)
        coVerify { deviceRepository.updateConnectionStatus("dev-1", ConnectionStatus.ERROR) }
    }
}
