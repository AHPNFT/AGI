package ai.frankenai.desktop.agent.channel

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import kotlinx.serialization.json.*

class TelegramBot(override val config: ChannelConfig) : ChannelBot {

    override val type = ChannelType.TELEGRAM
    private val client = OkHttpClient()
    private val json = Json { ignoreUnknownKeys = true }
    private var running = false
    private var lastUpdateId = 0
    private var pollThread: Thread? = null

    override suspend fun start(onMessage: (ChannelMessage) -> Unit) {
        if (running) return
        running = true
        pollThread = Thread {
            while (running) {
                try {
                    val updates = pollUpdates()
                    for (update in updates) {
                        val msg = update["message"]?.jsonObject ?: continue
                        val chatId = msg["chat"]?.jsonObject?.get("id")?.jsonPrimitive?.content ?: continue
                        val text = msg["text"]?.jsonPrimitive?.content ?: continue
                        val senderId = msg["from"]?.jsonObject?.get("id")?.jsonPrimitive?.content ?: ""
                        val senderName = msg["from"]?.jsonObject?.get("first_name")?.jsonPrimitive?.content ?: "Unknown"

                        onMessage(ChannelMessage(
                            channelId = config.id,
                            chatId = chatId,
                            senderId = senderId,
                            senderName = senderName,
                            text = text
                        ))
                    }
                } catch (e: Exception) {
                    RuntimeLogger.w(TAG, "Telegram poll error: ${e.message}")
                }
                try { Thread.sleep(2000) } catch (_: InterruptedException) { break }
            }
        }
        pollThread?.isDaemon = true
        pollThread?.start()
        RuntimeLogger.i(TAG, "Telegram bot started for ${config.name}")
    }

    override suspend fun stop() {
        running = false
        pollThread?.interrupt()
        pollThread = null
        RuntimeLogger.i(TAG, "Telegram bot stopped")
    }

    override suspend fun sendMessage(chatId: String, text: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val body = buildJsonObject {
                    put("chat_id", chatId)
                    put("text", text)
                    put("parse_mode", "Markdown")
                }
                val request = Request.Builder()
                    .url("https://api.telegram.org/bot${config.token}/sendMessage")
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                val response = client.newCall(request).execute()
                response.isSuccessful
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Telegram send failed: ${e.message}")
                false
            }
        }
    }

    override fun isRunning(): Boolean = running

    private fun pollUpdates(): List<JsonObject> {
        val request = Request.Builder()
            .url("https://api.telegram.org/bot${config.token}/getUpdates?offset=${lastUpdateId + 1}&timeout=5")
            .get()
            .build()
        val response = client.newCall(request).execute()
        if (!response.isSuccessful) return emptyList()
        val body = response.body?.string() ?: return emptyList()
        val root = json.parseToJsonElement(body).jsonObject
        val ok = root["ok"]?.jsonPrimitive?.booleanOrNull ?: false
        if (!ok) return emptyList()
        val results = root["result"]?.jsonArray ?: return emptyList()
        val updates = results.map { it.jsonObject }
        val maxId = updates.maxOfOrNull { it["update_id"]?.jsonPrimitive?.intOrNull ?: 0 }
        if (maxId != null && maxId > lastUpdateId) lastUpdateId = maxId
        return updates
    }

    companion object {
        private const val TAG = "TelegramBot"
    }
}
