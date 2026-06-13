package ai.frankenai.nativeapp.channel

import ai.frankenai.nativeapp.FrankenAIApplication
import ai.frankenai.nativeapp.agiDataStore
import ai.frankenai.nativeapp.agent.AgentOrchestrator
import ai.frankenai.nativeapp.agent.AgentEvent
import ai.frankenai.nativeapp.util.RuntimeLogger
import ai.frankenai.nativeapp.voice.VoiceAnnouncementManager
import ai.frankenai.nativeapp.voice.VoiceEngineManager
import ai.frankenai.nativeapp.voice.VoiceMessageTranscriber
import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.util.concurrent.ConcurrentHashMap
import java.io.File

data class BotConnectionState(
    val platform: String,
    val isConnected: Boolean,
    val lastError: String? = null,
    val messageCount: Int = 0,
    val dmPolicy: String = "pairing",
    val allowFrom: List<String> = emptyList(),
    val pendingPairingCount: Int = 0
)

class ChannelBotManager(private val context: Context) {

    companion object {
        private const val TAG = "ChannelBotManager"
        
        @Volatile
        private var INSTANCE: ChannelBotManager? = null

        fun getInstance(context: Context): ChannelBotManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: ChannelBotManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val bots = ConcurrentHashMap<String, BaseChannelMessageListener>()
    private val pairingStore = PairingStore(context)
    private val messageRouter = UnifiedMessageRouter(context)
    private val securityAuditor = ChannelSecurityAuditor(context)

    private val _connectionStates = MutableStateFlow<Map<String, BotConnectionState>>(emptyMap())
    val connectionStates: StateFlow<Map<String, BotConnectionState>> = _connectionStates.asStateFlow()

    private val _pendingRequests = MutableStateFlow<List<PairingRequestInfo>>(emptyList())
    val pendingRequests: StateFlow<List<PairingRequestInfo>> = _pendingRequests.asStateFlow()

    val allMessages = messageRouter.allMessages
    val platformStats = messageRouter.platformStats
    val securityFindings = securityAuditor.securityFindings

    init {
        loadPendingRequests()
    }

    fun getSecurityAuditor(): ChannelSecurityAuditor {
        return securityAuditor
    }

    fun startBot(platform: String, token: String, extra: Map<String, String> = emptyMap()) {
        val startTime = System.currentTimeMillis()
        RuntimeLogger.i(TAG, "[通道管理] ===== 开始启动机器人 =====")
        RuntimeLogger.i(TAG, "[通道管理] platform=$platform, extraKeys=${extra.keys.joinToString(",")}")
        scope.launch {
            try {
                RuntimeLogger.i(TAG, "[通道管理] 步骤1: 停止旧机器人实例...")
                stopBotSync(platform)

                RuntimeLogger.i(TAG, "[通道管理] 步骤2: 创建机器人实�?..")
                val bot = when (platform.lowercase()) {
                    "telegram" -> createTelegramBot(token)
                    "discord" -> createDiscordBot(token)
                    "slack" -> createSlackBot(token)
                    "whatsapp" -> createWhatsAppBot(token, extra)
                    "signal" -> createSignalBot(extra)
                    "weixin" -> createWeixinBot(token, extra)
                    else -> {
                        RuntimeLogger.w(TAG, "[通道管理] 不支持的平台: $platform")
                        return@launch
                    }
                }

                RuntimeLogger.i(TAG, "[通道管理] 步骤3: 设置上下文和token...")
                bot.context = context
                bot.token = token

                RuntimeLogger.i(TAG, "[通道管理] 步骤4: 设置消息回调...")
                bot.setMessageCallback { message ->
                    RuntimeLogger.i(TAG, "[通道管理] 收到消息回调: platform=${message.platform} userId=${message.userId} userName=${message.userName}")
                    handleMessage(message)
                }

                if (bot is PlatformAdapter) {
                    RuntimeLogger.i(TAG, "[通道管理] 步骤5: 注册消息路由�?..")
                    messageRouter.registerAdapter(bot)
                }

                RuntimeLogger.i(TAG, "[通道管理] 步骤6: 添加到机器人列表...")
                bots[platform] = bot

                RuntimeLogger.i(TAG, "[通道管理] 步骤7: 启动监听...")
                bot.startListening()

                RuntimeLogger.i(TAG, "[通道管理] 步骤8: 更新连接状�?..")
                updateConnectionState(platform, true, null)
                securityAuditor.updateChannelState(platform, mapOf("isConnected" to true))
                runSecurityAudit()

                val elapsed = System.currentTimeMillis() - startTime
                RuntimeLogger.i(TAG, "[通道管理] ===== 机器人启动成�? $platform, 耗时 ${elapsed}ms =====")
            } catch (e: Exception) {
                val elapsed = System.currentTimeMillis() - startTime
                RuntimeLogger.e(TAG, "[通道管理] ===== 启动机器人失�? $platform, 耗时 ${elapsed}ms - ${e.message} =====", e)
                updateConnectionState(platform, false, e.message)
            }
        }
    }

    private suspend fun stopBotSync(platform: String) {
        try {
            bots[platform]?.stopListening()
            bots.remove(platform)
            updateConnectionState(platform, false, null)
            securityAuditor.updateChannelState(platform, mapOf("isConnected" to false))
            RuntimeLogger.i(TAG, "[通道管理] 机器人停止成�? $platform")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[通道管理] 停止机器人异�? $platform - ${e.message}", e)
        }
    }

    fun stopBot(platform: String) {
        RuntimeLogger.i(TAG, "[通道管理] 停止机器�? platform=$platform")
        scope.launch {
            stopBotSync(platform)
        }
    }

    fun stopAllBots() {
        bots.keys.forEach { platform ->
            stopBot(platform)
        }
    }

    fun getBot(platform: String): ChannelMessageListener? {
        return bots[platform]
    }

    fun isBotRunning(platform: String): Boolean {
        return bots[platform]?.isRunning == true
    }

    suspend fun approvePairing(platform: String, code: String): Pair<String, String>? {
        val result = pairingStore.approveCode(platform, code)
        if (result != null) {
            loadPendingRequests()
        }
        return result
    }

    suspend fun rejectPairing(platform: String, code: String): Boolean {
        return pairingStore.clearPending(platform) > 0
    }

    private fun handleMessage(message: IncomingMessage) {
        val msgTime = System.currentTimeMillis()
        RuntimeLogger.i(TAG, "========================================")
        RuntimeLogger.i(TAG, "[消息处理] ===== 收到新消�?=====")
        RuntimeLogger.i(TAG, "[消息处理] 时间: $msgTime")
        RuntimeLogger.i(TAG, "[消息处理] 平台: ${message.platform}")
        RuntimeLogger.i(TAG, "[消息处理] 用户: ${message.userName} (${message.userId})")
        RuntimeLogger.i(TAG, "[消息处理] 内容: ${message.content}")
        RuntimeLogger.i(TAG, "[消息处理] 类型: ${message.messageType}")
        RuntimeLogger.i(TAG, "[消息处理] 消息ID: ${message.messageId}")
        RuntimeLogger.i(TAG, "========================================")
        
        if (message.messageType == MessageType.AUDIO) {
            scope.launch {
                handleVoiceMessage(message)
            }
            return
        }
        
        val voiceEngine = VoiceEngineManager.getCurrentEngine()
        if (voiceEngine != null && message.platform.lowercase() == "weixin") {
            RuntimeLogger.i(TAG, "[消息处理] 触发微信语音播报...")
            VoiceAnnouncementManager.announceWeChatMessage(message.userName, message.content)
        }
        
        RuntimeLogger.i(TAG, "[消息处理] 步骤1: 创建 ChannelMessage 对象...")
        val channelMsg = ChannelMessage(
            platform = message.platform,
            chatId = message.userId,
            userId = message.userId,
            userName = message.userName,
            content = message.content,
            isFromUser = true,
            timestamp = System.currentTimeMillis()
        )
        
        RuntimeLogger.i(TAG, "[消息处理] 步骤2: 路由消息到统一消息路由�?..")
        scope.launch {
            messageRouter.routeIncomingMessage(channelMsg)
        }
        
        RuntimeLogger.i(TAG, "[消息处理] 步骤3: 检查用户审批状�?..")
        scope.launch {
            try {
                val isApproved = pairingStore.isApproved(message.platform, message.userId)
                RuntimeLogger.i(TAG, "[消息处理] 用户审批状�? ${message.userId} approved=$isApproved")

                if (isApproved) {
                    RuntimeLogger.i(TAG, "[消息处理] 用户已批准，准备调用AI...")
                    updateMessageCount(message.platform)
                    processMessageWithAI(message)
                } else {
                    RuntimeLogger.i(TAG, "[消息处理] 用户未批准，发送配对请�?..")
                    handleUnknownUser(message)
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[消息处理] ===== 处理消息异常 =====", e)
            }
        }
    }

    private suspend fun handleVoiceMessage(message: IncomingMessage) {
        RuntimeLogger.i(TAG, "[语音消息处理] 开始处理语音消�? platform=${message.platform} audioUrl=${message.audioUrl.take(50)}")
        
        VoiceMessageTranscriber.initialize(context)
        
        var audioPath: String? = null
        
        if (message.platform.lowercase() == "telegram") {
            val bot = bots[message.platform]
            if (bot is TelegramBotService) {
                audioPath = bot.downloadVoiceFile(message.audioUrl)
                RuntimeLogger.i(TAG, "[语音消息处理] Telegram音频下载: ${audioPath ?: "失败"}")
            }
        } else if (message.platform.lowercase() == "weixin") {
            if (message.audioUrl.isNotEmpty()) {
                audioPath = downloadWeixinVoice(message.audioUrl)
                RuntimeLogger.i(TAG, "[语音消息处理] 微信音频下载: ${audioPath ?: "失败"}")
            }
        }
        
        if (audioPath == null) {
            RuntimeLogger.e(TAG, "[语音消息处理] 音频文件下载失败")
            val fallbackMsg = message.copy(
                content = "[语音消息 - 无法获取音频文件]",
                messageType = MessageType.TEXT
            )
            routeTextMessage(fallbackMsg)
            return
        }
        
        val transcribedText = VoiceMessageTranscriber.transcribeAudioFile(audioPath)
        
        if (transcribedText.isNullOrBlank()) {
            RuntimeLogger.w(TAG, "[语音消息处理] 语音转文字失�?)
            val fallbackMsg = message.copy(
                content = "[语音消息 - 语音转文字失败]",
                messageType = MessageType.TEXT
            )
            routeTextMessage(fallbackMsg)
        } else {
            RuntimeLogger.i(TAG, "[语音消息处理] 语音转文字成�? ${transcribedText.take(50)}")
            val voiceMsg = message.copy(
                content = "🎤 $transcribedText",
                messageType = MessageType.TEXT
            )
            routeTextMessage(voiceMsg)
        }
        
        try {
            File(audioPath).delete()
        } catch (_: Exception) {}
    }

    private suspend fun downloadWeixinVoice(audioUrl: String): String? {
        return withContext(Dispatchers.IO) {
            try {
                val client = okhttp3.OkHttpClient.Builder()
                    .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                    .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                    .build()
                
                val request = okhttp3.Request.Builder()
                    .url(audioUrl)
                    .build()
                
                val response = client.newCall(request).execute()
                if (!response.isSuccessful) {
                    response.close()
                    return@withContext null
                }
                
                val voiceDir = File(context.filesDir, "voice_messages/weixin")
                if (!voiceDir.exists()) voiceDir.mkdirs()
                val targetFile = File(voiceDir, "voice_${System.currentTimeMillis()}.silk")
                
                response.body?.byteStream()?.use { input ->
                    java.io.FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(8192)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                        }
                    }
                }
                response.close()
                
                RuntimeLogger.i(TAG, "[微信音频下载] 文件保存: ${targetFile.absolutePath} (${targetFile.length()} bytes)")
                targetFile.absolutePath
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[微信音频下载] 失败: ${e.message}", e)
                null
            }
        }
    }

    private fun routeTextMessage(message: IncomingMessage) {
        val voiceEngine = VoiceEngineManager.getCurrentEngine()
        if (voiceEngine != null && message.platform.lowercase() == "weixin") {
            VoiceAnnouncementManager.announceWeChatMessage(message.userName, message.content)
        }
        
        val channelMsg = ChannelMessage(
            platform = message.platform,
            chatId = message.userId,
            userId = message.userId,
            userName = message.userName,
            content = message.content,
            isFromUser = true,
            timestamp = System.currentTimeMillis()
        )
        
        scope.launch {
            messageRouter.routeIncomingMessage(channelMsg)
        }
        
        scope.launch {
            try {
                val isApproved = pairingStore.isApproved(message.platform, message.userId)
                if (isApproved) {
                    updateMessageCount(message.platform)
                    processMessageWithAI(message)
                } else {
                    handleUnknownUser(message)
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[消息处理] 处理消息异常", e)
            }
        }
    }

    private suspend fun processMessageWithAI(message: IncomingMessage) {
        val bot = bots[message.platform] ?: run {
            RuntimeLogger.e(TAG, "[AI处理] 未找到机器人: ${message.platform}")
            return
        }
        
        try {
            RuntimeLogger.i(TAG, "[AI处理] 开始处理消�? ${message.content.take(50)}")
            
            val orchestrator = ai.frankenai.nativeapp.agent.AgentOrchestratorManager.getInstance()
            if (orchestrator == null) {
                RuntimeLogger.e(TAG, "[AI处理] AgentOrchestrator未就�?)
                bot.sendMessage(message.userId, "AI 引擎未就绪，请稍后再�?, message.messageId)
                return
            }

            val prefs = context.agiDataStore.data.first()
            val cloudEnabled = prefs[booleanPreferencesKey("cloud_enabled")] ?: false
            val localModelEnabled = prefs[booleanPreferencesKey("local_model_enabled")] ?: true
            val apiKey = prefs[stringPreferencesKey("cloud_api_key")] ?: ""
            val apiUrl = prefs[stringPreferencesKey("cloud_api_url")] ?: "https://generativelanguage.googleapis.com/v1beta"
            val cloudModel = prefs[stringPreferencesKey("cloud_model")] ?: "gemini-2.0-flash"
            val cloudProviderId = prefs[stringPreferencesKey("cloud_provider_id")] ?: ""
            val localModelPath = prefs[stringPreferencesKey("local_model_path")] ?: ""

            orchestrator.setCloudEnabled(cloudEnabled)
            orchestrator.setLocalModelEnabled(localModelEnabled)
            orchestrator.updateConfig(
                ai.frankenai.nativeapp.llm.LlmConfig(
                    localModelPath = localModelPath,
                    cloudApiKey = apiKey,
                    cloudApiUrl = apiUrl,
                    cloudModel = cloudModel,
                    cloudProviderId = cloudProviderId,
                    preferLocal = false
                )
            )
            val apiKeyMasked = if (apiKey.length > 8) "${apiKey.take(8)}***" else "***"
            val expectedUrl = "${apiUrl.trimEnd('/')}/chat/completions"
            RuntimeLogger.i(TAG, "[AI处理] 配置加载: cloudEnabled=$cloudEnabled localModelReady=${localModelPath.isNotEmpty()}")
            RuntimeLogger.i(TAG, "[AI处理] 云端配置: providerId=$cloudProviderId model=$cloudModel apiUrl=$apiUrl expectedUrl=$expectedUrl apiKey=$apiKeyMasked")
            
            val response = StringBuilder()
            var tokenCount = 0
            
            orchestrator.sendMessage(message.content).collect { event ->
                when (event) {
                    is AgentEvent.Token -> {
                        response.append(event.text)
                        tokenCount++
                    }
                    is AgentEvent.Text -> {
                        response.append(event.text)
                    }
                    is AgentEvent.Error -> {
                        RuntimeLogger.e(TAG, "[AI处理] 生成错误: ${event.message}")
                        bot.sendMessage(message.userId, "抱歉，处理您的消息时出错: ${event.message}", message.messageId)
                        return@collect
                    }
                    else -> {}
                }
            }
            
            val replyText = response.toString()
                .replace(Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL), "")
                .trim()
            if (replyText.isNotEmpty()) {
                RuntimeLogger.i(TAG, "[AI处理] 发送AI回复�?${message.userName}: ${replyText.take(50)}... (tokens=$tokenCount)")
                bot.sendMessage(message.userId, replyText, message.messageId)
                ai.frankenai.nativeapp.util.NotificationHelper.showReplyNotification(context, message.platform, message.userName, replyText)
                
                val voiceEngine = VoiceEngineManager.getCurrentEngine()
                if (voiceEngine != null) {
                    VoiceAnnouncementManager.announceAGIResponse(replyText)
                }
                
                val botReply = ChannelMessage(
                    platform = message.platform,
                    chatId = message.userId,
                    userId = "bot",
                    userName = "frankenAI Bot",
                    content = replyText,
                    isFromUser = false,
                    timestamp = System.currentTimeMillis()
                )
                messageRouter.routeIncomingMessage(botReply)
            } else {
                RuntimeLogger.w(TAG, "[AI处理] AI回复为空，可能是纯工具调�?)
                val defaultReply = "操作已执�?�?
                bot.sendMessage(message.userId, defaultReply, message.messageId)
                ai.frankenai.nativeapp.util.NotificationHelper.showReplyNotification(context, message.platform, message.userName, defaultReply)
                
                val voiceEngine = VoiceEngineManager.getCurrentEngine()
                if (voiceEngine != null) {
                    VoiceAnnouncementManager.announceAGIResponse(defaultReply)
                }
                
                val botReply = ChannelMessage(
                    platform = message.platform,
                    chatId = message.userId,
                    userId = "bot",
                    userName = "frankenAI Bot",
                    content = defaultReply,
                    isFromUser = false,
                    timestamp = System.currentTimeMillis()
                )
                messageRouter.routeIncomingMessage(botReply)
            }
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[AI处理] 处理消息失败: ${e.message}", e)
            bot.sendMessage(message.userId, "抱歉，处理您的消息时出错", message.messageId)
        }
    }

    private suspend fun handleUnknownUser(message: IncomingMessage) {
        val bot = bots[message.platform] ?: return

        if (pairingStore.isRateLimited(message.platform, message.userId)) {
            Log.i(TAG, "User ${message.userId} is rate limited on ${message.platform}")
            return
        }

        val code = pairingStore.generateCode(
            platform = message.platform,
            userId = message.userId,
            userName = message.userName
        )

        if (code != null) {
            val replyText = buildPairingReply(message.platform, code, message.userName)
            bot.sendMessage(message.userId, replyText, message.messageId)
            Log.i(TAG, "Generated pairing code $code for ${message.userName} on ${message.platform}")
            ai.frankenai.nativeapp.util.NotificationHelper.showPairingNotification(context, message.platform, message.userName, code)
            loadPendingRequests()
        } else {
            Log.w(TAG, "Failed to generate pairing code for ${message.userName}")
        }
    }

    private fun buildPairingReply(platform: String, code: String, userName: String): String {
        return when (platform.lowercase()) {
            "telegram" -> """
                🔐 **配对请求**

                你好 $userName�?

                你需要获�?Bot 主人的批准才能使用此服务�?

                你的配对码：
                `$code`

                请将此代码发送给 Bot 主人以获得批准�?
                此代码将�?1 小时后过期�?
            """.trimIndent()

            "discord" -> """
                🔐 **Pairing Request**

                Hello $userName!

                You need owner approval to use this bot.

                Your pairing code:
                `$code`

                Send this code to the bot owner for approval.
                This code expires in 1 hour.
            """.trimIndent()

            else -> """
                Pairing Request

                Hello $userName!

                Your pairing code: $code

                Please send this code to the bot owner for approval.
                This code expires in 1 hour.
            """.trimIndent()
        }
    }

    private fun createTelegramBot(token: String): BaseChannelMessageListener {
        return TelegramBotService().apply {
            this.token = token
        }
    }

    private fun createDiscordBot(token: String): BaseChannelMessageListener {
        return DiscordBotService().apply {
            this.token = token
        }
    }

    private fun createSlackBot(token: String): BaseChannelMessageListener {
        return SlackBotService().apply {
            this.token = token
        }
    }

    private fun createWhatsAppBot(token: String, extra: Map<String, String>): BaseChannelMessageListener {
        return WhatsAppBotService().apply {
            this.token = token
        }
    }

    private fun createSignalBot(extra: Map<String, String>): BaseChannelMessageListener {
        return SignalBotService().apply {
            this.token = extra["signal_url"] ?: ""
        }
    }

    private fun createWeixinBot(token: String, extra: Map<String, String>): BaseChannelMessageListener {
        return WeixinBotService().apply {
            this.token = token
            setExtraConfig(extra)
        }
    }

    private fun updateConnectionState(platform: String, isConnected: Boolean, error: String?) {
        val currentState = _connectionStates.value.toMutableMap()
        currentState[platform] = BotConnectionState(
            platform = platform,
            isConnected = isConnected,
            lastError = error,
            messageCount = currentState[platform]?.messageCount ?: 0
        )
        _connectionStates.value = currentState
    }

    private fun updateMessageCount(platform: String) {
        val currentState = _connectionStates.value.toMutableMap()
        val state = currentState[platform]
        if (state != null) {
            currentState[platform] = state.copy(messageCount = state.messageCount + 1)
            _connectionStates.value = currentState
        }
    }

    private fun loadPendingRequests() {
        scope.launch {
            val pending = pairingStore.listPending()
            _pendingRequests.value = pending
        }
    }

    fun runSecurityAudit() {
        scope.launch {
            val findings = securityAuditor.runFullAudit()
            Log.i(TAG, "Security audit completed: ${findings.size} findings")
        }
    }

    fun getConnectionStates(): Map<String, BotConnectionState> {
        return _connectionStates.value
    }
}
