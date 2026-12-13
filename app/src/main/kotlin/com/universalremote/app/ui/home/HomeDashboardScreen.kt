package com.universalremote.app.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.universalremote.core.command.DeviceCapabilityRegistry
import com.universalremote.core.model.ConnectionMethod
import com.universalremote.core.model.ConnectionStatus
import com.universalremote.core.model.Device

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    onOpenRemote: (String) -> Unit,
    onAddDevice: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDeviceSettings: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showAddRoomDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My Remotes", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddDevice,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Add Device") }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (state.allDevices.isNotEmpty() || state.selectedRoomId != null || state.rooms.size > 3) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = state.selectedRoomId == null,
                                onClick = { viewModel.selectRoom(null) },
                                label = { Text("All Rooms") }
                            )
                        }
                        items(state.rooms) { room ->
                            FilterChip(
                                selected = state.selectedRoomId == room.id,
                                onClick = { viewModel.selectRoom(room.id) },
                                label = { Text(room.name) }
                            )
                        }
                        item {
                            AssistChip(
                                onClick = { showAddRoomDialog = true },
                                label = { Text("+ Room") }
                            )
                        }
                    }
                }
            }

            item {
                Text(
                    "My Devices (${state.allDevices.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (state.allDevices.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.SettingsRemote,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text("No devices added yet", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Tap 'Add Device' below to add your TV, Fire Stick, or Set-Top Box.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(state.allDevices, key = { it.id }) { device ->
                    DeviceCard(
                        device = device,
                        onClick = { onOpenRemote(device.id) },
                        onToggleFavorite = { viewModel.toggleFavorite(device) },
                        onSettings = { onOpenDeviceSettings(device.id) }
                    )
                }
            }

            if (state.allDevices.size > 3 && state.recentDevices.isNotEmpty()) {
                item {
                    Text(
                        "Recently Used",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                items(state.recentDevices.take(3), key = { "recent_${it.id}" }) { device ->
                    DeviceCard(
                        device = device,
                        onClick = { onOpenRemote(device.id) },
                        onToggleFavorite = { viewModel.toggleFavorite(device) },
                        onSettings = { onOpenDeviceSettings(device.id) }
                    )
                }
            }

            if (state.favoriteDevices.isNotEmpty()) {
                item {
                    Text(
                        "Favorites",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(state.favoriteDevices, key = { "fav_${it.id}" }) { device ->
                            Card(
                                modifier = Modifier.clickable { onOpenRemote(device.id) },
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(device.name, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        DeviceCapabilityRegistry.friendlyProtocolLabel(device.protocol),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    if (showAddRoomDialog) {
        var roomName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddRoomDialog = false },
            title = { Text("Add Room") },
            text = {
                OutlinedTextField(
                    value = roomName,
                    onValueChange = { roomName = it },
                    label = { Text("Room Name (e.g. Media Room)") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addRoom(roomName)
                        showAddRoomDialog = false
                    }
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddRoomDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DeviceCard(
    device: Device,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSettings: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                val icon = when (device.connectionMethod) {
                    ConnectionMethod.WIFI -> Icons.Rounded.Wifi
                    ConnectionMethod.BLUETOOTH -> Icons.Rounded.Bluetooth
                    ConnectionMethod.IR_BUILTIN, ConnectionMethod.IR_EXTERNAL_USB -> Icons.Rounded.SettingsInputAntenna
                }
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text(device.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${device.manufacturer} • ${DeviceCapabilityRegistry.friendlyProtocolLabel(device.protocol)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusPill(device.connectionStatus)
                }
            }
            Row {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        if (device.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Favorite"
                    )
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Rounded.Tune, contentDescription = "Device settings")
                }
            }
        }
    }
}

@Composable
fun StatusPill(status: ConnectionStatus) {
    val containerColor = when (status) {
        ConnectionStatus.CONNECTED -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f)
        ConnectionStatus.ERROR, ConnectionStatus.UNSUPPORTED -> MaterialTheme.colorScheme.error.copy(alpha = 0.2f)
        ConnectionStatus.PAIRING_REQUIRED -> MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    Surface(color = containerColor, shape = MaterialTheme.shapes.small) {
        Text(
            text = DeviceCapabilityRegistry.friendlyStatusLabel(status),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
