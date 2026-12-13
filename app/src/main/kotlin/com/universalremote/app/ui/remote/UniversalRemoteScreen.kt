package com.universalremote.app.ui.remote

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Input
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.universalremote.app.ui.home.StatusPill
import com.universalremote.core.model.RemoteCommandType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalRemoteScreen(
    onBack: () -> Unit,
    onOpenPairing: (String) -> Unit,
    onOpenDeviceSettings: (String) -> Unit,
    viewModel: RemoteViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current

    LaunchedEffect(state.device?.id) {
        val dev = state.device
        if (dev != null && dev.connectionMethod == com.universalremote.core.model.ConnectionMethod.WIFI) {
            viewModel.connectDevice()
        }
    }

    fun dispatch(command: RemoteCommandType) {
        if (state.hapticsEnabled) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        viewModel.sendCommand(command)
    }

    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val transcript = matches?.firstOrNull()
            if (!transcript.isNullOrBlank()) {
                viewModel.handleVoiceTranscript(transcript)
            }
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a remote command (e.g., Volume Up, Pause)")
            }
            runCatching { voiceLauncher.launch(intent) }
                .onFailure { viewModel.showVoiceError("Speech recognizer unavailable on this phone. Use Smart Keyboard instead.") }
        } else {
            viewModel.showVoiceError("Microphone permission is required for Voice Control.")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text(
                            state.device?.name ?: "No Device",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        state.device?.let { StatusPill(it.connectionStatus) }
                    }
                },
                actions = {
                    state.device?.let { dev ->
                        IconButton(onClick = { viewModel.connectDevice() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Reconnect")
                        }
                        IconButton(onClick = { onOpenPairing(dev.id) }) {
                            Icon(Icons.Rounded.Link, contentDescription = "Pair")
                        }
                        IconButton(onClick = { onOpenDeviceSettings(dev.id) }) {
                            Icon(Icons.Rounded.Tune, contentDescription = "Device Settings")
                        }
                    }
                }
            )
        }
    ) { padding ->
        val device = state.device
        if (device == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("Select or add a device to start controlling.")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            state.statusBanner?.let { banner ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (state.isError) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                ) {
                    Text(
                        text = banner,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } ?: state.capabilities?.let { caps ->
                Text(
                    text = "${caps.connectionLabel} • ${caps.compatibilitySummary}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val caps = state.capabilities
            val supported = caps?.supportedCommands ?: emptySet()

            // Top Action Row: Power, Input, Menu, Info (only supported controls)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (caps == null || RemoteCommandType.POWER in supported) {
                    Button(
                        onClick = { dispatch(RemoteCommandType.POWER) },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.size(56.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) {
                        Icon(Icons.Rounded.PowerSettingsNew, contentDescription = "Power")
                    }
                }
                if (caps == null || RemoteCommandType.INPUT_SOURCE in supported) {
                    FilledTonalIconButton(onClick = { dispatch(RemoteCommandType.INPUT_SOURCE) }) {
                        Icon(Icons.AutoMirrored.Rounded.Input, contentDescription = "Source")
                    }
                }
                if (caps == null || RemoteCommandType.MENU in supported) {
                    FilledTonalIconButton(onClick = { dispatch(RemoteCommandType.MENU) }) {
                        Icon(Icons.Rounded.Menu, contentDescription = "Menu")
                    }
                }
                if (caps == null || RemoteCommandType.INFO in supported) {
                    FilledTonalIconButton(onClick = { dispatch(RemoteCommandType.INFO) }) {
                        Icon(Icons.Rounded.Info, contentDescription = "Info")
                    }
                }
            }

            // Ergonomic D-Pad
            if (caps == null || caps.supportsDpad) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(220.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = { dispatch(RemoteCommandType.UP) }) {
                            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Up", modifier = Modifier.size(34.dp))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { dispatch(RemoteCommandType.LEFT) }) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Left", modifier = Modifier.size(34.dp))
                            }
                            Button(
                                onClick = { dispatch(RemoteCommandType.OK) },
                                shape = CircleShape,
                                modifier = Modifier.size(72.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                            ) {
                                Text("OK", fontWeight = FontWeight.Bold)
                            }
                            IconButton(onClick = { dispatch(RemoteCommandType.RIGHT) }) {
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Right", modifier = Modifier.size(34.dp))
                            }
                        }
                        IconButton(onClick = { dispatch(RemoteCommandType.DOWN) }) {
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Down", modifier = Modifier.size(34.dp))
                        }
                    }
                }
            }

            // Back / Home / Keyboard / Voice / Dialpad (capability-filtered)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                if (caps == null || RemoteCommandType.BACK in supported) {
                    FilledTonalIconButton(onClick = { dispatch(RemoteCommandType.BACK) }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
                if (caps == null || RemoteCommandType.HOME in supported) {
                    FilledTonalIconButton(onClick = { dispatch(RemoteCommandType.HOME) }) {
                        Icon(Icons.Rounded.Home, contentDescription = "Home")
                    }
                }
                if (caps?.supportsTextInput == true) {
                    FilledTonalIconButton(onClick = { viewModel.setKeyboardSheetVisible(true) }) {
                        Icon(Icons.Rounded.Keyboard, contentDescription = "Keyboard")
                    }
                }
                if (caps?.supportsVoiceSearch == true) {
                    FilledTonalIconButton(onClick = {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a remote command")
                            }
                            runCatching { voiceLauncher.launch(intent) }
                                .onFailure { viewModel.showVoiceError("Speech recognizer unavailable on this phone. Use Smart Keyboard instead.") }
                        } else {
                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }) {
                        Icon(Icons.Rounded.Mic, contentDescription = "Voice Control")
                    }
                }
                if (caps?.supportsNumberPad == true) {
                    FilledTonalIconButton(onClick = { viewModel.toggleNumberPad() }) {
                        Icon(Icons.Rounded.Dialpad, contentDescription = "Number Pad")
                    }
                }
            }

            // Volume & Channel Rockers (capability-filtered)
            if (caps == null || caps.supportsVolumeControls || caps.supportsChannelControls) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (caps == null || RemoteCommandType.VOLUME_UP in supported || RemoteCommandType.VOLUME_DOWN in supported) {
                        RockerColumn(
                            label = "VOL",
                            onUp = { dispatch(RemoteCommandType.VOLUME_UP) },
                            onDown = { dispatch(RemoteCommandType.VOLUME_DOWN) }
                        )
                    }

                    if (caps == null || RemoteCommandType.MUTE in supported) {
                        FilledTonalIconButton(
                            onClick = { dispatch(RemoteCommandType.MUTE) },
                            modifier = Modifier.size(56.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = "Mute")
                        }
                    }

                    if (caps == null || caps.supportsChannelControls) {
                        RockerColumn(
                            label = "CH",
                            onUp = { dispatch(RemoteCommandType.CHANNEL_UP) },
                            onDown = { dispatch(RemoteCommandType.CHANNEL_DOWN) }
                        )
                    }
                }
            }

            // Media Playback Row (capability-filtered)
            if (caps == null || caps.supportsMediaControls) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    if (caps == null || RemoteCommandType.REWIND in supported) {
                        IconButton(onClick = { dispatch(RemoteCommandType.REWIND) }) {
                            Icon(Icons.Rounded.FastRewind, contentDescription = "Rewind")
                        }
                    }
                    if (caps == null || RemoteCommandType.PLAY in supported) {
                        IconButton(onClick = { dispatch(RemoteCommandType.PLAY) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Play")
                        }
                    }
                    if (caps == null || RemoteCommandType.PAUSE in supported) {
                        IconButton(onClick = { dispatch(RemoteCommandType.PAUSE) }) {
                            Icon(Icons.Rounded.Pause, contentDescription = "Pause")
                        }
                    }
                    if (caps == null || RemoteCommandType.STOP in supported) {
                        IconButton(onClick = { dispatch(RemoteCommandType.STOP) }) {
                            Icon(Icons.Rounded.Stop, contentDescription = "Stop")
                        }
                    }
                    if (caps == null || RemoteCommandType.FAST_FORWARD in supported) {
                        IconButton(onClick = { dispatch(RemoteCommandType.FAST_FORWARD) }) {
                            Icon(Icons.Rounded.FastForward, contentDescription = "Fast Forward")
                        }
                    }
                }
            }

            if (state.showNumberPad && caps?.supportsNumberPad == true) {
                NumberPadGrid(onDigit = { digit -> dispatch(RemoteCommandType.fromDigit(digit)) })
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (state.showKeyboardSheet) {
        var textInput by remember { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = { viewModel.setKeyboardSheetVisible(false) }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Smart Keyboard", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = textInput,
                    onValueChange = { textInput = it },
                    label = { Text("Type text for TV search / login") },
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        viewModel.sendText(textInput)
                        textInput = ""
                        viewModel.setKeyboardSheetVisible(false)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Send Text")
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun RockerColumn(
    label: String,
    onUp: () -> Unit,
    onDown: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onUp) { Text("+", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            IconButton(onClick = onDown) { Text("-", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun NumberPadGrid(onDigit: (Int) -> Unit) {
    val rows = listOf(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9), listOf(0))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { digit ->
                    OutlinedButton(
                        onClick = { onDigit(digit) },
                        modifier = Modifier.size(64.dp, 48.dp)
                    ) {
                        Text(digit.toString(), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}
