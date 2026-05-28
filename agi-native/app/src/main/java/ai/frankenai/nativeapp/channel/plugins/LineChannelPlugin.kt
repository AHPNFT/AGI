package ai.frankenai.nativeapp.channel.plugins

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class LineChannelPlugin : ChannelPlugin {
    companion object {
        private const val TAG = "LineChannel"
        private const val API_BASE = "https://api.line.me/v2"
    }

    override val id = "line"
    override val name = "LINE"
    override val description = "LINE messaging platform"
    override val aliases = listOf("ln")
    override val markdownCapable = false

    private var channelAccessToken: String = ""
    private var connected = false
    private var messageCount: Long = 0

    override suspend fun initialize(context: Context, config: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                channelAccessToken = config.optString("channelAccessToken")
                if (channelAccessToken.isEmpty()) {
                    Log.e(TAG, "Channel access token is required")
                    return@withContext false
                }

                connected = true
                Log.i(TAG, "LINE initialized")
                true
            } catch (e: Exception) {
                Log.e(TAG, "LINE initialization failed", e)
                false
            }
        }
    }

    override suspend fun shutdown() {
        connected = false
        Log.i(TAG, "LINE channel shutdown")
    }

    override suspend fun sendMessage(chatId: String, message: String, options: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                messageCount++
                true
            } catch (e: Exception) {
                Log.e(TAG, "Send message failed", e)
                false
            }
        }
    }

    override suspend fun sendTyping(chatId: String): Boolean {
        return false
    }

    override fun getChannelStatus(): ChannelStatus {
        return ChannelStatus(
            connected = connected,
            status = if (connected) "connected" else "disconnected",
            messageCount = messageCount
        )
    }
}
