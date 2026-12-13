package com.universalremote.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.universalremote.core.database.DeviceRepository
import com.universalremote.core.database.entity.RoomEntity
import com.universalremote.core.model.Device
import com.universalremote.core.security.UserPreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val rooms: List<RoomEntity> = emptyList(),
    val selectedRoomId: String? = null,
    val favoriteDevices: List<Device> = emptyList(),
    val recentDevices: List<Device> = emptyList(),
    val allDevices: List<Device> = emptyList()
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val deviceRepository: DeviceRepository,
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val selectedRoomId = MutableStateFlow<String?>(null)

    val uiState: StateFlow<HomeUiState> = combine(
        deviceRepository.observeRooms(),
        selectedRoomId,
        deviceRepository.observeFavoriteDevices(),
        deviceRepository.observeRecentDevices(),
        deviceRepository.observeAllDevices()
    ) { rooms, roomFilter, favorites, recent, all ->
        val filtered = if (roomFilter == null) all else all.filter { it.roomId == roomFilter }
        HomeUiState(
            rooms = rooms,
            selectedRoomId = roomFilter,
            favoriteDevices = favorites,
            recentDevices = recent,
            allDevices = filtered
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeUiState())

    fun selectRoom(roomId: String?) {
        selectedRoomId.value = roomId
        viewModelScope.launch {
            preferencesRepository.setLastSelectedRoomId(roomId)
        }
    }

    fun toggleFavorite(device: Device) {
        viewModelScope.launch {
            deviceRepository.toggleFavorite(device.id, !device.isFavorite)
        }
    }

    fun addRoom(name: String) {
        viewModelScope.launch {
            deviceRepository.addRoom(name)
        }
    }
}
