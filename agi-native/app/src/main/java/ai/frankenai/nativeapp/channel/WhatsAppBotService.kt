package ai.frankenai.nativeapp.channel

import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class WhatsAppBotService : BaseChannelMessageListener("whatsapp") {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private var pollingJob: Job? = null
    private var lastMessageId: String = ""

    companion object {
        private const val WHATSAPP_API = "https://graph.facebook.com/v18.0"
        private const val POLLING_INTERVAL_MS = 3000L
    }

    override fun startListening() {
        if (isRunning) return
        isRunning = true

        pollingJob = CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            try {
                while (isRunning) {
                    pollMessages()
                    delay(POLLING_INTERVAL_MS)
                }
            } catch (e: Exception) {
                logError("Polling error", e)
                isRunning = false
            }
        }

        logInfo("Started listening")
    }

    override fun stopListening() {
        isRunning = false
        pollingJob?.cancel()
        pollingJob = null
        logInfo("Stopped listening")
    }

    override suspend fun sendMessage(userId: String, text: String, messageId: String?) {
        try {
            val url = "$WHATSAPP_API/$token/messages"
            val json = JSONObject().apply {
                put("messaging_product", "whatsapp")
                put("recipient_type", "individual")
                put("to", userId)
                put("type", "text")
                put("text", JSONObject().apply {
                    put("body", text)
                })
                messageId?.let { put("context", JSONObject().apply {
                    put("message_id", it)
                }) }
            }

            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .post(json.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                logInfo("Message sent to $userId")
            } else {
                logError("Failed to send message: ${response.code}")
            }
            response.close()
        } catch (e: Exception) {
            logError("Send message error", e)
        }
    }

    private suspend fun pollMessages() {
        try {
            val url = "$WHATSAPP_API/$token/messages?limit=10"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .build()

            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                response.close()
                return
            }

            val body = response.body?.string() ?: run {
                response.close()
                return
            }
            response.close()

            val json = JSONObject(body)
            val messages = json.optJSONArray("data") ?: return

            for (i in 0 until messages.length()) {
                val message = messages.getJSONObject(i)
                handleMessage(message)
            }
        } catch (e: Exception) {
            logError("Poll error", e)
        }
    }

    private suspend fun handleMessage(message: JSONObject) {
        val messageId = message.optString("id", "")
        if (messageId == lastMessageId) return
        lastMessageId = messageId

        val from = message.optString("from", "")
        val textObj = message.optJSONObject("text")
        val content = textObj?.optString("body", "")?.trim() ?: return

        if (content.isEmpty()) return

        val incomingMessage = IncomingMessage(
            platform = platform,
            userId = from,
            userName = from,
            content = content,
            messageId = messageId,
            isGroup = false
        )

        onMessageReceived(incomingMessage)
    }
}
