package ai.frankenai.nativeapp.ui.screen

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.frankenai.nativeapp.voice.VoiceListeningService
import ai.frankenai.nativeapp.voice.VoiceServiceState

data class TalkMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

enum class TalkModeState {
    IDLE, LISTENING, PROCESSING, SPEAKING
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TalkModeScreen(
    onBack: () -> Unit,
) {
    val serviceState by VoiceListeningService.serviceState.collectAsState()
    val messages = remember { mutableStateListOf<TalkMessage>() }
    var talkModeActive by remember { mutableStateOf(false) }
    var ttsEnabled by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    val talkState = when {
        !talkModeActive -> TalkModeState.IDLE
        serviceState == VoiceServiceState.LISTENING -> TalkModeState.LISTENING
        serviceState == VoiceServiceState.PROCESSING -> TalkModeState.PROCESSING
        serviceState == VoiceServiceState.SPEAKING -> TalkModeState.SPEAKING
        else -> TalkModeState.IDLE
    }

    LaunchedEffect(serviceState) {
        if (!talkModeActive) return@LaunchedEffect
        when (serviceState) {
            VoiceServiceState.LISTENING -> {}
            VoiceServiceState.PROCESSING -> {}
            VoiceServiceState.SPEAKING -> {}
            VoiceServiceState.STOPPED -> {
                if (talkModeActive) {
                    talkModeActive = false
                }
            }
            VoiceServiceState.ERROR -> {
                talkModeActive = false
            }
            else -> {}
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        TopAppBar(
            title = { Text("Talk Mode") },
            navigationIcon = {
                IconButton(onClick = {
                    talkModeActive = false
                    onBack()
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = { ttsEnabled = !ttsEnabled }) {
                    Icon(
                        if (ttsEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                        contentDescription = if (ttsEnabled) "TTS On" else "TTS Off"
                    )
                }
            }
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            if (messages.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Tap the microphone to start\na voice conversation",
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 16.sp
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(messages, key = { it.id }) { message ->
                        TalkMessageBubble(message = message)
                    }
                }
            }
        }

        TalkModeControls(
            talkState = talkState,
            isActive = talkModeActive,
            onToggle = {
                talkModeActive = !talkModeActive
                if (talkModeActive) {
                    messages.add(TalkMessage(isUser = false, text = "Talk mode activated. Start speaking..."))
                } else {
                    messages.add(TalkMessage(isUser = false, text = "Talk mode deactivated."))
                }
            },
            ttsEnabled = ttsEnabled,
            onToggleTts = { ttsEnabled = !ttsEnabled }
        )
    }
}

@Composable
fun TalkMessageBubble(message: TalkMessage) {
    val isUser = message.isUser
    val alignment = if (isUser) Alignment.End else Alignment.Start
    val bgColor = if (isUser) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.surfaceVariant
    val textColor = if (isUser) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            color = bgColor,
            modifier = Modifier.width(280.dp)
        ) {
            Text(
                text = message.text,
                color = textColor,
                modifier = Modifier.padding(12.dp),
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }
    }
}

@Composable
fun TalkModeControls(
    talkState: TalkModeState,
    isActive: Boolean,
    onToggle: () -> Unit,
    ttsEnabled: Boolean,
    onToggleTts: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val statusText = when (talkState) {
        TalkModeState.IDLE -> "Tap to start"
        TalkModeState.LISTENING -> "Listening..."
        TalkModeState.PROCESSING -> "Thinking..."
        TalkModeState.SPEAKING -> "Speaking..."
    }

    val statusColor = when (talkState) {
        TalkModeState.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
        TalkModeState.LISTENING -> Color(0xFF4CAF50)
        TalkModeState.PROCESSING -> Color(0xFFFFC107)
        TalkModeState.SPEAKING -> Color(0xFF2196F3)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = statusText,
            color = statusColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )

        Spacer(modifier = Modifier.height(16.dp))

        Box(contentAlignment = Alignment.Center) {
            if (talkState == TalkModeState.LISTENING) {
                Canvas(modifier = Modifier.size(100.dp)) {
                    drawCircle(
                        color = Color(0xFF4CAF50).copy(alpha = pulseAlpha * 0.3f),
                        radius = size.minDimension / 2
                    )
                }
            }
            if (talkState == TalkModeState.SPEAKING) {
                Canvas(modifier = Modifier.size(100.dp)) {
                    drawCircle(
                        color = Color(0xFF2196F3).copy(alpha = pulseAlpha * 0.3f),
                        radius = size.minDimension / 2
                    )
                }
            }

            Surface(
                modifier = Modifier.size(72.dp),
                shape = CircleShape,
                color = if (isActive) {
                    when (talkState) {
                        TalkModeState.LISTENING -> Color(0xFF4CAF50)
                        TalkModeState.SPEAKING -> Color(0xFF2196F3)
                        TalkModeState.PROCESSING -> Color(0xFFFFC107)
                        TalkModeState.IDLE -> MaterialTheme.colorScheme.error
                    }
                } else MaterialTheme.colorScheme.primary,
                shadowElevation = 4.dp
            ) {
                IconButton(
                    onClick = onToggle,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        if (isActive) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = if (isActive) "Stop" else "Start",
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onToggleTts,
                modifier = Modifier.height(36.dp)
            ) {
                Icon(
                    if (ttsEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                    contentDescription = "TTS",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    if (ttsEnabled) "Voice On" else "Voice Off",
                    fontSize = 12.sp
                )
            }
        }
    }
}
