package ai.frankenai.nativeapp.ui.screen

import ai.frankenai.nativeapp.R
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Store
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ai.frankenai.nativeapp.agiDataStore
import ai.frankenai.nativeapp.util.RuntimeLogger
import ai.frankenai.nativeapp.agent.AgentEvent
import ai.frankenai.nativeapp.agent.AgentOrchestrator
import ai.frankenai.nativeapp.agent.AgentOrchestratorManager
import ai.frankenai.nativeapp.llm.LlmConfig
import ai.frankenai.nativeapp.llm.local.LocalLlmEngine
import ai.frankenai.nativeapp.llm.local.GgufLlmEngine
import ai.frankenai.nativeapp.ui.theme.AGIBackground
import ai.frankenai.nativeapp.ui.theme.AGIAccent
import ai.frankenai.nativeapp.ui.theme.AGIError
import ai.frankenai.nativeapp.ui.theme.AGIPrimary
import ai.frankenai.nativeapp.ui.theme.AGISurface
import ai.frankenai.nativeapp.ui.theme.AGISurfaceVariant
import ai.frankenai.nativeapp.ui.theme.AGIText
import ai.frankenai.nativeapp.ui.theme.AGITextSecondary
import ai.frankenai.nativeapp.voice.VoiceEngineManager
import ai.frankenai.nativeapp.voice.VoiceResult
import ai.frankenai.nativeapp.overlay.FloatingBallService
import ai.frankenai.nativeapp.channel.ChannelMessage

enum class MessageType { TEXT, VOICE, IMAGE }

data class ChatMessage(
    val id: String,
    val role: String,
    val content: String,
    val isStreaming: Boolean = false,
    val toolCalls: List<String> = emptyList(),
    val audioPath: String = "",
    val audioDuration: Int = 0,
    val modelName: String = "",
    val type: MessageType = if (audioPath.isNotEmpty()) MessageType.VOICE else MessageType.TEXT
)

data class ModelProfile(
    val id: String,
    val name: String,
    val type: String,
    val cloudProviderId: String = "",
    val cloudApiUrl: String = "",
    val cloudApiKey: String = "",
    val cloudModel: String = ""
)

data class ConversationInfo(
    val id: String,
    val name: String,
    val timestamp: String,
    val messageCount: Int,
    val source: String = "local",
    val platform: String = "",
    val chatUserId: String = ""
)

@Composable
fun ChatScreen(
    navController: NavHostController,
    onNavigateToSettings: () -> Unit,
    onNavigateToModel: () -> Unit
) {
    val context = LocalContext.current
    val viewModel: ChatViewModel = viewModel(factory = object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            @Suppress("UNCHECKED_CAST")
            return ChatViewModel(context) as T
        }
    })
    val scope = rememberCoroutineScope()
    val messages by viewModel.messages.collectAsState()
    val isGenerating by viewModel.isGenerating.collectAsState()
    val modelLoaded by viewModel.modelLoaded.collectAsState()
    val modelLoading by viewModel.modelLoading.collectAsState()
    val currentModelName by viewModel.currentModelName.collectAsState()
    val showCloudConfigDialog by viewModel.showCloudConfigDialog.collectAsState()
    val cloudEnabled by viewModel.cloudEnabled.collectAsState()
    val voiceOutputEnabled by viewModel.voiceOutputEnabled.collectAsState()
    val modelProfiles by viewModel.modelProfiles.collectAsState()
    val conversations by viewModel.conversations.collectAsState()
    val activeProfileId by viewModel.activeProfileId.collectAsState()
    val activeConversationId by viewModel.activeConversationId.collectAsState()

    var inputText by remember { mutableStateOf("") }
    var isRecording by remember { mutableStateOf(false) }
    var isPressing by remember { mutableStateOf(false) }
    var voiceMode by remember { mutableStateOf(false) }
    var showModelPanel by remember { mutableStateOf(false) }
    var showConversationPanel by remember { mutableStateOf(false) }
    var showFavoritesPanel by remember { mutableStateOf(false) }
    var currentlyPlayingId by remember { mutableStateOf<String?>(null) }
    var showMicPermissionDialog by remember { mutableStateOf(false) }
    val mediaPlayer = remember { MediaPlayer() }
    val listState = rememberLazyListState()
    var cameraImageUri by remember { mutableStateOf<Uri?>(null) }

    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) isRecording = true
        else showMicPermissionDialog = true
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success && cameraImageUri != null) viewModel.sendImageMessage(cameraImageUri!!)
    }
    val filePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importModelFromUri(it) }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.size - 1)
    }
    LaunchedEffect(Unit) {
        viewModel.loadModelProfiles()
        viewModel.loadConversations()
    }
    DisposableEffect(Unit) {
        onDispose { mediaPlayer.release() }
    }

    val voiceCallbackScope = remember { kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main + kotlinx.coroutines.SupervisorJob()) }
    val voiceCallback = remember {
        object : (VoiceResult) -> Unit {
            var recognizedText = ""
            override fun invoke(result: VoiceResult) {
                voiceCallbackScope.launch {
                    when (result) {
                        is VoiceResult.PartialText -> { recognizedText = result.text }
                        is VoiceResult.FinalText -> {
                            recognizedText = result.text
                            if (recognizedText.isNotBlank()) {
                                val audioDuration = result.audioDuration ?: 0
                                viewModel.sendVoiceMessage(recognizedText, "", audioDuration)
                                recognizedText = ""
                            }
                        }
                        is VoiceResult.Error -> {
                            if (result.message.isNotEmpty()) Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        }
    }
    val recordingScope = remember { kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO + kotlinx.coroutines.SupervisorJob()) }
    LaunchedEffect(isRecording) {
        if (isRecording) {
            VoiceEngineManager.setVoiceCallback(voiceCallback)
            recordingScope.launch {
                try { VoiceEngineManager.startListening() }
                catch (_: kotlinx.coroutines.CancellationException) { VoiceEngineManager.stopListening() }
                catch (e: Exception) { RuntimeLogger.e("ChatScreen", "Voice error: ${e.message}") }
            }
        } else { VoiceEngineManager.stopListening() }
    }
    DisposableEffect(Unit) {
        VoiceEngineManager.prepareSTT()
        onDispose { VoiceEngineManager.unprepareSTT(); recordingScope.cancel(); voiceCallbackScope.cancel() }
    }

    if (showCloudConfigDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissCloudConfigDialog() },
            title = { Text("Cloud Config Required") },
            text = { Text("Please configure cloud API settings to continue.") },
            confirmButton = { TextButton(onClick = { viewModel.dismissCloudConfigDialog(); onNavigateToModel() }) { Text("Configure") } },
            dismissButton = { TextButton(onClick = { viewModel.dismissCloudConfigDialog() }) { Text("Cancel") } }
        )
    }
    if (showMicPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showMicPermissionDialog = false },
            title = { Text("需要麦克风权限", color = AGIText) },
            text = { Text("语音识别需要麦克风权限才能工作。请在设置中授予麦克风权限�?, color = AGITextSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    showMicPermissionDialog = false
                    try {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply { data = Uri.fromParts("package", context.packageName, null) })
                    } catch (_: Exception) {}
                }) { Text("去设�?) }
            },
            dismissButton = { TextButton(onClick = { showMicPermissionDialog = false }) { Text("取消") } }
        )
    }
    if (showModelPanel) {
        ModelPanelDialog(
            modelProfiles = modelProfiles,
            activeProfileId = activeProfileId,
            onActivate = { profile -> viewModel.activateModelProfile(profile); showModelPanel = false },
            onDismiss = { showModelPanel = false }
        )
    }
    if (showConversationPanel) {
        ConversationPanelDialog(
            conversations = conversations,
            activeConversationId = activeConversationId,
            onNewConversation = { viewModel.createNewConversation(); showConversationPanel = false },
            onSwitch = { id -> viewModel.switchToConversation(id); showConversationPanel = false },
            onDelete = { id -> viewModel.deleteConversation(id) },
            onDismiss = { showConversationPanel = false }
        )
    }
    if (showFavoritesPanel) {
        FavoritesPanelDialog(
            context = context,
            onToggleFavorite = { content -> viewModel.toggleFavorite(content) },
            getFavorites = { viewModel.getFavorites() },
            onDismiss = { showFavoritesPanel = false }
        )
    }

    Column(modifier = Modifier.fillMaxSize().background(AGIBackground)) {
        ChatTopBar(
            modelLoaded = modelLoaded,
            modelLoading = modelLoading,
            currentModelName = currentModelName,
            voiceOutputEnabled = voiceOutputEnabled,
            onToggleVoiceOutput = { viewModel.setVoiceOutputEnabled(it) },
            onShowModelPanel = { showModelPanel = true },
            onShowConversationPanel = { showConversationPanel = true },
            onShowFavoritesPanel = { showFavoritesPanel = true }
        )

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 8.dp)
        ) {
            items(messages, key = { it.id }) { message ->
                MessageBubble(
                    message = message,
                    currentlyPlayingId = currentlyPlayingId,
                    onPlayClick = { path ->
                        try {
                            if (currentlyPlayingId != null && mediaPlayer.isPlaying) mediaPlayer.stop()
                            mediaPlayer.reset()
                            mediaPlayer.setDataSource(path)
                            mediaPlayer.prepare()
                            mediaPlayer.start()
                            currentlyPlayingId = message.id
                            mediaPlayer.setOnCompletionListener { currentlyPlayingId = null }
                        } catch (e: Exception) { currentlyPlayingId = null }
                    },
                    onCopyClick = {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("AGI消息", message.content))
                    },
                    onSpeakClick = {
                        FloatingBallService.interruptSpeech()
                        VoiceEngineManager.stopSpeaking()
                        val chunks = viewModel.simplifyForSpeech(message.content)
                        scope.launch {
                            for (chunk in chunks) {
                                VoiceEngineManager.speak(chunk)
                                delay((chunk.length * 80L + 500L).coerceAtMost(10000L))
                            }
                        }
                    },
                    onShareClick = {
                        context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, message.content) }, "分享"))
                    },
                    onFavoriteClick = { viewModel.toggleFavorite(message.content) }
                )
            }
            if (isGenerating && messages.lastOrNull()?.isStreaming == true) {
                item {
                    Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = AGIAccent)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Thinking...", color = AGITextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }

        ChatInputBar(
            inputText = inputText,
            onInputTextChange = { inputText = it },
            isGenerating = isGenerating,
            isRecording = isRecording,
            isPressing = isPressing,
            voiceMode = voiceMode,
            onSendClick = { if (inputText.isNotBlank()) { viewModel.sendMessage(inputText); inputText = "" } },
            onStopClick = { viewModel.stopGenerating() },
            onToggleVoiceMode = { voiceMode = !voiceMode },
            onStartRecording = {
                isPressing = true
                if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    isRecording = true
                } else {
                    micPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                }
            },
            onStopRecording = { isRecording = false; isPressing = false },
            onCameraClick = {
                val photoFile = java.io.File(context.cacheDir, "photo_${System.currentTimeMillis()}.jpg")
                cameraImageUri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
                cameraImageUri?.let { cameraLauncher.launch(it) }
            },
            onFileClick = { filePickerLauncher.launch(arrayOf("*/*")) },
            modifier = Modifier.imePadding()
        )

        if (!imeVisible) {
            ChatBottomNavBar(
                navController = navController,
                modifier = Modifier.navigationBarsPadding()
            )
        }
    }
}

