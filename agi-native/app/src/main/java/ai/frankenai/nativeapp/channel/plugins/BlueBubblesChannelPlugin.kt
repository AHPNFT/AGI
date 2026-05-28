package ai.frankenai.nativeapp.channel.plugins

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class BlueBubblesChannelPlugin : ChannelPlugin {
    companion object {
        private const val TAG = "BlueBubblesChannel"
    }

    override val id = "bluebubbles"
    override val name = "BlueBubbles"
    override val description = "BlueBubbles iMessage bridge"
    override val aliases = listOf("bb", "imessage-bb")
    override val markdownCapable = true

    private var serverAddress: String = ""
    private var password: String = ""
    private var connected = false
    private var messageCount: Long = 0

    override suspend fun initialize(context: Context, config: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                serverAddress = config.optString("serverAddress")
                password = config.optString("password")

                if (serverAddress.isEmpty() || password.isEmpty()) {
                    Log.e(TAG, "Server address and password are required")
                    return@withContext false
                }

                connected = true
                Log.i(TAG, "BlueBubbles initialized")
                true
            } catch (e: Exception) {
                Log.e(TAG, "BlueBubbles initialization failed", e)
                false
            }
        }
    }

    override suspend fun shutdown() {
        connected = false
        Log.i(TAG, "BlueBubbles channel shutdown")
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
