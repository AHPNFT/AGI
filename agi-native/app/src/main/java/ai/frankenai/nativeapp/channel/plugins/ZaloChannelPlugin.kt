package ai.frankenai.nativeapp.channel.plugins

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class ZaloChannelPlugin : ChannelPlugin {
    companion object {
        private const val TAG = "ZaloChannel"
        private const val API_BASE = "https://openapi.zalo.me/v2.0"
    }

    override val id = "zalo"
    override val name = "Zalo"
    override val description = "Zalo messaging platform"
    override val aliases = listOf("zl")
    override val markdownCapable = false

    private var accessToken: String = ""
    private var connected = false
    private var messageCount: Long = 0

    override suspend fun initialize(context: Context, config: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                accessToken = config.optString("accessToken")
                if (accessToken.isEmpty()) {
                    Log.e(TAG, "Access token is required")
                    return@withContext false
                }

                connected = true
                Log.i(TAG, "Zalo initialized")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Zalo initialization failed", e)
                false
            }
        }
    }

    override suspend fun shutdown() {
        connected = false
        Log.i(TAG, "Zalo channel shutdown")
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
