package ai.frankenai.desktop.agent.channel

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class ChannelConfig(
    val id: String = "ch_${UUID.randomUUID().toString().take(8)}",
    val name: String,
    val type: ChannelType,
    val token: String = "",
    val webhookUrl: String = "",
    val enabled: Boolean = true,
    val autoReply: Boolean = false,
    val allowedChats: List<String> = emptyList(),
    val blockedChats: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
)

enum class ChannelType(val displayName: String) {
    TELEGRAM("Telegram"),
    DISCORD("Discord"),
    SLACK("Slack"),
    WEBSOCKET("WebSocket"),
    HTTP("HTTP API")
}

interface ChannelBot {
    val type: ChannelType
    val config: ChannelConfig
    suspend fun start(onMessage: (ChannelMessage) -> Unit)
    suspend fun stop()
    suspend fun sendMessage(chatId: String, text: String): Boolean
    fun isRunning(): Boolean
}

data class ChannelMessage(
    val channelId: String,
    val chatId: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

class ChannelBotManager(private val channelDir: File) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val channels = ConcurrentHashMap<String, ChannelConfig>()
    private val bots = ConcurrentHashMap<String, ChannelBot>()
    private var onIncomingMessage: ((ChannelMessage) -> Unit)? = null

    init {
        channelDir.mkdirs()
        loadConfigs()
    }

    fun setOnIncomingMessage(listener: (ChannelMessage) -> Unit) {
        onIncomingMessage = listener
    }

    fun addChannel(config: ChannelConfig): ChannelConfig {
        channels[config.id] = config
        saveConfig(config)
        RuntimeLogger.i(TAG, "Added channel: ${config.name} (${config.type})")
        return config
    }

    fun removeChannel(channelId: String): Boolean {
        val config = channels.remove(channelId) ?: return false
        runBlocking { bots[channelId]?.stop() }
        bots.remove(channelId)
        File(channelDir, "${channelId}.json").delete()
        RuntimeLogger.i(TAG, "Removed channel: ${config.name}")
        return true
    }

    fun getChannels(): List<ChannelConfig> = channels.values.toList()

    fun getChannel(id: String): ChannelConfig? = channels[id]

    suspend fun startChannel(channelId: String): Boolean {
        val config = channels[channelId] ?: return false
        if (bots.containsKey(channelId)) return true

        val bot = createBot(config)
        if (bot == null) {
            RuntimeLogger.w(TAG, "Unsupported channel type: ${config.type}")
            return false
        }

        try {
            bot.start { message ->
                onIncomingMessage?.invoke(message)
            }
            bots[channelId] = bot
            RuntimeLogger.i(TAG, "Started channel: ${config.name}")
            return true
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to start channel ${config.name}: ${e.message}")
            return false
        }
    }

    suspend fun stopChannel(channelId: String): Boolean {
        val bot = bots.remove(channelId) ?: return false
        bot.stop()
        RuntimeLogger.i(TAG, "Stopped channel: ${channels[channelId]?.name}")
        return true
    }

    suspend fun startAllChannels() {
        for ((id, config) in channels) {
            if (config.enabled && config.token.isNotEmpty()) {
                startChannel(id)
            }
        }
    }

    suspend fun stopAllChannels() {
        for ((id, _) in bots.toList()) {
            stopChannel(id)
        }
    }

    suspend fun sendToChannel(channelId: String, chatId: String, text: String): Boolean {
        val bot = bots[channelId] ?: return false
        return bot.sendMessage(chatId, text)
    }

    suspend fun broadcastToAll(text: String) {
        for ((_, bot) in bots) {
            try {
                bot.sendMessage("all", text)
            } catch (_: Exception) {}
        }
    }

    private fun createBot(config: ChannelConfig): ChannelBot? {
        return when (config.type) {
            ChannelType.TELEGRAM -> TelegramBot(config)
            ChannelType.DISCORD -> DiscordBot(config)
            ChannelType.SLACK -> SlackBot(config)
            ChannelType.WEBSOCKET -> WebSocketBot(config)
            ChannelType.HTTP -> HttpApiBot(config)
        }
    }

    private fun saveConfig(config: ChannelConfig) {
        try {
            val file = File(channelDir, "${config.id}.json")
            file.writeText(json.encodeToString(ChannelConfig.serializer(), config))
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to save channel config: ${e.message}")
        }
    }

    private fun loadConfigs() {
        val files = channelDir.listFiles { f -> f.name.endsWith(".json") } ?: return
        for (file in files) {
            try {
                val config = json.decodeFromString(ChannelConfig.serializer(), file.readText())
                channels[config.id] = config
            } catch (_: Exception) {}
        }
        RuntimeLogger.i(TAG, "Loaded ${channels.size} channel configs")
    }

    companion object {
        private const val TAG = "ChannelBotMgr"
    }
}
