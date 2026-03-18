package inz.asystentai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.camera.view.PreviewView

@Composable
fun ResponseScreen2(
    sliderValue: Float,
    selectedMode: String,
    isSoundMode: Boolean,

    responseText: String,
    isLoading: Boolean,
    errorMessage: String,

    currentMessageIndex: Int,
    totalMessages: Int,

    onSendRequest: () -> Unit,
    onVoiceCommand: () -> Unit,
    onSliderChange: (Float) -> Unit,
    onSliderRelease: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onLatest: () -> Unit,
    onModeChange: (String) -> Unit,
    onToggleSoundMode: () -> Unit,

    previewView: PreviewView,
) {
    val modes = listOf("zwięzły", "szczegółowy", "opisowy", "szukaj")
    var expanded by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .padding(8.dp)
            ) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 100.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Witaj", style = MaterialTheme.typography.titleMedium)
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 5.dp)
                ) {
                    Text("Częstotliwość: ${(sliderValue * 5).toInt()}s", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = sliderValue,
                        onValueChange = onSliderChange,
                        onValueChangeFinished = onSliderRelease,
                        valueRange = 0f..6f,
                        steps = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 5.dp)
                ) {
                    Text("Tryb asystenta", style = MaterialTheme.typography.labelMedium)
                    Spacer(modifier = Modifier.width(4.dp))
                    Box {
                        Button(
                            onClick = { expanded = true },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text(selectedMode, color = MaterialTheme.colorScheme.onPrimary)
                        }
                        DropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            modes.forEach { mode ->
                                DropdownMenuItem(
                                    onClick = {
                                        expanded = false
                                        onModeChange(mode)
                                    },
                                    text = { Text(mode) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(8.dp)
                        .fillMaxHeight()
                ) {
                    if (isLoading) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Ładuje odpowiedź...")
                                Spacer(modifier = Modifier.height(16.dp))
                                CircularProgressIndicator()
                            }
                        }
                    } else if (totalMessages == 0) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(8.dp)
                            ) {
                                Text("Asystent AI osób niewidomych", style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("Możesz użyć przycisków Wyślij zapytanie lub Komendy głosowe znajdujących się na dole ekranu.")
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(8.dp)
                        ) {
                            if (errorMessage.isNotEmpty()) {
                                Text("Error:", color = MaterialTheme.colorScheme.error)
                                Text(errorMessage)
                            } else {
                                Text("Odpowiedź:", style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(responseText)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .padding(vertical = 8.dp)
                        .fillMaxHeight()
                ) {
                    IconButton(onClick = { if (!isSoundMode) onToggleSoundMode() }) {
                        Icon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = "Powiadomienia dźwiękowe",
                            modifier = Modifier.size(32.dp),
                            tint = if (isSoundMode) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    IconButton(onClick = { if (isSoundMode) onToggleSoundMode() }) {
                        Icon(
                            imageVector = Icons.Default.Phone,
                            contentDescription = "Tryb odczytu TTS",
                            modifier = Modifier.size(32.dp),
                            tint = if (!isSoundMode) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    IconButton(onClick = onPrevious, enabled = currentMessageIndex > 0) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Poprzednia wiadomość")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    IconButton(onClick = onNext, enabled = currentMessageIndex < totalMessages - 1) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Następna wiadomość")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    IconButton(onClick = onLatest, enabled = currentMessageIndex < totalMessages - 1) {
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Najnowsza wiadomość")
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (totalMessages > 0) {
                Text(
                    text = "${currentMessageIndex + 1}/$totalMessages",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .align(Alignment.Start)
                        .padding(start = 16.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                Button(onClick = onSendRequest) { Text("Wyślij zapytanie") }
                Button(onClick = onVoiceCommand) { Text("Komendy głosowe") }
            }
        }
    }
}