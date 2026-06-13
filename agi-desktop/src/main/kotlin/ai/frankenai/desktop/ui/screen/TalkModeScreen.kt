package ai.frankenai.desktop.ui.screen

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.frankenai.desktop.ui.theme.AppColors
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
            .background(AppColors.Background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppColors.Surface)
                .border(width = 1.dp, color = AppColors.SidePanelBorder)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Talk Mode",
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = AppColors.OnSurface,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = { ttsEnabled = !ttsEnabled }, modifier = Modifier.size(28.dp)) {
                Icon(
                    if (ttsEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                    contentDescription = if (ttsEnabled) "TTS On" else "TTS Off",
                    modifier = Modifier.size(14.dp),
                    tint = if (ttsEnabled) AppColors.Primary else AppColors.OnSurfaceVariant
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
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
                        color = AppColors.OnSurfaceVariant,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(messages, key = { it.id }) { message ->
                        IdeTalkMessageBubble(message = message)
                    }
                }
            }
        }

        IdeTalkControls(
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
fun IdeTalkMessageBubble(message: DesktopTalkMessage) {
    val isUser = message.isUser
    val alignment = if (isUser) Alignment.End else Alignment.Start
    val labelColor = if (isUser) AppColors.PrimaryLight else AppColors.SecondaryLight
    val label = if (isUser) "YOU" else "AI"

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = alignment
    ) {
        Text(
            label,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            color = labelColor,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 0.5.sp
        )
        Spacer(modifier = Modifier.height(2.dp))
        Surface(
            shape = MaterialTheme.shapes.extraSmall,
            color = if (isUser) AppColors.UserBubbleBackground else AppColors.AssistantBubbleBackground,
            modifier = Modifier.widthIn(max = 400.dp)
        ) {
            Text(
                text = message.text,
                color = AppColors.OnBackground,
                modifier = Modifier.padding(10.dp),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
fun IdeTalkControls(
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
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    val statusText = when (talkState) {
        DesktopTalkState.IDLE -> "IDLE"
        DesktopTalkState.LISTENING -> "LISTENING..."
        DesktopTalkState.PROCESSING -> "PROCESSING..."
        DesktopTalkState.SPEAKING -> "SPEAKING..."
    }

    val statusColor = when (talkState) {
        DesktopTalkState.IDLE -> AppColors.OnSurfaceVariant
        DesktopTalkState.LISTENING -> AppColors.SecondaryLight
        DesktopTalkState.PROCESSING -> AppColors.Tertiary
        DesktopTalkState.SPEAKING -> AppColors.PrimaryLight
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppColors.Surface)
            .border(width = 1.dp, color = AppColors.SidePanelBorder)
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = statusText,
            color = statusColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        Box(contentAlignment = Alignment.Center) {
            if (talkState == DesktopTalkState.LISTENING || talkState == DesktopTalkState.SPEAKING) {
                Canvas(modifier = Modifier.size(80.dp)) {
                    drawCircle(
                        color = statusColor.copy(alpha = pulseAlpha * 0.2f),
                        radius = size.minDimension / 2
                    )
                }
            }

            Surface(
                modifier = Modifier.size(56.dp),
                shape = CircleShape,
                color = if (isActive) statusColor else AppColors.Primary,
                shadowElevation = 0.dp
            ) {
                IconButton(
                    onClick = onToggle,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Icon(
                        if (isActive) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = if (isActive) "Stop" else "Start",
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            onClick = onToggleTts,
            modifier = Modifier.height(28.dp),
            shape = RoundedCornerShape(4.dp),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = Color.Transparent,
                contentColor = AppColors.OnSurfaceVariant
            ),
            border = androidx.compose.foundation.BorderStroke(1.dp, AppColors.Outline)
        ) {
            Icon(
                if (ttsEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                contentDescription = "TTS",
                modifier = Modifier.size(12.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                if (ttsEnabled) "Voice On" else "Voice Off",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}
