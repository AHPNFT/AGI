package ai.frankenai.desktop.ui.screen

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.frankenai.desktop.agent.AgentEvent
import ai.frankenai.desktop.agent.AgentOrchestrator
import ai.frankenai.desktop.ui.theme.AppColors
import ai.frankenai.desktop.util.RuntimeLogger
import ai.frankenai.desktop.util.SettingsManager
import ai.frankenai.desktop.util.Strings
import ai.frankenai.desktop.util.string
import ai.frankenai.desktop.voice.DesktopVoiceEngine
import kotlinx.coroutines.launch

enum class MessageType { USER, ASSISTANT, TOOL_CALL, TOOL_RESULT, ERROR, VOICE }

data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val type: MessageType,
    val content: String,
    val toolName: String = "",
    val reasoningContent: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Composable
fun ChatScreen(
    orchestrator: AgentOrchestrator,
    onNavigateSettings: () -> Unit
) {
    var messages by remember { mutableStateOf(listOf<ChatMessage>()) }
    var inputText by remember { mutableStateOf(TextFieldValue("")) }
    var isGenerating by remember { mutableStateOf(false) }
    var currentAssistantText by remember { mutableStateOf("") }
    var currentReasoningText by remember { mutableStateOf("") }
    var isRecording by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val voiceEngine = remember { DesktopVoiceEngine() }
    val voiceEnabled = SettingsManager.voiceEnabled
    val ttsEnabled = SettingsManager.ttsEnabled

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
        if (messages.isEmpty()) {
            EmptyChatView(modifier = Modifier.weight(1f))
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(messages, key = { it.id }, contentType = { it.type }) { message ->
                    IdeMessageRow(message)
                }

                if (isGenerating && currentAssistantText.isNotEmpty()) {
                    item(key = "generating", contentType = "generating") {
                        IdeMessageRow(
                            ChatMessage(
                                type = MessageType.ASSISTANT,
                                content = currentAssistantText,
                                reasoningContent = currentReasoningText
                            )
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isGenerating,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val infiniteTransition = rememberInfiniteTransition(label = "Pulse")
                val alpha by infiniteTransition.animateFloat(
                    initialValue = 0.4f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(800, easing = EaseInOut),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "Alpha"
                )
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(AppColors.Primary.copy(alpha = alpha))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    string("thinking"),
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.OnSurfaceVariant,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }
        }

        AnimatedVisibility(
            visible = isRecording,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val infiniteTransition = rememberInfiniteTransition(label = "Recording")
                val alpha by infiniteTransition.animateFloat(
                    initialValue = 0.4f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(600, easing = EaseInOut),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "RecordingAlpha"
                )
                Icon(
                    Icons.Default.Mic,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = AppColors.Error.copy(alpha = alpha)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    string("recording"),
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.Error.copy(alpha = alpha),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }
        }

        IdeInputBar(
            value = inputText,
            onValueChange = { inputText = it },
            onSend = {
                val text = inputText.text.trim()
                if (text.isEmpty() || isGenerating) return@IdeInputBar

                RuntimeLogger.logClick("ChatScreen", "action=send_message")
                RuntimeLogger.logChat("user", text)
                messages = messages + ChatMessage(type = MessageType.USER, content = text)
                inputText = TextFieldValue("")
                isGenerating = true
                currentAssistantText = ""
                currentReasoningText = ""

                scope.launch {
                    RuntimeLogger.logChatEvent("start_generation")
                    orchestrator.sendMessage(text).collect { event ->
                        when (event) {
                            is AgentEvent.Token -> {
                                currentAssistantText += event.text
                            }
                            is AgentEvent.Text -> {
                                currentAssistantText += event.text
                            }
                            is AgentEvent.ToolCalling -> {
                                if (currentAssistantText.isNotEmpty()) {
                                    messages = messages + ChatMessage(
                                        type = MessageType.ASSISTANT,
                                        content = currentAssistantText,
                                        reasoningContent = currentReasoningText
                                    )
                                    currentAssistantText = ""
                                    currentReasoningText = ""
                                }
                                messages = messages + ChatMessage(
                                    type = MessageType.TOOL_CALL,
                                    content = event.arguments,
                                    toolName = event.name
                                )
                            }
                            is AgentEvent.ToolResult -> {
                                messages = messages + ChatMessage(
                                    type = MessageType.TOOL_RESULT,
                                    content = event.result.take(2000),
                                    toolName = event.name
                                )
                            }
                            is AgentEvent.Error -> {
                                if (currentAssistantText.isNotEmpty()) {
                                    messages = messages + ChatMessage(
                                        type = MessageType.ASSISTANT,
                                        content = currentAssistantText,
                                        reasoningContent = currentReasoningText
                                    )
                                    currentAssistantText = ""
                                    currentReasoningText = ""
                                }
                                messages = messages + ChatMessage(
                                    type = MessageType.ERROR,
                                    content = event.message
                                )
                            }
                            is AgentEvent.Done -> {
                                if (currentAssistantText.isNotEmpty()) {
                                    messages = messages + ChatMessage(
                                        type = MessageType.ASSISTANT,
                                        content = currentAssistantText,
                                        reasoningContent = currentReasoningText
                                    )
                                    RuntimeLogger.logChat("assistant", currentAssistantText)
                                    if (ttsEnabled) {
                                        voiceEngine.speakAsync(currentAssistantText)
                                    }
                                    currentAssistantText = ""
                                    currentReasoningText = ""
                                }
                                RuntimeLogger.logChatEvent("generation_done")
                                isGenerating = false
                            }
                        }
                    }
                }
            },
            isGenerating = isGenerating,
            onStop = {
                RuntimeLogger.logClick("ChatScreen", "action=stop_generation")
                RuntimeLogger.logChatEvent("generation_stopped")
                isGenerating = false
                if (currentAssistantText.isNotEmpty()) {
                    messages = messages + ChatMessage(
                        type = MessageType.ASSISTANT,
                        content = currentAssistantText,
                        reasoningContent = currentReasoningText
                    )
                    RuntimeLogger.logChat("assistant", currentAssistantText, tokens = currentAssistantText.length)
                    currentAssistantText = ""
                    currentReasoningText = ""
                }
            },
            voiceEnabled = voiceEnabled,
            isRecording = isRecording,
            onVoiceToggle = {
                if (isRecording) {
                    voiceEngine.stopRecording()
                    isRecording = false
                } else {
                    isRecording = true
                    voiceEngine.startRecordingAsync { audioData ->
                        isRecording = false
                        val workspacePath = SettingsManager.workspacePath
                        val audioFile = java.io.File(workspacePath, "voice_input_${System.currentTimeMillis()}.wav")
                        voiceEngine.saveRecording(audioData, audioFile)
                        scope.launch {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                inputText = TextFieldValue("[Voice input saved to ${audioFile.name}] Please transcribe this audio and respond to my question.")
                            }
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun EmptyChatView(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(MaterialTheme.shapes.large)
                .background(AppColors.Primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.SmartToy,
                contentDescription = null,
                tint = AppColors.Primary,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            string("app_title"),
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = AppColors.OnSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            "Ready to assist",
            fontSize = 13.sp,
            color = AppColors.OnSurfaceVariant,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun IdeMessageRow(message: ChatMessage) {
    val isUser = message.type == MessageType.USER
    val isError = message.type == MessageType.ERROR
    val isToolCall = message.type == MessageType.TOOL_CALL
    val isToolResult = message.type == MessageType.TOOL_RESULT

    val bgColor = when (message.type) {
        MessageType.USER -> AppColors.UserBubbleBackground
        MessageType.ASSISTANT -> AppColors.AssistantBubbleBackground
        MessageType.TOOL_CALL -> AppColors.ToolCallBubbleBackground
        MessageType.TOOL_RESULT -> AppColors.ToolResultBubbleBackground
        MessageType.ERROR -> AppColors.ErrorBubbleBackground
        MessageType.VOICE -> AppColors.UserBubbleBackground
    }

    val borderColor = when (message.type) {
        MessageType.USER -> AppColors.Primary.copy(alpha = 0.3f)
        MessageType.ASSISTANT -> AppColors.SidePanelBorder
        MessageType.TOOL_CALL -> AppColors.Secondary.copy(alpha = 0.3f)
        MessageType.TOOL_RESULT -> AppColors.SecondaryDark.copy(alpha = 0.3f)
        MessageType.ERROR -> AppColors.Error.copy(alpha = 0.3f)
        MessageType.VOICE -> AppColors.Primary.copy(alpha = 0.3f)
    }

    val labelColor = when (message.type) {
        MessageType.USER -> AppColors.PrimaryLight
        MessageType.ASSISTANT -> AppColors.SecondaryLight
        MessageType.TOOL_CALL -> AppColors.OnSecondaryContainer
        MessageType.TOOL_RESULT -> AppColors.OnSecondaryContainer
        MessageType.ERROR -> AppColors.Error
        MessageType.VOICE -> AppColors.PrimaryLight
    }

    val icon = when (message.type) {
        MessageType.USER -> Icons.Default.Person
        MessageType.ASSISTANT -> Icons.Default.SmartToy
        MessageType.TOOL_CALL -> Icons.Default.Build
        MessageType.TOOL_RESULT -> Icons.Default.CheckCircle
        MessageType.ERROR -> Icons.Default.Error
        MessageType.VOICE -> Icons.Default.Mic
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(borderColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = labelColor
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = when (message.type) {
                            MessageType.USER -> string("you")
                            MessageType.ASSISTANT -> string("agi")
                            MessageType.TOOL_CALL -> "${string("tool_label")}: ${message.toolName}"
                            MessageType.TOOL_RESULT -> "${string("result_label")}: ${message.toolName}"
                            MessageType.ERROR -> string("error")
                            MessageType.VOICE -> string("voice")
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = labelColor,
                        fontFamily = FontFamily.Monospace
                    )
                }

                if (message.reasoningContent.isNotEmpty()) {
                    Text(
                        text = message.reasoningContent,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        color = AppColors.OnSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                    )
                }

                if (message.type == MessageType.VOICE) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            modifier = Modifier.size(16.dp),
                            tint = AppColors.OnSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(16.dp)
                                .clip(MaterialTheme.shapes.extraSmall)
                                .background(AppColors.SurfaceVariant.copy(alpha = 0.3f))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "0:00",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = AppColors.OnSurfaceVariant
                        )
                    }
                } else {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppColors.OnBackground,
                        lineHeight = 20.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun IdeInputBar(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onSend: () -> Unit,
    isGenerating: Boolean,
    onStop: () -> Unit,
    voiceEnabled: Boolean = false,
    isRecording: Boolean = false,
    onVoiceToggle: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppColors.InputBarBackground)
            .border(width = 1.dp, color = AppColors.InputBarBorder)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (voiceEnabled) {
                IconButton(
                    onClick = onVoiceToggle,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.Mic,
                        contentDescription = "Voice",
                        modifier = Modifier.size(16.dp),
                        tint = if (isRecording) AppColors.Error else AppColors.OnSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 36.dp, max = 120.dp),
                placeholder = {
                    Text(
                        string("input_placeholder"),
                        color = AppColors.OutlineVariant,
                        fontSize = 13.sp
                    )
                },
                shape = MaterialTheme.shapes.extraSmall,
                maxLines = 4,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = AppColors.OnBackground,
                    fontFamily = FontFamily.Monospace
                ),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = AppColors.SurfaceVariant.copy(alpha = 0.3f),
                    unfocusedContainerColor = AppColors.SurfaceVariant.copy(alpha = 0.15f),
                    focusedIndicatorColor = AppColors.InputBarFocusedBorder,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = AppColors.Primary
                )
            )

            if (isGenerating) {
                IconButton(
                    onClick = onStop,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Default.Stop,
                        contentDescription = string("stop"),
                        modifier = Modifier.size(16.dp),
                        tint = AppColors.Error
                    )
                }
            } else {
                val sendScale by animateFloatAsState(
                    targetValue = if (value.text.isNotBlank()) 1f else 0.9f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "sendScale"
                )
                IconButton(
                    onClick = onSend,
                    enabled = value.text.isNotBlank(),
                    modifier = Modifier
                        .size(32.dp)
                        .scale(sendScale)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = string("send"),
                        modifier = Modifier.size(16.dp),
                        tint = if (value.text.isNotBlank()) AppColors.Primary else AppColors.OutlineVariant
                    )
                }
            }
        }
    }
}