@Composable
private fun ChatTopBar(
    modelLoaded: Boolean,
    modelLoading: Boolean,
    currentModelName: String,
    voiceOutputEnabled: Boolean,
    onToggleVoiceOutput: (Boolean) -> Unit,
    onShowModelPanel: () -> Unit,
    onShowConversationPanel: () -> Unit,
    onShowFavoritesPanel: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().background(AGISurfaceVariant).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (modelLoaded) currentModelName else "frankenAI",
            color = AGIText,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        if (modelLoading) {
            LinearProgressIndicator(
                modifier = Modifier.width(40.dp).height(2.dp).clip(RoundedCornerShape(1.dp)),
                color = AGIAccent,
                trackColor = AGISurface
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        var showMenu by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { showMenu = true }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.MoreVert, "More", tint = AGITextSecondary, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                DropdownMenuItem(
                    text = { Text("模型选择", color = AGIText, fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Default.Memory, null, tint = AGITextSecondary, modifier = Modifier.size(18.dp)) },
                    onClick = { showMenu = false; onShowModelPanel() }
                )
                DropdownMenuItem(
                    text = { Text("会话切换", color = AGIText, fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Default.Chat, null, tint = AGITextSecondary, modifier = Modifier.size(18.dp)) },
                    onClick = { showMenu = false; onShowConversationPanel() }
                )
                DropdownMenuItem(
                    text = { Text("收藏", color = AGIText, fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Default.Favorite, null, tint = AGITextSecondary, modifier = Modifier.size(18.dp)) },
                    onClick = { showMenu = false; onShowFavoritesPanel() }
                )
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("语音朗读", color = AGIText, fontSize = 14.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = voiceOutputEnabled,
                                onCheckedChange = onToggleVoiceOutput,
                                modifier = Modifier.height(24.dp),
                                colors = SwitchDefaults.colors(checkedTrackColor = AGIPrimary)
                            )
                        }
                    },
                    leadingIcon = { Icon(Icons.Default.VolumeUp, null, tint = if (voiceOutputEnabled) AGIPrimary else AGITextSecondary, modifier = Modifier.size(18.dp)) },
                    onClick = { onToggleVoiceOutput(!voiceOutputEnabled) }
                )
            }
        }
    }
}

