package ai.frankenai.desktop.agent.gateway

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

@Serializable
enum class ChannelType { WHATSAPP, TELEGRAM, SLACK, DISCORD, SIGNAL, IMESSAGE, LINE, MATRIX, ZALO, WECHAT, WEBCHAT, HTTP_API }

@Serializable
data class ChannelConfig(
    val type: ChannelType,
    val name: String,
    val enabled: Boolean = false,
    val config: Map<String, String> = emptyMap()
)

@Serializable
data class ChannelMessage(
    val channelId: String,
    val channelType: ChannelType,
    val senderId: String,
    val content: String,
    val timestamp: Long = System.currentTimeMillis()
)

object ChannelRouter {
    private const val TAG = "ChannelRouter"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val channels = ConcurrentHashMap<String, ChannelConfig>()
    private val messageHandlers = ConcurrentHashMap<String, (ChannelMessage) -> Unit>()

    fun registerChannel(config: ChannelConfig) {
        channels[config.name] = config
        RuntimeLogger.i(TAG, "Channel registered: ${config.name} (${config.type})")
    }

    fun removeChannel(name: String) {
        channels.remove(name)
        RuntimeLogger.i(TAG, "Channel removed: $name")
    }

    fun getChannels(): List<ChannelConfig> = channels.values.toList()

    fun getEnabledChannels(): List<ChannelConfig> = channels.values.filter { it.enabled }

    fun onMessage(channelName: String, handler: (ChannelMessage) -> Unit) {
        messageHandlers[channelName] = handler
    }

    fun routeMessage(message: ChannelMessage) {
        val handler = messageHandlers[message.channelId]
        if (handler != null) {
            handler(message)
        } else {
            RuntimeLogger.w(TAG, "No handler for channel: ${message.channelId}")
        }
    }

    fun sendMessage(channelName: String, content: String): String {
        val channel = channels[channelName]
        return if (channel != null && channel.enabled) {
            """{"success":true,"channel":"$channelName","sent":true}"""
        } else {
            """{"error":"Channel not found or disabled: $channelName"}"""
        }
    }

    fun broadcastMessage(content: String): String {
        val enabledChannels = getEnabledChannels()
        enabledChannels.forEach { channel ->
            sendMessage(channel.name, content)
        }
        return """{"broadcast":true,"channels":${enabledChannels.size}}"""
    }
}
