package ai.frankenai.nativeapp.channel.plugins

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

class SignalChannelPlugin : ChannelPlugin {
    companion object {
        private const val TAG = "SignalChannel"
        private const val SIGNAL_CLI_REST_API = "http://localhost:8080"
    }

    override val id = "signal"
    override val name = "Signal"
    override val description = "Signal messaging platform"
    override val aliases = listOf("sg")
    override val markdownCapable = false

    private var signalNumber: String = ""
    private var connected = false
    private var messageCount: Long = 0

    override suspend fun initialize(context: Context, config: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                signalNumber = config.optString("signalNumber")
                if (signalNumber.isEmpty()) {
                    Log.e(TAG, "Signal number is required")
                    return@withContext false
                }

                connected = true
                Log.i(TAG, "Signal initialized")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Signal initialization failed", e)
                false
            }
        }
    }

    override suspend fun shutdown() {
        connected = false
        Log.i(TAG, "Signal channel shutdown")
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
