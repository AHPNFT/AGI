package ai.frankenai.desktop.ui.screen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.frankenai.desktop.agent.AgentEvent
import ai.frankenai.desktop.agent.AgentOrchestrator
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    orchestrator: AgentOrchestrator,
    onNavigateSettings: () -> Unit,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    var messages by remember { mutableStateOf(listOf<ChatMessage>()) }
    var inputText by remember { mutableStateOf(TextFieldValue("")) }
    var isGenerating by remember { mutableStateOf(false) }
    var currentAssistantText by remember { mutableStateOf("") }
    var currentReasoningText by remember { mutableStateOf("") }
    var isRecording by remember { mutableStateOf(false) }
    var showToolPanel by remember { mutableStateOf(false) }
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.SmartToy,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            string("app_title"),
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "${orchestrator.getToolCount()} ${string("tools").lowercase()}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        orchestrator.newSession()
                        messages = emptyList()
                    }) {
                        Icon(Icons.Default.AddComment, contentDescription = string("new_session"))
                    }
                    IconButton(onClick = { showToolPanel = !showToolPanel }) {
                        Icon(Icons.Default.Build, contentDescription = string("tools"))
                    }
                    IconButton(onClick = onToggleTheme) {
                        Icon(
                            if (isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                            contentDescription = string("toggle_theme")
                        )
                    }
                    IconButton(onClick = onNavigateSettings) {
                        Icon(Icons.Default.Settings, contentDescription = string("settings"))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            AnimatedVisibility(
                visible = showToolPanel,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                ToolPanel(orchestrator = orchestrator)
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    MessageBubble(message)
                }

                if (isGenerating && currentAssistantText.isNotEmpty()) {
                    item {
                        MessageBubble(
                            ChatMessage(
                                type = MessageType.ASSISTANT,
                                content = currentAssistantText,
                                reasoningContent = currentReasoningText
                            )
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isGenerating,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        string("thinking"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(
                visible = isRecording,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Mic,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        string("recording"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            DesktopInputBar(
                value = inputText,
                onValueChange = { inputText = it },
                onSend = {
                    val text = inputText.text.trim()
                    if (text.isEmpty() || isGenerating) return@DesktopInputBar

                    messages = messages + ChatMessage(type = MessageType.USER, content = text)
                    inputText = TextFieldValue("")
                    isGenerating = true
                    currentAssistantText = ""
                    currentReasoningText = ""

                    scope.launch {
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
                                        if (ttsEnabled) {
                                            voiceEngine.speakAsync(currentAssistantText)
                                        }
                                        currentAssistantText = ""
                                        currentReasoningText = ""
                                    }
                                    isGenerating = false
                                }
                            }
                        }
                    }
                },
                isGenerating = isGenerating,
                onStop = {
                    isGenerating = false
                    if (currentAssistantText.isNotEmpty()) {
                        messages = messages + ChatMessage(
                            type = MessageType.ASSISTANT,
                            content = currentAssistantText,
                            reasoningContent = currentReasoningText
                        )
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
}

@Composable
private fun ToolPanel(orchestrator: AgentOrchestrator) {
    val toolNames = orchestrator.getToolNames()
    val grouped = toolNames.groupBy { name ->
        when {
            name.startsWith("shell") || name == "execute_code" || name == "get_system_info" || name == "get_device_info" -> string("group_system")
            name.startsWith("web") -> string("group_web")
            name.startsWith("read") || name.startsWith("write") || name.startsWith("list") || name.startsWith("delete") || name.startsWith("move") -> string("group_files")
            name.startsWith("open") || name == "set_clipboard" || name == "show_notification" || name == "take_screenshot" || name == "open_file" -> string("group_desktop")
            name.startsWith("todo") -> string("group_tasks")
            name.startsWith("cron") -> string("group_scheduler")
            name.startsWith("memory") || name == "session_search" -> string("group_memory")
            name.startsWith("context") -> string("group_context")
            name.startsWith("tool_permission") -> string("group_permissions")
            name.startsWith("list_cloud") || name.startsWith("switch_cloud") -> string("group_model")
            else -> string("group_other")
        }
    }

    Surface(
        tonalElevation = 2.dp,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                "${string("available_tools")} (${toolNames.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for ((group, tools) in grouped) {
                    Card(
                        shape = RoundedCornerShape(8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(group, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            tools.forEach { tool ->
                                Text(tool, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isUser = message.type == MessageType.USER
    val isError = message.type == MessageType.ERROR
    val isToolCall = message.type == MessageType.TOOL_CALL
    val isToolResult = message.type == MessageType.TOOL_RESULT

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Card(
            modifier = Modifier.widthIn(max = 680.dp),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            ),
            colors = CardDefaults.cardColors(
                containerColor = when {
                    isError -> MaterialTheme.colorScheme.errorContainer
                    isToolCall -> MaterialTheme.colorScheme.tertiaryContainer
                    isToolResult -> MaterialTheme.colorScheme.secondaryContainer
                    isUser -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = when (message.type) {
                            MessageType.USER -> Icons.Default.Person
                            MessageType.ASSISTANT -> Icons.Default.Assistant
                            MessageType.TOOL_CALL -> Icons.Default.Build
                            MessageType.TOOL_RESULT -> Icons.Default.CheckCircle
                            MessageType.ERROR -> Icons.Default.Error
                            MessageType.VOICE -> Icons.Default.Mic
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = when (message.type) {
                            MessageType.USER -> MaterialTheme.colorScheme.primary
                            MessageType.ASSISTANT -> MaterialTheme.colorScheme.secondary
                            MessageType.TOOL_CALL -> MaterialTheme.colorScheme.tertiary
                            MessageType.TOOL_RESULT -> MaterialTheme.colorScheme.secondary
                            MessageType.ERROR -> MaterialTheme.colorScheme.error
                            MessageType.VOICE -> MaterialTheme.colorScheme.primary
                        }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when (message.type) {
                            MessageType.USER -> string("you")
                            MessageType.ASSISTANT -> string("agi")
                            MessageType.TOOL_CALL -> "${string("tool_label")}: ${message.toolName}"
                            MessageType.TOOL_RESULT -> "${string("result_label")}: ${message.toolName}"
                            MessageType.ERROR -> string("error")
                            MessageType.VOICE -> string("voice")
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                if (message.reasoningContent.isNotEmpty()) {
                    Text(
                        text = message.reasoningContent,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                if (message.type == MessageType.VOICE) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        IconButton(
                            onClick = {},
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Play", modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(24.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.1f))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("0:00", style = MaterialTheme.typography.labelSmall)
                    }
                } else {
                    SelectionContainer {
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = when {
                                isError -> MaterialTheme.colorScheme.onErrorContainer
                                isToolCall -> MaterialTheme.colorScheme.onTertiaryContainer
                                isToolResult -> MaterialTheme.colorScheme.onSecondaryContainer
                                isUser -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopInputBar(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onSend: () -> Unit,
    isGenerating: Boolean,
    onStop: () -> Unit,
    voiceEnabled: Boolean = false,
    isRecording: Boolean = false,
    onVoiceToggle: () -> Unit = {}
) {
    Surface(
        tonalElevation = 2.dp,
        shadowElevation = 8.dp,
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (voiceEnabled) {
                FilledTonalIconButton(
                    onClick = onVoiceToggle,
                    modifier = Modifier.height(48.dp).width(48.dp),
                    shape = CircleShape,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (isRecording) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Icon(
                        Icons.Default.Mic,
                        contentDescription = "Voice",
                        modifier = Modifier.size(20.dp),
                        tint = if (isRecording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp, max = 160.dp),
                placeholder = { Text(string("input_placeholder")) },
                shape = RoundedCornerShape(24.dp),
                maxLines = 6,
                textStyle = MaterialTheme.typography.bodyLarge
            )

            if (isGenerating) {
                FilledTonalButton(
                    onClick = onStop,
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Icon(Icons.Default.Stop, contentDescription = string("stop"), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(string("stop"))
                }
            } else {
                FilledIconButton(
                    onClick = onSend,
                    modifier = Modifier.height(48.dp).width(48.dp),
                    shape = CircleShape,
                    enabled = value.text.isNotBlank()
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = string("send"),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectionContainer(content: @Composable () -> Unit) {
    content()
}
