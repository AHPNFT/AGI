package ai.frankenai.nativeapp.channel.plugins

import android.content.Context
import android.util.Log
import org.json.JSONObject

interface ChannelPlugin {
    val id: String
    val name: String
    val description: String
    val aliases: List<String>
    val markdownCapable: Boolean

    suspend fun initialize(context: Context, config: JSONObject): Boolean
    suspend fun shutdown()
    suspend fun sendMessage(chatId: String, message: String, options: JSONObject): Boolean
    suspend fun sendTyping(chatId: String): Boolean
    fun getChannelStatus(): ChannelStatus
}

data class ChannelStatus(
    val connected: Boolean,
    val status: String,
    val error: String? = null,
    val messageCount: Long = 0
)
