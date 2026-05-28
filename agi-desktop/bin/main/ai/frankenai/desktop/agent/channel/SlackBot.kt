package ai.frankenai.desktop.agent.channel

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import kotlinx.serialization.json.*

class SlackBot(override val config: ChannelConfig) : ChannelBot {

    override val type = ChannelType.SLACK
    private val client = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }
    private var running = false

    override suspend fun start(onMessage: (ChannelMessage) -> Unit) {
        running = true
        RuntimeLogger.i(TAG, "Slack bot started for ${config.name} (webhook mode)")
    }

    override suspend fun stop() {
        running = false
        RuntimeLogger.i(TAG, "Slack bot stopped")
    }

    override suspend fun sendMessage(chatId: String, text: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val webhookUrl = config.webhookUrl
                if (webhookUrl.isEmpty()) {
                    RuntimeLogger.w(TAG, "Slack: No webhook URL configured")
                    return@withContext false
                }
                val body = buildJsonObject {
                    put("text", text)
                }
                val request = Request.Builder()
                    .url(webhookUrl)
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                val response = client.newCall(request).execute()
                response.isSuccessful
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Slack send failed: ${e.message}")
                false
            }
        }
    }

    override fun isRunning(): Boolean = running

    companion object {
        private const val TAG = "SlackBot"
    }
}