@Composable
private fun ChatInputBar(
    inputText: String,
    onInputTextChange: (String) -> Unit,
    isGenerating: Boolean,
    isRecording: Boolean,
    isPressing: Boolean,
    voiceMode: Boolean,
    onSendClick: () -> Unit,
    onStopClick: () -> Unit,
    onToggleVoiceMode: () -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onCameraClick: () -> Unit,
    onFileClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth().background(AGISurface)) {
        if (isPressing) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(modifier = Modifier.size(8.dp)) {
                        drawCircle(color = AGIError)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("松开发送，上滑取消", color = AGIText, fontSize = 14.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (voiceMode) {
                IconButton(onClick = { onToggleVoiceMode() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.CameraAlt, "Camera", tint = AGITextSecondary, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onFileClick, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.AttachFile, "File", tint = AGITextSecondary, modifier = Modifier.size(20.dp))
                }

                Box(
                    modifier = Modifier.weight(1f).height(40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (isPressing) AGIError.copy(alpha = 0.15f) else AGISurfaceVariant)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    onStartRecording()
                                    tryAwaitRelease()
                                    onStopRecording()
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (isPressing) "手指上滑，取消发�? else "按住 说话",
                        color = if (isPressing) AGIError else AGITextSecondary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                IconButton(onClick = { onToggleVoiceMode() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Create, "Keyboard", tint = AGIPrimary, modifier = Modifier.size(22.dp))
                }
            } else {
                IconButton(onClick = onCameraClick, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.CameraAlt, "Camera", tint = AGITextSecondary, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onFileClick, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.AttachFile, "File", tint = AGITextSecondary, modifier = Modifier.size(20.dp))
                }

                BasicTextField(
                    value = inputText,
                    onValueChange = onInputTextChange,
                    modifier = Modifier.weight(1f).heightIn(min = 36.dp, max = 120.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(AGISurfaceVariant)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    textStyle = TextStyle(color = AGIText, fontSize = 14.sp),
                    cursorBrush = SolidColor(AGIAccent),
                    maxLines = 4,
                    decorationBox = { innerTextField ->
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                            if (inputText.isEmpty()) {
                                Text("输入消息...", color = AGITextSecondary, fontSize = 14.sp)
                            }
                            innerTextField()
                        }
                    }
                )

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(onClick = { onToggleVoiceMode() }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Mic, "Voice", tint = AGITextSecondary, modifier = Modifier.size(22.dp))
                }

                if (inputText.isNotBlank()) {
                    Box(
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)).background(AGIPrimary)
                            .clickable(onClick = onSendClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Box(
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)).background(AGIPrimary)
                            .clickable(onClick = onSendClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("发�?, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }

                if (isGenerating) {
                    IconButton(onClick = onStopClick, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Stop, "Stop", tint = AGIError, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBottomNavBar(
    navController: NavHostController,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().height(48.dp).background(AGISurfaceVariant),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(
            Triple(Icons.Default.Chat, "聊天", "chat"),
            Triple(Icons.Default.Store, "市场", "market"),
            Triple(Icons.Default.Settings, "设置", "settings")
        ).forEach { (icon, label, route) ->
            Column(
                modifier = Modifier.weight(1f).clickable {
                    navController.navigate(route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icon, label, modifier = Modifier.size(20.dp), tint = AGITextSecondary)
                Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = AGITextSecondary)
            }
        }
    }
}

@Composable
private fun ModelPanelDialog(
    modelProfiles: List<ModelProfile>,
    activeProfileId: String,
    onActivate: (ModelProfile) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("模型", color = AGIText, fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                items(modelProfiles.size) { index ->
                    val profile = modelProfiles[index]
                    val isActive = profile.id == activeProfileId
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(if (isActive) AGIPrimary.copy(alpha = 0.15f) else Color.Transparent)
                            .clickable { onActivate(profile) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (profile.type == "cloud") Icons.Default.Cloud else Icons.Default.Memory,
                            null,
                            tint = if (profile.type == "cloud") AGIAccent else AGIPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                profile.name,
                                color = if (isActive) AGIPrimary else AGIText,
                                fontSize = 14.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                            Text(
                                if (profile.type == "cloud") "云端 · ${profile.cloudProviderId}" else "本地",
                                color = AGITextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        if (isActive) {
                            Icon(Icons.Default.PlayArrow, null, tint = AGIPrimary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = AGITextSecondary) } }
    )
}

@Composable
private fun ConversationPanelDialog(
    conversations: List<ConversationInfo>,
    activeConversationId: String,
    onNewConversation: () -> Unit,
    onSwitch: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("会话", color = AGIText, fontWeight = FontWeight.Bold) },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(AGIAccent.copy(alpha = 0.1f))
                            .clickable { onNewConversation() }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Create, null, tint = AGIAccent, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("新建会话", color = AGIAccent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
                items(conversations.size) { index ->
                    val conv = conversations[index]
                    val isActive = conv.id == activeConversationId
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .background(if (isActive) AGIPrimary.copy(alpha = 0.15f) else Color.Transparent)
                            .clickable { onSwitch(conv.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                conv.name,
                                color = if (isActive) AGIPrimary else AGIText,
                                fontSize = 14.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                            Text(
                                "${conv.timestamp} · ${conv.messageCount}条消�?,
                                color = AGITextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        IconButton(onClick = { onDelete(conv.id) }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Default.Delete, "Delete", tint = AGIError.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = AGITextSecondary) } }
    )
}

@Composable
private fun FavoritesPanelDialog(
    context: android.content.Context,
    onToggleFavorite: (String) -> Unit,
    getFavorites: () -> List<Pair<String, Long>>,
    onDismiss: () -> Unit
) {
    val favorites = getFavorites()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("收藏", color = AGIText, fontWeight = FontWeight.Bold) },
        text = {
            if (favorites.isEmpty()) {
                Text("暂无收藏", color = AGITextSecondary, fontSize = 14.sp)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                    items(favorites.size) { index ->
                        val (content, timestamp) = favorites[index]
                        val timeStr = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                            .format(java.util.Date(timestamp))
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                .background(AGISurfaceVariant).padding(12.dp)
                        ) {
                            Text(
                                text = content.take(100) + if (content.length > 100) "..." else "",
                                color = AGIText,
                                fontSize = 13.sp,
                                maxLines = 3
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(text = timeStr, color = AGITextSecondary, fontSize = 10.sp)
                                Row {
                                    IconButton(onClick = {
                                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("收藏", content))
                                    }, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Default.ContentCopy, "复制", tint = AGITextSecondary, modifier = Modifier.size(14.dp))
                                    }
                                    IconButton(onClick = {
                                        context.startActivity(android.content.Intent.createChooser(
                                            android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(android.content.Intent.EXTRA_TEXT, content)
                                            }, "分享"
                                        ))
                                    }, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Default.Share, "分享", tint = AGITextSecondary, modifier = Modifier.size(14.dp))
                                    }
                                    IconButton(onClick = { onToggleFavorite(content) }, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Default.Delete, "删除", tint = AGIError.copy(alpha = 0.6f), modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭", color = AGITextSecondary) } }
    )
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    currentlyPlayingId: String?,
    onPlayClick: (String) -> Unit,
    onCopyClick: () -> Unit = {},
    onSpeakClick: () -> Unit = {},
    onShareClick: () -> Unit = {},
    onFavoriteClick: () -> Unit = {}
) {
    val isUser = message.role == "user"
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Card(
            modifier = Modifier.widthIn(max = 280.dp).padding(vertical = 2.dp),
            colors = CardDefaults.cardColors(containerColor = if (isUser) AGIPrimary else AGISurfaceVariant),
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = if (isUser) 16.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 16.dp
            )
        ) {
            if (message.type == MessageType.VOICE) {
                Row(
                    modifier = Modifier
                        .then(if (message.audioPath.isNotEmpty()) Modifier.clickable { onPlayClick(message.audioPath) } else Modifier)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    if (isUser) {
                        Text(
                            text = if (message.audioDuration > 0) "${message.audioDuration}\"" else "",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Canvas(modifier = Modifier.size(width = 80.dp, height = 24.dp)) {
                            val barWidth = 2.dp.toPx()
                            val barCount = 20
                            val barGap = (size.width - barCount * barWidth) / (barCount - 1)
                            for (i in 0 until barCount) {
                                val h = (Math.random().toFloat() * 0.6f + 0.2f) * size.height
                                drawRect(
                                    color = Color.White,
                                    topLeft = androidx.compose.ui.geometry.Offset(i * (barWidth + barGap), (size.height - h) / 2),
                                    size = androidx.compose.ui.geometry.Size(barWidth, h)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            if (currentlyPlayingId == message.id) Icons.Default.Pause else Icons.Default.PlayArrow,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    } else {
                        Icon(
                            if (currentlyPlayingId == message.id) Icons.Default.Pause else Icons.Default.PlayArrow,
                            null,
                            tint = AGIAccent,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Canvas(modifier = Modifier.size(width = 80.dp, height = 24.dp)) {
                            val barWidth = 2.dp.toPx()
                            val barCount = 20
                            val barGap = (size.width - barCount * barWidth) / (barCount - 1)
                            for (i in 0 until barCount) {
                                val h = (Math.random().toFloat() * 0.6f + 0.2f) * size.height
                                drawRect(
                                    color = AGIAccent,
                                    topLeft = androidx.compose.ui.geometry.Offset(i * (barWidth + barGap), (size.height - h) / 2),
                                    size = androidx.compose.ui.geometry.Size(barWidth, h)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (message.audioDuration > 0) "${message.audioDuration}\"" else "",
                            color = AGITextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                SelectionContainer {
                    Text(
                        text = message.content,
                        color = if (isUser) Color.White else AGIText,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
        if (message.modelName.isNotEmpty() && !isUser) {
            Text(
                text = message.modelName,
                color = AGITextSecondary,
                fontSize = 10.sp,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
            )
        }
        if (message.toolCalls.isNotEmpty() && !isUser) {
            Row(
                modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Create, null, tint = AGIAccent, modifier = Modifier.size(10.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = message.toolCalls.joinToString(" �?"),
                    color = AGIAccent,
                    fontSize = 10.sp,
                    maxLines = 1
                )
            }
        }
        if (!isUser && message.content.isNotBlank()) {
            Row(
                modifier = Modifier.padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onCopyClick, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.ContentCopy, "复制", tint = AGITextSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onSpeakClick, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.VolumeUp, "播放", tint = AGITextSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onShareClick, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Share, "分享", tint = AGITextSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onFavoriteClick, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Favorite, "收藏", tint = AGITextSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

class ChatViewModel(private val context: android.content.Context) : ViewModel() {

    private val appContext = context.applicationContext
    private val orchestrator by lazy { AgentOrchestratorManager.getInstance() ?: AgentOrchestrator(context) }
    private val localEngine = LocalLlmEngine.getInstance(context)
    private val ggufEngine = GgufLlmEngine.getInstance(context)
    private val channelBotManager by lazy { ai.frankenai.nativeapp.channel.ChannelBotManager.getInstance(context) }

    private val localModelPathKey = stringPreferencesKey("local_model_path")
    private val cloudEnabledKey = booleanPreferencesKey("cloud_enabled")
    private val localModelEnabledKey = booleanPreferencesKey("local_model_enabled")
    private val apiKeyKey = stringPreferencesKey("cloud_api_key")
    private val apiUrlKey = stringPreferencesKey("cloud_api_url")
    private val cloudModelKey = stringPreferencesKey("cloud_model")
    private val cloudProviderIdKey = stringPreferencesKey("cloud_provider_id")
    private val voiceOutputKey = booleanPreferencesKey("voice_output_enabled")

    val voiceOutputEnabled = context.agiDataStore.data
        .map { it[voiceOutputKey] ?: true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val localModelPath = context.agiDataStore.data
        .map { it[localModelPathKey] ?: "" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    val cloudEnabled = context.agiDataStore.data
        .map { it[cloudEnabledKey] ?: false }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val useMirror = context.agiDataStore.data
        .map { it[booleanPreferencesKey("use_hf_mirror")] ?: true }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val _modelLoaded = MutableStateFlow(false)
    val modelLoaded: StateFlow<Boolean> = _modelLoaded.asStateFlow()

    private val _modelLoading = MutableStateFlow(false)
    val modelLoading: StateFlow<Boolean> = _modelLoading.asStateFlow()

    private val _downloadProgress = MutableStateFlow(-1f)
    val downloadProgress: StateFlow<Float> = _downloadProgress.asStateFlow()

    private val _downloadStatus = MutableStateFlow("")
    val downloadStatus: StateFlow<String> = _downloadStatus.asStateFlow()

    private val _showCloudConfigDialog = MutableStateFlow(false)
    val showCloudConfigDialog: StateFlow<Boolean> = _showCloudConfigDialog.asStateFlow()

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
    val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val _currentModelName = MutableStateFlow("")
    val currentModelName: StateFlow<String> = _currentModelName.asStateFlow()

    val availableModelsForSwitch = combine(
        context.agiDataStore.data.map { it[localModelPathKey] ?: "" },
        context.agiDataStore.data.map { it[cloudEnabledKey] ?: false },
        context.agiDataStore.data.map { it[cloudModelKey] ?: "" },
        context.agiDataStore.data.map { it[localModelEnabledKey] ?: true },
        _modelLoaded
    ) { localPath, cloudOn, cloudModel, localEnabled, loaded ->
        val models = mutableListOf<Pair<String, String>>()
        if (cloudOn && cloudModel.isNotEmpty()) {
            models.add("cloud" to cloudModel)
        }
        if (localEnabled && localPath.isNotEmpty() && java.io.File(localPath).exists()) {
            val name = localPath.substringAfterLast("/")
            models.add("local" to name)
        }
        if (localEnabled) {
            val modelsDir = java.io.File(context.filesDir, "models")
            if (modelsDir.exists()) {
                modelsDir.listFiles()?.filter { it.isFile && (it.name.endsWith(".gguf") || it.name.endsWith(".litertlm") || it.name.endsWith(".task")) }?.forEach { file ->
                    if (file.absolutePath != localPath) {
                        models.add("local" to file.name)
                    }
                }
            }
        }
        models.distinctBy { it.second }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var generateJob: Job? = null
    private var messageCounter = 0
    private var lastSentText = ""
    private var lastSentTime = 0L

    private val chatHistoryFile by lazy { java.io.File(context.filesDir, "chat_history.json") }
    private val conversationsDir by lazy { java.io.File(context.filesDir, "conversations") }
    private val _channelMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private val _modelProfiles = MutableStateFlow<List<ModelProfile>>(emptyList())
    private val _conversations = MutableStateFlow<List<ConversationInfo>>(emptyList())
    private val _activeProfileId = MutableStateFlow("")
    private val _activeConversationId = MutableStateFlow("")
    private var activeConvId: String = "conv_default"

    val modelProfiles: StateFlow<List<ModelProfile>> = _modelProfiles.asStateFlow()
    val conversations: StateFlow<List<ConversationInfo>> = _conversations.asStateFlow()
    val activeProfileId: StateFlow<String> = _activeProfileId.asStateFlow()
    val activeConversationId: StateFlow<String> = _activeConversationId.asStateFlow()

    init {
        viewModelScope.launch {
            kotlinx.coroutines.delay(100)
            try {
                channelBotManager.allMessages.collect { channelMsgs ->
                    val groupedMsgs = channelMsgs.groupBy { "${it.platform}_${it.chatId}" }
                    val chatMsgs = channelMsgs.map { cm ->
                        ChatMessage(
                            id = "ch_${cm.timestamp}_${cm.id.take(8)}",
                            role = if (cm.isFromUser) "user" else "assistant",
                            content = cm.content,
                            modelName = cm.platform
                        )
                    }
                    _channelMessages.value = chatMsgs.sortedBy { it.id }
                    val activeConv = _conversations.value.find { it.id == activeConvId }
                    if (activeConv != null && activeConv.source == "channel") {
                        val convKey = "${activeConv.platform}_${activeConv.chatUserId}"
                        val platformMessages = channelMsgs.filter { "${it.platform}_${it.chatId}" == convKey }
                        val convMsgs = platformMessages.map { cm ->
                            ChatMessage(
                                id = "ch_${cm.timestamp}_${cm.id.take(8)}",
                                role = if (cm.isFromUser) "user" else "assistant",
                                content = cm.content,
                                modelName = cm.platform
                            )
                        }
                        _messages.value = convMsgs.sortedBy { it.id }
                    }
                    updateChannelConversations(groupedMsgs)
                }
            } catch (e: Exception) {
                RuntimeLogger.e("ChatViewModel", "channelBotManager collect异常: ${e.message}", e)
            }
        }
    }

    private fun currentConvFile(): java.io.File {
        return java.io.File(conversationsDir, "$activeConvId.json")
    }

    private fun saveCurrentConversation() {
        try {
            val msgs = _messages.value
            val arr = org.json.JSONArray()
            val meta = org.json.JSONObject().apply {
                put("id", activeConvId)
                put("name", msgs.firstOrNull { it.role == "user" }?.content?.take(20) ?: "新会�?)
                put("timestamp", System.currentTimeMillis().toString())
                put("messageCount", msgs.size)
            }
            arr.put(meta)
            for (msg in msgs) {
                val obj = org.json.JSONObject().apply {
                    put("id", msg.id)
                    put("role", msg.role)
                    put("content", msg.content)
                    if (msg.audioPath.isNotEmpty()) put("audioPath", msg.audioPath)
                    if (msg.audioDuration > 0) put("audioDuration", msg.audioDuration)
                }
                arr.put(obj)
            }
            currentConvFile().writeText(arr.toString())
        } catch (_: Exception) {}
    }

    private fun loadConversationMessages(convId: String): List<ChatMessage> {
        try {
            val file = java.io.File(conversationsDir, "$convId.json")
            if (!file.exists()) return emptyList()
            val arr = org.json.JSONArray(file.readText())
            val msgs = mutableListOf<ChatMessage>()
            for (i in 1 until arr.length()) {
                val obj = arr.getJSONObject(i)
                msgs.add(ChatMessage(
                    id = obj.getString("id"),
                    role = obj.getString("role"),
                    content = obj.optString("content", ""),
                    isStreaming = false,
                    toolCalls = emptyList(),
                    audioPath = obj.optString("audioPath", ""),
                    audioDuration = obj.optInt("audioDuration", 0)
                ))
                val numPart = obj.getString("id").substringAfterLast("_").toIntOrNull() ?: 0
                if (numPart > messageCounter) messageCounter = numPart + 1
            }
            return msgs
        } catch (_: Exception) {}
        return emptyList()
    }

    init {
        viewModelScope.launch {
            loadChatHistory()
            val path = context.agiDataStore.data.map { it[localModelPathKey] ?: "" }.first()
            if (path.isNotEmpty() && java.io.File(path).exists()) {
                loadModel(path)
            }
        }
        viewModelScope.launch {
            ai.frankenai.nativeapp.voice.VoiceListeningService.voiceEvents.collect { event ->
                when (event) {
                    is ai.frankenai.nativeapp.voice.VoiceEvent.UserMessage -> {
                        val userMsg = ChatMessage(id = "voice_user_${messageCounter++}", role = "user", content = event.text)
                        _messages.value = _messages.value + userMsg
                        saveCurrentConversation()
                    }
                    is ai.frankenai.nativeapp.voice.VoiceEvent.AssistantMessage -> {
                        val assistantMsg = ChatMessage(id = "voice_asst_${messageCounter++}", role = "assistant", content = event.text, modelName = "语音助手")
                        _messages.value = _messages.value + assistantMsg
                        saveCurrentConversation()
                    }
                    is ai.frankenai.nativeapp.voice.VoiceEvent.AssistantStreamToken -> {}
                }
            }
        }
    }

    fun loadModel(path: String) {
        viewModelScope.launch {
            if (_modelLoading.value) return@launch
            _modelLoading.value = true
            try {
                _downloadStatus.value = appContext.getString(R.string.loading_model)
                val modelDisplayName = path.substringAfterLast("/")
                val result = orchestrator.loadLocalModel(path)
                _modelLoaded.value = result.isSuccess
                if (result.isSuccess) {
                    val isGguf = path.endsWith(".gguf", ignoreCase = true)
                    val backendInfo = if (isGguf) "GGUF/llama.cpp" else localEngine.getBackendInfo()
                    _currentModelName.value = modelDisplayName
                    _downloadStatus.value = appContext.getString(R.string.model_loaded_success, backendInfo)
                } else {
                    _downloadStatus.value = appContext.getString(R.string.model_load_failed, result.exceptionOrNull()?.message)
                }
            } catch (e: Exception) {
                _modelLoaded.value = false
                _downloadStatus.value = appContext.getString(R.string.model_load_error, e.message)
            } finally {
                _modelLoading.value = false
            }
        }
    }

    fun downloadModel(model: ModelInfo) {
        if (_downloadProgress.value >= 0f) return
        viewModelScope.launch {
            _downloadProgress.value = 0f
            _downloadStatus.value = appContext.getString(R.string.downloading_model, appContext.getString(model.nameResId))
            val useHfMirror = context.agiDataStore.data.map { it[booleanPreferencesKey("use_hf_mirror")] ?: true }.first()
            try {
                withContext(Dispatchers.IO) {
                    val dir = ai.frankenai.nativeapp.util.WorkspaceManager.getModelsDir() ?: java.io.File(context.filesDir, "models")
                    if (!dir.exists()) dir.mkdirs()
                    val targetFile = java.io.File(dir, model.fileName)
                    val client = okhttp3.OkHttpClient.Builder()
                        .connectTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                        .readTimeout(600, java.util.concurrent.TimeUnit.SECONDS)
                        .writeTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                        .followRedirects(true).followSslRedirects(true).build()
                    val downloadUrl = if (useHfMirror) model.mirrorUrl else model.url
                    val request = okhttp3.Request.Builder().url(downloadUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) frankenAI-App/1.0")
                        .header("Accept", "*/*").header("Accept-Encoding", "identity").build()
                    var response = client.newCall(request).execute()
                    if (!response.isSuccessful) {
                        val fallbackUrl = if (useHfMirror) model.url else model.mirrorUrl
                        response.close()
                        val fallbackRequest = okhttp3.Request.Builder().url(fallbackUrl)
                            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) frankenAI-App/1.0")
                            .header("Accept", "*/*").header("Accept-Encoding", "identity").build()
                        response = client.newCall(fallbackRequest).execute()
                        if (!response.isSuccessful) { _downloadProgress.value = -1f; return@withContext }
                    }
                    val body = response.body ?: return@withContext
                    val contentLength = body.contentLength()
                    var bytesRead = 0L
                    val buffer = ByteArray(8192)
                    var lastUpdate = 0L
                    body.byteStream().use { input ->
                        java.io.FileOutputStream(targetFile).use { output ->
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                bytesRead += read
                                val now = System.currentTimeMillis()
                                if (now - lastUpdate > 200) {
                                    lastUpdate = now
                                    _downloadProgress.value = if (contentLength > 0) bytesRead.toFloat() / contentLength else -1f
                                }
                            }
                        }
                    }
                    _downloadProgress.value = 1f
                    _downloadStatus.value = appContext.getString(R.string.download_complete_loading)
                }
                val path = context.agiDataStore.data.map { it[localModelPathKey] ?: "" }.first()
                if (path.isNotEmpty()) loadModel(path)
            } catch (e: Exception) { _downloadProgress.value = -1f }
        }
    }

    fun importModelFromUri(uri: Uri) {
        viewModelScope.launch {
            _downloadProgress.value = 0f
            _downloadStatus.value = appContext.getString(R.string.importing_model)
            try {
                withContext(Dispatchers.IO) {
                    val dir = java.io.File(context.filesDir, "models")
                    if (!dir.exists()) dir.mkdirs()
                    val fileName = uri.lastPathSegment?.substringAfterLast("/") ?: "imported_model.litertlm"
                    val safeName = if (fileName.endsWith(".litertlm") || fileName.endsWith(".task") || fileName.endsWith(".gguf")) fileName else "$fileName.litertlm"
                    val targetFile = java.io.File(dir, safeName)
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        java.io.FileOutputStream(targetFile).use { output ->
                            val buffer = ByteArray(8192)
                            while (true) { val read = input.read(buffer); if (read == -1) break; output.write(buffer, 0, read) }
                        }
                    } ?: run { _downloadProgress.value = -1f; return@withContext }
                    if (targetFile.length() < 1024 * 1024) { targetFile.delete(); _downloadProgress.value = -1f; return@withContext }
                    context.agiDataStore.edit { it[localModelPathKey] = targetFile.absolutePath }
                    _downloadProgress.value = 1f
                }
                val path = context.agiDataStore.data.map { it[localModelPathKey] ?: "" }.first()
                if (path.isNotEmpty()) loadModel(path)
            } catch (e: Exception) { _downloadProgress.value = -1f }
        }
    }

    fun sendMessage(text: String) {
        if (text.isBlank() || _isGenerating.value) return
        if (text == lastSentText && System.currentTimeMillis() - lastSentTime < 2000) return
        lastSentText = text
        lastSentTime = System.currentTimeMillis()
        val userMsg = ChatMessage(id = "user_${messageCounter++}", role = "user", content = text)
        _messages.value = _messages.value + userMsg
        saveCurrentConversation()
        _isGenerating.value = true
        val assistantMsg = ChatMessage(id = "asst_${messageCounter++}", role = "assistant", content = "", isStreaming = true, modelName = _currentModelName.value)
        _messages.value = _messages.value + assistantMsg
        generateJob = viewModelScope.launch {
            try {
                orchestrator.sendMessage(text).collect { event ->
                    when (event) {
                        is AgentEvent.Token -> {
                            val msgs = _messages.value.toMutableList()
                            val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                            if (idx >= 0) {
                                msgs[idx] = msgs[idx].copy(content = msgs[idx].content + event.text)
                                _messages.value = msgs
                            }
                        }
                        is AgentEvent.Text -> {
                            val msgs = _messages.value.toMutableList()
                            val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                            if (idx >= 0) {
                                msgs[idx] = msgs[idx].copy(content = msgs[idx].content + event.text)
                                _messages.value = msgs
                            }
                        }
                        is AgentEvent.ToolCalling -> {
                            val msgs = _messages.value.toMutableList()
                            val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                            if (idx >= 0) {
                                msgs[idx] = msgs[idx].copy(toolCalls = msgs[idx].toolCalls + event.name)
                                _messages.value = msgs
                            }
                        }
                        is AgentEvent.ToolResult -> {}
                        is AgentEvent.Error -> {
                            val msgs = _messages.value.toMutableList()
                            val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                            if (idx >= 0) {
                                val errContent = if (msgs[idx].content.isNotBlank()) msgs[idx].content + "\n\n⚠️ ${event.message}" else "⚠️ ${event.message}"
                                msgs[idx] = msgs[idx].copy(content = errContent, isStreaming = false)
                                _messages.value = msgs
                            }
                        }
                    }
                }
                val msgs = _messages.value.toMutableList()
                val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                if (idx >= 0) {
                    msgs[idx] = msgs[idx].copy(isStreaming = false)
                    _messages.value = msgs
                }
                saveCurrentConversation()
                if (voiceOutputEnabled.value) {
                    val content = _messages.value.lastOrNull { it.role == "assistant" }?.content ?: ""
                    if (content.isNotBlank()) {
                        val chunks = simplifyForSpeech(content)
                        for (chunk in chunks) {
                            VoiceEngineManager.speak(chunk)
                            delay((chunk.length * 80L + 500L).coerceAtMost(10000L))
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                val msgs = _messages.value.toMutableList()
                val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                if (idx >= 0) {
                    msgs[idx] = msgs[idx].copy(isStreaming = false)
                    _messages.value = msgs
                }
                saveCurrentConversation()
                throw e
            } catch (e: Exception) {
                val msgs = _messages.value.toMutableList()
                val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                if (idx >= 0) {
                    msgs[idx] = msgs[idx].copy(content = msgs[idx].content + "\n\n�?${e.message}", isStreaming = false)
                    _messages.value = msgs
                }
            } finally {
                _isGenerating.value = false
                generateJob = null
            }
        }
    }

    fun sendVoiceMessage(text: String, audioPath: String, audioDuration: Int) {
        if (text.isBlank() || _isGenerating.value) return
        val userMsg = ChatMessage(id = "voice_user_${messageCounter++}", role = "user", content = "", audioPath = audioPath, audioDuration = audioDuration, type = MessageType.VOICE)
        _messages.value = _messages.value + userMsg
        saveCurrentConversation()
        _isGenerating.value = true
        val assistantMsg = ChatMessage(id = "voice_asst_${messageCounter++}", role = "assistant", content = "", isStreaming = true, modelName = _currentModelName.value)
        _messages.value = _messages.value + assistantMsg
        generateJob = viewModelScope.launch {
            try {
                orchestrator.sendMessage(text).collect { event ->
                    when (event) {
                        is AgentEvent.Token -> {
                            val msgs = _messages.value.toMutableList()
                            val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                            if (idx >= 0) { msgs[idx] = msgs[idx].copy(content = msgs[idx].content + event.text); _messages.value = msgs }
                        }
                        is AgentEvent.Text -> {
                            val msgs = _messages.value.toMutableList()
                            val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                            if (idx >= 0) { msgs[idx] = msgs[idx].copy(content = msgs[idx].content + event.text); _messages.value = msgs }
                        }
                        is AgentEvent.ToolCalling -> {
                            val msgs = _messages.value.toMutableList()
                            val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                            if (idx >= 0) { msgs[idx] = msgs[idx].copy(toolCalls = msgs[idx].toolCalls + event.name); _messages.value = msgs }
                        }
                        is AgentEvent.ToolResult -> {}
                        is AgentEvent.Error -> {
                            val msgs = _messages.value.toMutableList()
                            val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                            if (idx >= 0) { msgs[idx] = msgs[idx].copy(content = "⚠️ ${event.message}", isStreaming = false); _messages.value = msgs }
                        }
                    }
                }
                val msgs = _messages.value.toMutableList()
                val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                if (idx >= 0) { msgs[idx] = msgs[idx].copy(isStreaming = false); _messages.value = msgs }
                saveCurrentConversation()
            } catch (e: kotlinx.coroutines.CancellationException) {
                val msgs = _messages.value.toMutableList()
                val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                if (idx >= 0) { msgs[idx] = msgs[idx].copy(isStreaming = false); _messages.value = msgs }
                saveCurrentConversation()
                throw e
            } catch (e: Exception) {
                val msgs = _messages.value.toMutableList()
                val idx = msgs.indexOfLast { it.id == assistantMsg.id }
                if (idx >= 0) { msgs[idx] = msgs[idx].copy(content = "�?${e.message}", isStreaming = false); _messages.value = msgs }
            } finally { _isGenerating.value = false; generateJob = null }
        }
    }

    fun sendImageMessage(uri: Uri) {
        val userMsg = ChatMessage(id = "img_user_${messageCounter++}", role = "user", content = "[图片] $uri")
        _messages.value = _messages.value + userMsg
        saveCurrentConversation()
    }

    fun stopGenerating() {
        generateJob?.cancel()
        generateJob = null
        _isGenerating.value = false
        val msgs = _messages.value.toMutableList()
        val idx = msgs.indexOfLast { it.isStreaming }
        if (idx >= 0) { msgs[idx] = msgs[idx].copy(isStreaming = false); _messages.value = msgs }
        saveCurrentConversation()
    }

    fun dismissCloudConfigDialog() { _showCloudConfigDialog.value = false }

    fun setVoiceOutputEnabled(enabled: Boolean) {
        viewModelScope.launch { context.agiDataStore.edit { it[voiceOutputKey] = enabled } }
    }

    fun simplifyForSpeech(text: String): List<String> {
        val cleaned = text.replace(Regex("```[\\s\\S]*?```"), "代码�?)
            .replace(Regex("`[^`]+`"), "代码")
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .replace(Regex("\\*([^*]+)\\*"), "$1")
            .replace(Regex("#+\\s"), "")
            .replace(Regex("\\[([^]]+)\\]\\([^)]+\\)"), "$1")
            .replace(Regex("[\\s]+"), " ")
            .trim()
        return if (cleaned.length > 200) {
            val sentences = cleaned.split(Regex("[。！�?!?]"))
            val chunks = mutableListOf<String>()
            var current = ""
            for (s in sentences) {
                if (s.isNotBlank()) {
                    if (current.length + s.length > 200) { if (current.isNotBlank()) chunks.add(current); current = s }
                    else current += s
                }
            }
            if (current.isNotBlank()) chunks.add(current)
            chunks
        } else listOf(cleaned)
    }

    fun loadModelProfiles() {
        viewModelScope.launch {
            try {
                val profiles = mutableListOf<ModelProfile>()
                val localPath = context.agiDataStore.data.map { it[localModelPathKey] ?: "" }.first()
                val localEnabled = context.agiDataStore.data.map { it[localModelEnabledKey] ?: true }.first()
                if (localEnabled && localPath.isNotEmpty() && java.io.File(localPath).exists()) {
                    profiles.add(ModelProfile(id = "local_default", name = localPath.substringAfterLast("/"), type = "local"))
                }
                val cloudOn = context.agiDataStore.data.map { it[cloudEnabledKey] ?: false }.first()
                if (cloudOn) {
                    val cloudModel = context.agiDataStore.data.map { it[cloudModelKey] ?: "" }.first()
                    val cloudProviderId = context.agiDataStore.data.map { it[cloudProviderIdKey] ?: "" }.first()
                    val cloudApiUrl = context.agiDataStore.data.map { it[apiUrlKey] ?: "" }.first()
                    val cloudApiKey = context.agiDataStore.data.map { it[apiKeyKey] ?: "" }.first()
                    if (cloudModel.isNotEmpty()) {
                        profiles.add(ModelProfile(id = "cloud_default", name = cloudModel, type = "cloud", cloudProviderId = cloudProviderId, cloudApiUrl = cloudApiUrl, cloudApiKey = cloudApiKey, cloudModel = cloudModel))
                    }
                }
                val workspaceDir = ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()
                val cloudConfigsDir = workspaceDir?.let { java.io.File(it, "cloud_configs") }
                if (cloudConfigsDir != null && cloudConfigsDir.exists()) {
                    cloudConfigsDir.listFiles()?.filter { it.name.endsWith(".json") }?.forEach { file ->
                        try {
                            val json = org.json.JSONObject(file.readText())
                            profiles.add(ModelProfile(
                                id = json.optString("id", file.nameWithoutExtension),
                                name = json.optString("name", file.nameWithoutExtension),
                                type = "cloud",
                                cloudProviderId = json.optString("provider", ""),
                                cloudApiUrl = json.optString("apiUrl", ""),
                                cloudApiKey = json.optString("apiKey", ""),
                                cloudModel = json.optString("model", "")
                            ))
                        } catch (_: Exception) {}
                    }
                }
                _modelProfiles.value = profiles
                if (_activeProfileId.value.isEmpty() && profiles.isNotEmpty()) {
                    _activeProfileId.value = profiles.first().id
                }
            } catch (e: Exception) { RuntimeLogger.e("ChatViewModel", "loadModelProfiles error: ${e.message}") }
        }
    }

    fun activateModelProfile(profile: ModelProfile) {
        _activeProfileId.value = profile.id
        viewModelScope.launch {
            if (profile.type == "cloud") {
                context.agiDataStore.edit {
                    it[cloudEnabledKey] = true
                    it[cloudModelKey] = profile.cloudModel
                    it[apiUrlKey] = profile.cloudApiUrl
                    it[apiKeyKey] = profile.cloudApiKey
                    it[cloudProviderIdKey] = profile.cloudProviderId
                }
                _currentModelName.value = profile.name
                _modelLoaded.value = true
                orchestrator.updateConfig(LlmConfig(
                    cloudApiUrl = profile.cloudApiUrl,
                    cloudApiKey = profile.cloudApiKey,
                    cloudModel = profile.cloudModel,
                    cloudProviderId = profile.cloudProviderId
                ))
            } else {
                val path = context.agiDataStore.data.map { it[localModelPathKey] ?: "" }.first()
                if (path.isNotEmpty()) loadModel(path)
            }
        }
    }

    fun loadConversations() {
        viewModelScope.launch {
            try {
                if (!conversationsDir.exists()) conversationsDir.mkdirs()
                val convs = mutableListOf<ConversationInfo>()
                conversationsDir.listFiles()?.filter { it.name.endsWith(".json") }?.forEach { file ->
                    try {
                        val arr = org.json.JSONArray(file.readText())
                        if (arr.length() > 0) {
                            val meta = arr.getJSONObject(0)
                            convs.add(ConversationInfo(
                                id = meta.optString("id", file.nameWithoutExtension),
                                name = meta.optString("name", "新会�?),
                                timestamp = meta.optString("timestamp", ""),
                                messageCount = meta.optInt("messageCount", 0),
                                source = meta.optString("source", "local"),
                                platform = meta.optString("platform", ""),
                                chatUserId = meta.optString("chatUserId", "")
                            ))
                        }
                    } catch (_: Exception) {}
                }
                _conversations.value = convs.sortedByDescending { it.timestamp }
                if (_activeConversationId.value.isEmpty() && convs.isNotEmpty()) {
                    _activeConversationId.value = convs.first().id
                    activeConvId = convs.first().id
                }
            } catch (e: Exception) { RuntimeLogger.e("ChatViewModel", "loadConversations error: ${e.message}") }
        }
    }

    fun createNewConversation() {
        val newId = "conv_${System.currentTimeMillis()}"
        activeConvId = newId
        _activeConversationId.value = newId
        _messages.value = emptyList()
        saveCurrentConversation()
        loadConversations()
    }

    fun switchToConversation(convId: String) {
        activeConvId = convId
        _activeConversationId.value = convId
        _messages.value = loadConversationMessages(convId)
    }

    fun deleteConversation(convId: String) {
        try {
            val file = java.io.File(conversationsDir, "$convId.json")
            if (file.exists()) file.delete()
            if (convId == activeConvId) createNewConversation()
            loadConversations()
        } catch (_: Exception) {}
    }

    private fun loadChatHistory() {
        try {
            if (!conversationsDir.exists()) conversationsDir.mkdirs()
            val files = conversationsDir.listFiles()?.filter { it.name.endsWith(".json") }
            if (!files.isNullOrEmpty()) {
                val latestFile = files.maxByOrNull { it.lastModified() }
                if (latestFile != null) {
                    val convId = latestFile.nameWithoutExtension
                    activeConvId = convId
                    _activeConversationId.value = convId
                    _messages.value = loadConversationMessages(convId)
                    return
                }
            }
            if (chatHistoryFile.exists()) {
                val arr = org.json.JSONArray(chatHistoryFile.readText())
                val msgs = mutableListOf<ChatMessage>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    msgs.add(ChatMessage(
                        id = obj.optString("id", "msg_$i"),
                        role = obj.optString("role", "user"),
                        content = obj.optString("content", ""),
                        isStreaming = false,
                        toolCalls = emptyList(),
                        audioPath = obj.optString("audioPath", ""),
                        audioDuration = obj.optInt("audioDuration", 0)
                    ))
                }
                _messages.value = msgs
                saveCurrentConversation()
            }
        } catch (e: Exception) { RuntimeLogger.e("ChatViewModel", "loadChatHistory error: ${e.message}") }
    }

    private fun updateChannelConversations(groupedMsgs: Map<String, List<ChannelMessage>>) {
        val channelConvs = groupedMsgs.map { (key, msgs) ->
            val parts = key.split("_")
            val platform = parts.getOrElse(0) { "" }
            val chatId = parts.getOrElse(1) { "" }
            val lastMsg = msgs.maxByOrNull { it.timestamp }
            ConversationInfo(
                id = "ch_$key",
                name = "${lastMsg?.userName ?: chatId}@${platform}",
                timestamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(lastMsg?.timestamp ?: 0L)),
                messageCount = msgs.size,
                source = "channel",
                platform = platform,
                chatUserId = chatId
            )
        }
        val localConvs = _conversations.value.filter { it.source != "channel" }
        _conversations.value = (localConvs + channelConvs).sortedByDescending { it.timestamp }
    }

    private val favoritesFile by lazy { java.io.File(context.filesDir, "favorites.json") }

    fun getFavorites(): List<Pair<String, Long>> {
        return try {
            if (!favoritesFile.exists()) return emptyList()
            val arr = org.json.JSONArray(favoritesFile.readText())
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                obj.getString("content") to obj.optLong("timestamp", System.currentTimeMillis())
            }
        } catch (_: Exception) { emptyList() }
    }

    fun toggleFavorite(content: String) {
        try {
            val favorites = getFavorites().toMutableList()
            val existing = favorites.find { it.first == content }
            if (existing != null) {
                favorites.remove(existing)
            } else {
                favorites.add(content to System.currentTimeMillis())
            }
            val arr = org.json.JSONArray()
            for ((c, t) in favorites) {
                arr.put(org.json.JSONObject().apply { put("content", c); put("timestamp", t) })
            }
            favoritesFile.writeText(arr.toString())
        } catch (_: Exception) {}
    }
}
