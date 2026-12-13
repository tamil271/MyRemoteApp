package com.universalremote.app.ui.remote

import androidx.lifecycle.SavedStateHandle
import com.universalremote.core.command.CommandRouter
import com.universalremote.core.command.DeviceCapabilityRegistry
import com.universalremote.core.database.DeviceRepository
import com.universalremote.core.model.CommandResult
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device
import com.universalremote.core.model.DeviceCategory
import com.universalremote.core.model.ProtocolType
import com.universalremote.core.model.RemoteCommandType
import com.universalremote.core.security.UserPreferences
import com.universalremote.core.security.UserPreferencesRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val deviceRepository: DeviceRepository = mockk(relaxed = true)
    private val commandRouter: CommandRouter = mockk(relaxed = true)
    private val capabilityRegistry: DeviceCapabilityRegistry = mockk(relaxed = true)
    private val preferencesRepository: UserPreferencesRepository = mockk(relaxed = true)

    private val sampleFireTv = Device(
        id = "fire-1",
        name = "Fire TV Stick",
        manufacturer = "Amazon",
        model = "4K Max",
        category = DeviceCategory.FIRE_TV,
        connectionMethod = ConnectionMethod.WIFI,
        protocol = ProtocolType.FIRE_TV_REMOTE,
        ipAddress = "192.168.1.50"
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { deviceRepository.observeAllDevices() } returns MutableStateFlow(listOf(sampleFireTv))
        every { preferencesRepository.preferences } returns MutableStateFlow(UserPreferences())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `connectDevice updates statusBanner on success and error`() = runTest {
        val vm = RemoteViewModel(
            SavedStateHandle(mapOf("deviceId" to "fire-1")),
            deviceRepository,
            commandRouter,
            capabilityRegistry,
            preferencesRepository
        )
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }

        coEvery { commandRouter.connect(sampleFireTv) } returns ConnectionStatus.CONNECTED
        vm.connectDevice()
        assertEquals("Status: CONNECTED", vm.uiState.value.statusBanner)
        assertFalse(vm.uiState.value.isError)

        coEvery { commandRouter.connect(sampleFireTv) } returns ConnectionStatus.ERROR
        vm.connectDevice()
        assertEquals("Status: ERROR", vm.uiState.value.statusBanner)
        assertTrue(vm.uiState.value.isError)

        collectJob.cancel()
    }

    @Test
    fun `sendCommand handles Success, Timeout, and Failure states`() = runTest {
        val vm = RemoteViewModel(
            SavedStateHandle(mapOf("deviceId" to "fire-1")),
            deviceRepository,
            commandRouter,
            capabilityRegistry,
            preferencesRepository
        )
        val collectJob = launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }

        coEvery { commandRouter.dispatch(sampleFireTv, any()) } returns CommandResult.Success("Fire TV: HOME")
        vm.sendCommand(RemoteCommandType.HOME)
        assertEquals("Fire TV: HOME", vm.uiState.value.statusBanner)
        assertFalse(vm.uiState.value.isError)

        coEvery { commandRouter.dispatch(sampleFireTv, any()) } returns CommandResult.Timeout(3000)
        vm.sendCommand(RemoteCommandType.OK)
        assertTrue(vm.uiState.value.isError)
        assertTrue(vm.uiState.value.statusBanner?.contains("timed out") == true)

        coEvery { commandRouter.dispatch(sampleFireTv, any()) } returns CommandResult.Failure("Offline")
        vm.sendCommand(RemoteCommandType.BACK)
        assertTrue(vm.uiState.value.isError)
        assertEquals("Offline", vm.uiState.value.statusBanner)

        collectJob.cancel()
    }
}
