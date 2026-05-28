package ai.frankenai.desktop.ui.screen

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.frankenai.desktop.voice.DesktopVoiceEngine
import kotlinx.coroutines.launch

data class DesktopTalkMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

enum class DesktopTalkState {
    IDLE, LISTENING, PROCESSING, SPEAKING
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TalkModeScreen(
    onBack: () -> Unit,
    voiceEngine: DesktopVoiceEngine,
) {
    val messages = remember { mutableStateListOf<DesktopTalkMessage>() }
    var talkModeActive by remember { mutableStateOf(false) }
    var ttsEnabled by remember { mutableStateOf(true) }
    var talkState by remember { mutableStateOf(DesktopTalkState.IDLE) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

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
                    talkState = DesktopTalkState.IDLE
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
                        "Click the microphone to start\na voice conversation",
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
                        DesktopTalkMessageBubble(message = message)
                    }
                }
            }
        }

        DesktopTalkControls(
            talkState = talkState,
            isActive = talkModeActive,
            ttsEnabled = ttsEnabled,
            onToggle = {
                talkModeActive = !talkModeActive
                if (talkModeActive) {
                    talkState = DesktopTalkState.LISTENING
                    messages.add(DesktopTalkMessage(isUser = false, text = "Talk mode activated. Start speaking..."))
                } else {
                    talkState = DesktopTalkState.IDLE
                    voiceEngine.stopRecording()
                    messages.add(DesktopTalkMessage(isUser = false, text = "Talk mode deactivated."))
                }
            },
            onToggleTts = { ttsEnabled = !ttsEnabled }
        )
    }
}

@Composable
fun DesktopTalkMessageBubble(message: DesktopTalkMessage) {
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
            modifier = Modifier.widthIn(max = 360.dp)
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
fun DesktopTalkControls(
    talkState: DesktopTalkState,
    isActive: Boolean,
    ttsEnabled: Boolean,
    onToggle: () -> Unit,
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
        DesktopTalkState.IDLE -> "Click to start"
        DesktopTalkState.LISTENING -> "Listening..."
        DesktopTalkState.PROCESSING -> "Thinking..."
        DesktopTalkState.SPEAKING -> "Speaking..."
    }

    val statusColor = when (talkState) {
        DesktopTalkState.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
        DesktopTalkState.LISTENING -> Color(0xFF4CAF50)
        DesktopTalkState.PROCESSING -> Color(0xFFFFC107)
        DesktopTalkState.SPEAKING -> Color(0xFF2196F3)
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
            if (talkState == DesktopTalkState.LISTENING) {
                Canvas(modifier = Modifier.size(100.dp)) {
                    drawCircle(
                        color = Color(0xFF4CAF50).copy(alpha = pulseAlpha * 0.3f),
                        radius = size.minDimension / 2
                    )
                }
            }
            if (talkState == DesktopTalkState.SPEAKING) {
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
                        DesktopTalkState.LISTENING -> Color(0xFF4CAF50)
                        DesktopTalkState.SPEAKING -> Color(0xFF2196F3)
                        DesktopTalkState.PROCESSING -> Color(0xFFFFC107)
                        DesktopTalkState.IDLE -> MaterialTheme.colorScheme.error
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
