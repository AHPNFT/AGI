package ai.frankenai.nativeapp.gateway

import android.util.Log
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

class GatewayChannelManager {
    companion object {
        private const val TAG = "GatewayChannelManager"
    }

    private val channels = ConcurrentHashMap<String, ChannelState>()

    data class ChannelState(
        val id: String,
        var enabled: Boolean = false,
        var connected: Boolean = false,
        var status: String = "disconnected",
        var config: JSONObject = JSONObject(),
        var lastError: String? = null,
        var messageCount: Long = 0,
        var lastMessageAt: Long? = null
    )

    fun initialize() {
        val defaultChannels = listOf(
            "telegram", "discord", "slack", "whatsapp", "signal",
            "imessage", "nostr", "googlechat", "line", "zalo",
            "bluebubbles", "qq", "dingtalk", "feishu"
        )

        defaultChannels.forEach { channelId ->
            channels[channelId] = ChannelState(
                id = channelId,
                enabled = false,
                status = "not_configured"
            )
        }

        Log.i(TAG, "Initialized ${channels.size} channels")
    }

    fun configureChannel(channelId: String, config: JSONObject) {
        val channel = channels[channelId] ?: ChannelState(id = channelId).also {
            channels[channelId] = it
        }

        channel.enabled = config.optBoolean("enabled", true)
        channel.config = config
        channel.status = "configured"

        Log.i(TAG, "Configured channel: $channelId")
    }

    fun getChannelStatus(): org.json.JSONArray {
        return org.json.JSONArray().apply {
            channels.values.forEach { channel ->
                put(JSONObject().apply {
                    put("id", channel.id)
                    put("enabled", channel.enabled)
                    put("connected", channel.connected)
                    put("status", channel.status)
                    put("messageCount", channel.messageCount)
                    put("lastMessageAt", channel.lastMessageAt)
                    put("lastError", channel.lastError)
                })
            }
        }
    }

    fun getActiveChannelCount(): Int {
        return channels.values.count { it.enabled && it.connected }
    }

    fun updateChannelStatus(channelId: String, connected: Boolean, status: String) {
        channels[channelId]?.let {
            it.connected = connected
            it.status = status
        }
    }

    fun recordMessage(channelId: String) {
        channels[channelId]?.let {
            it.messageCount++
            it.lastMessageAt = System.currentTimeMillis()
        }
    }

    fun setChannelError(channelId: String, error: String) {
        channels[channelId]?.let {
            it.lastError = error
            it.status = "error"
        }
    }

    fun getChannel(channelId: String): ChannelState? {
        return channels[channelId]
    }

    fun shutdown() {
        channels.clear()
        Log.i(TAG, "Channel manager shutdown")
    }
}
