package ai.frankenai.nativeapp.channel

import android.content.Context
import android.util.Log
import ai.frankenai.nativeapp.channel.plugins.WeixinChannelPlugin
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

class WeixinBotService : BaseChannelMessageListener("weixin"), PlatformAdapter {

    companion object {
        private const val TAG = "WeixinBotService"
    }

    private var plugin: WeixinChannelPlugin? = null
    private var scope: CoroutineScope? = null
    private var pollJob: Job? = null
    private var extraConfig: Map<String, String> = emptyMap()

    private val _messageFlow = MutableStateFlow<List<ChannelMessage>>(emptyList())
    override val messageFlow: StateFlow<List<ChannelMessage>> = _messageFlow.asStateFlow()

    override val isConnected: Boolean
        get() = isRunning

    override fun startListening() {
        val startTime = System.currentTimeMillis()
        RuntimeLogger.i(TAG, "[微信机器人] ===== 开始启动微信机器人 =====")
        
        if (isRunning) {
            RuntimeLogger.w(TAG, "[微信机器人] 已经在运行中，跳过启�?)
            return
        }
        
        RuntimeLogger.i(TAG, "[微信机器人] 步骤1: 创建插件实例...")
        isRunning = true

        plugin = WeixinChannelPlugin()
        plugin?.setMessageListener { userId, text, messageType, audioUrl ->
            val msgTime = System.currentTimeMillis()
            RuntimeLogger.i(TAG, "[微信机器人] ===== 收到消息 =====")
            RuntimeLogger.i(TAG, "[微信机器人] 时间: $msgTime")
            RuntimeLogger.i(TAG, "[微信机器人] userId: $userId")
            RuntimeLogger.i(TAG, "[微信机器人] 类型: $messageType")
            RuntimeLogger.i(TAG, "[微信机器人] 内容: $text")
            if (audioUrl.isNotEmpty()) {
                RuntimeLogger.i(TAG, "[微信机器人] 音频URL: ${audioUrl.take(50)}")
            }
            RuntimeLogger.i(TAG, "[微信机器人] 调用 onMessageReceived 回调...")
            onMessageReceived(
                IncomingMessage(
                    platform = "weixin",
                    userId = userId,
                    userName = userId,
                    content = text,
                    messageId = "${userId}_${System.currentTimeMillis()}",
                    isGroup = false,
                    messageType = messageType,
                    audioUrl = audioUrl
                )
            )
            RuntimeLogger.i(TAG, "[微信机器人] onMessageReceived 回调完成")
        }

        RuntimeLogger.i(TAG, "[微信机器人] 步骤2: 启动轮询协程...")
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        pollJob = scope?.launch {
            try {
                val ilinkBotId = extraConfig["WEIXIN_BOT_ID"] ?: ""
                val baseUrl = extraConfig["WEIXIN_BASE_URL"] ?: ""
                
                RuntimeLogger.i(TAG, "[微信机器人] 步骤3: 配置参数...")
                RuntimeLogger.i(TAG, "[微信机器人] token: ${token.take(10)}...")
                RuntimeLogger.i(TAG, "[微信机器人] ilinkBotId: $ilinkBotId")
                RuntimeLogger.i(TAG, "[微信机器人] baseUrl: $baseUrl")
                
                val config = JSONObject().apply {
                    put("botToken", token)
                    put("ilinkBotId", ilinkBotId)
                    put("baseUrl", baseUrl)
                }
                
                RuntimeLogger.i(TAG, "[微信机器人] 步骤4: 调用 plugin.initialize()...")
                val initialized = plugin?.initialize(context, config)
                RuntimeLogger.i(TAG, "[微信机器人] initialize 返回�? $initialized")
                
                if (initialized == true) {
                    val elapsed = System.currentTimeMillis() - startTime
                    RuntimeLogger.i(TAG, "[微信机器人] ===== 启动成功，等待消�?(耗时 ${elapsed}ms) =====")
                } else {
                    RuntimeLogger.w(TAG, "[微信机器人] initialize 返回 false，标记为未运�?)
                    isRunning = false
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[微信机器人] ===== 启动失败 =====", e)
                isRunning = false
            }
        }
    }

    override fun stopListening() {
        RuntimeLogger.i(TAG, "[微信机器人] 停止服务")
        isRunning = false
        pollJob?.cancel()
        scope?.cancel()
        plugin?.let {
            RuntimeLogger.d(TAG, "[微信机器人] 调用 plugin.shutdown()")
            runBlocking { it.shutdown() }
        }
        pollJob = null
        scope = null
        plugin = null
        RuntimeLogger.i(TAG, "[微信机器人] 已停�?)
    }

    override suspend fun sendMessage(userId: String, text: String, messageId: String?) {
        try {
            RuntimeLogger.i(TAG, "[微信机器人] 发送消�? to=$userId text=${text.take(50)}")
            val result = plugin?.sendMessage(userId, text, JSONObject())
            RuntimeLogger.d(TAG, "[微信机器人] 发送结�? $result")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[微信机器人] 发送消息失�? ${e.message}", e)
        }
    }

    fun setExtraConfig(config: Map<String, String>) {
        extraConfig = config
    }

    override suspend fun connect(token: String, extra: Map<String, String>): Boolean {
        this.token = token
        setExtraConfig(extra)
        startListening()
        return true
    }

    override suspend fun disconnect() {
        stopListening()
    }

    override suspend fun sendPlatformMessage(chatId: String, content: String, replyTo: String?): Boolean {
        try {
            RuntimeLogger.i(TAG, "[微信机器人] 发送平台消�? to=$chatId text=${content.take(50)}")
            val result = plugin?.sendMessage(chatId, content, JSONObject())
            RuntimeLogger.d(TAG, "[微信机器人] 发送结�? $result")
            return result == true
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[微信机器人] 发送平台消息失�? ${e.message}", e)
            return false
        }
    }

    override fun getAdapterInfo(): Map<String, String> {
        return mapOf(
            "platform" to "weixin",
            "connected" to isConnected.toString(),
            "botId" to (extraConfig["WEIXIN_BOT_ID"] ?: "")
        )
    }
}
