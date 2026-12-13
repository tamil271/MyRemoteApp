package com.universalremote.core.protocol.ir

import com.universalremote.core.database.DeviceRepository
import com.universalremote.core.database.entity.IRCodeEntity
import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.IrHardwareStatus
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommand
import com.universalremote.core.model.RemoteCommandType
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IrCommunicationAdapterTest {

    private val hardwareDetector: IrHardwareDetector = mockk()
    private val externalIrBridge: ExternalIrBridge = mockk()
    private val deviceRepository: DeviceRepository = mockk()
    private val adapter = IrCommunicationAdapter(hardwareDetector, externalIrBridge, deviceRepository)

    private fun irTv(profileId: String? = "samsung-nec") = Device(
        id = "ir-1",
        name = "Bedroom TV",
        manufacturer = "Samsung",
        model = "IR TV",
        category = DeviceCategory.TRADITIONAL_TV,
        connectionMethod = ConnectionMethod.IR_BUILTIN,
        protocol = ProtocolType.IR_NEC,
        irProfileId = profileId
    )

    @Test
    fun `connect returns UNSUPPORTED when no IR emitter exists`() = runTest {
        every { hardwareDetector.getHardwareStatus() } returns IrHardwareStatus.NoBuiltInEmitter
        assertEquals(ConnectionStatus.UNSUPPORTED, adapter.connect(irTv()))
    }

    @Test
    fun `sendCommand fails clearly when no IR hardware or no IR profile`() = runTest {
        every { hardwareDetector.getHardwareStatus() } returns IrHardwareStatus.NoBuiltInEmitter
        val noHw = adapter.sendCommand(irTv(), RemoteCommand(RemoteCommandType.POWER))
        assertTrue(noHw is CommandResult.Failure)
        assertEquals("NO_IR_HARDWARE", (noHw as CommandResult.Failure).errorCode)

        every { hardwareDetector.getHardwareStatus() } returns IrHardwareStatus.Available(listOf(38000 to 38000))
        val noProfile = adapter.sendCommand(irTv(profileId = null), RemoteCommand(RemoteCommandType.POWER))
        assertTrue(noProfile is CommandResult.Failure)
        assertEquals("NO_IR_PROFILE", (noProfile as CommandResult.Failure).errorCode)
    }

    @Test
    fun `sendCommand transmits built-in IR when verified code exists`() = runTest {
        every { hardwareDetector.getHardwareStatus() } returns IrHardwareStatus.Available(listOf(38000 to 38000))
        coEvery { deviceRepository.getIrCodes("samsung-nec") } returns listOf(
            IRCodeEntity(
                id = "code-1",
                profileId = "samsung-nec",
                commandType = RemoteCommandType.POWER,
                irProtocol = "NEC",
                frequencyHz = 38_000,
                patternMicros = listOf(9000, 4500, 560, 560),
                isHardwareVerified = true
            )
        )
        every { hardwareDetector.transmitBuiltIn(38_000, any()) } returns Result.success(Unit)

        val result = adapter.sendCommand(irTv(), RemoteCommand(RemoteCommandType.POWER))
        assertTrue(result is CommandResult.Success)
    }

    @Test
    fun `sendCommand routes to external USB IR bridge when connected`() = runTest {
        every { hardwareDetector.getHardwareStatus() } returns IrHardwareStatus.ExternalUsbConnected("USB-IR")
        coEvery { deviceRepository.getIrCodes("samsung-nec") } returns listOf(
            IRCodeEntity(
                id = "code-2",
                profileId = "samsung-nec",
                commandType = RemoteCommandType.MUTE,
                irProtocol = "NEC",
                frequencyHz = 38_000,
                patternMicros = listOf(9000, 4500, 560, 1690),
                isHardwareVerified = false
            )
        )
        coEvery { externalIrBridge.transmit(38_000, any()) } returns Result.success(Unit)

        val result = adapter.sendCommand(irTv(), RemoteCommand(RemoteCommandType.MUTE))
        assertTrue(result is CommandResult.Success)
    }
}
