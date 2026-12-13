package com.universalremote.core.protocol.wifi

import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.Device
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.PairingState
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommand
import com.universalremote.core.model.RemoteCommandType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FireTvAdapterTest {

    private val adbClient: AdbFireTvClient = mockk(relaxed = true)
    private val restClient: FireTvRestClient = mockk(relaxed = true)
    private val adapter = FireTvAdapter(adbClient, restClient)

    private fun fireStick(
        ip: String? = "192.168.1.77",
        pairingMetadata: String? = "rest:token-123",
        port: Int? = 8080
    ) = Device(
        id = "fire-1",
        name = "Living Room Fire Stick",
        manufacturer = "Amazon",
        model = "Fire TV Stick 4K",
        category = DeviceCategory.FIRE_TV,
        connectionMethod = ConnectionMethod.WIFI,
        protocol = ProtocolType.FIRE_TV_REMOTE,
        ipAddress = ip,
        port = port,
        pairingMetadata = pairingMetadata
    )

    @Test
    fun `startPairing requests PIN via REST when available`() = runTest {
        coEvery { restClient.requestPinDisplay("192.168.1.77") } returns Result.success(Unit)

        val state = adapter.startPairing(fireStick(pairingMetadata = null))

        assertTrue(state is PairingState.AwaitingPin)
    }

    @Test
    fun `startPairing falls back to ADB when REST is unavailable`() = runTest {
        coEvery { restClient.requestPinDisplay("192.168.1.77") } returns Result.failure(IllegalStateException("HTTP 404"))
        coEvery { adbClient.connect("192.168.1.77", any()) } returns AdbFireTvClient.ConnectResult.AwaitingTvAuthorization

        val state = adapter.startPairing(fireStick(pairingMetadata = null, port = 5555))

        assertTrue(state is PairingState.AwaitingDeviceConfirmation)
    }

    @Test
    fun `submitPairingPin rejects blank PIN and stores token on valid PIN`() = runTest {
        val blank = adapter.submitPairingPin(fireStick(), "   ")
        assertTrue(blank is PairingState.Rejected)

        coEvery { restClient.verifyPin("192.168.1.77", "4821") } returns Result.success("abc-token")
        val paired = adapter.submitPairingPin(fireStick(), "4821")
        assertTrue(paired is PairingState.Paired)
        assertEquals("rest:abc-token", (paired as PairingState.Paired).encryptedTokenOrMetadata)
    }

    @Test
    fun `sendCommand dispatches REST navigation and media actions`() = runTest {
        coEvery { restClient.sendAction("192.168.1.77", "token-123", "home") } returns Result.success(Unit)
        coEvery { restClient.sendMediaAction("192.168.1.77", "token-123", "play") } returns Result.success(Unit)

        val homeRes = adapter.sendCommand(fireStick(), RemoteCommand(RemoteCommandType.HOME))
        val playRes = adapter.sendCommand(fireStick(), RemoteCommand(RemoteCommandType.PLAY))

        assertTrue(homeRes is CommandResult.Success)
        assertTrue(playRes is CommandResult.Success)
        coVerify { restClient.sendAction("192.168.1.77", "token-123", "home") }
        coVerify { restClient.sendMediaAction("192.168.1.77", "token-123", "play") }
    }

    @Test
    fun `sendCommand handles REST volume failure with IR guidance and SecurityException as PairingRequired`() = runTest {
        coEvery { restClient.sendAction("192.168.1.77", "token-123", "volume_up") } returns Result.failure(IllegalStateException("400"))
        coEvery { restClient.sendAction("192.168.1.77", "token-123", "back") } returns Result.failure(SecurityException("Expired"))

        val volRes = adapter.sendCommand(fireStick(), RemoteCommand(RemoteCommandType.VOLUME_UP))
        val backRes = adapter.sendCommand(fireStick(), RemoteCommand(RemoteCommandType.BACK))

        assertTrue(volRes is CommandResult.Failure)
        assertTrue((volRes as CommandResult.Failure).reason.contains("IR", ignoreCase = true))
        assertTrue(backRes is CommandResult.PairingRequired)
    }

    @Test
    fun `sendCommand dispatches ADB keyevent and text input when paired via ADB`() = runTest {
        coEvery { adbClient.sendShellCommand("192.168.1.77", 5555, "input keyevent KEYCODE_HOME") } returns Result.success("")
        coEvery { adbClient.sendShellCommand("192.168.1.77", 5555, "input text \"hello%sworld\"") } returns Result.success("")

        val dev = fireStick(pairingMetadata = "adb_authorized", port = 5555)
        val homeRes = adapter.sendCommand(dev, RemoteCommand(RemoteCommandType.HOME))
        val textRes = adapter.sendCommand(dev, RemoteCommand(RemoteCommandType.TEXT_INPUT, "hello world"))

        assertTrue(homeRes is CommandResult.Success)
        assertTrue(textRes is CommandResult.Success)
    }

    @Test
    fun `supportedCommandsFor includes essential Fire Stick controls`() {
        val supported = adapter.supportedCommandsFor(ProtocolType.FIRE_TV_REMOTE)
        assertTrue(RemoteCommandType.HOME in supported)
        assertTrue(RemoteCommandType.BACK in supported)
        assertTrue(RemoteCommandType.OK in supported)
        assertTrue(RemoteCommandType.PLAY in supported)
        assertTrue(RemoteCommandType.TEXT_INPUT in supported)
        assertTrue(RemoteCommandType.VOICE_SEARCH in supported)
    }
}
