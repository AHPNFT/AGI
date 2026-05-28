package ai.frankenai.nativeapp.channel

import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class SignalBotService : BaseChannelMessageListener("signal") {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private var pollingJob: Job? = null
    private var lastTimestamp: Long = 0

    companion object {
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
            val url = "$token/v2/send"
            val json = JSONObject().apply {
                put("message", text)
                put("number", userId)
                messageId?.let { put("quote_timestamp", it.toLongOrNull()) }
            }

            val request = Request.Builder()
                .url(url)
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
            val url = "$token/v2/receive/?timeout=30"
            val request = Request.Builder()
                .url(url)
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
            val envelope = json.optJSONObject("envelope") ?: return
            val timestamp = envelope.optLong("timestamp", 0)

            if (timestamp <= lastTimestamp) return
            lastTimestamp = timestamp

            val source = envelope.optJSONObject("source") ?: return
            val userId = source.optString("number", "")
            val content = envelope.optString("dataMessage", "")?.let {
                JSONObject(it).optString("message", "").trim()
            } ?: return

            if (content.isEmpty() || userId.isEmpty()) return

            val incomingMessage = IncomingMessage(
                platform = platform,
                userId = userId,
                userName = userId,
                content = content,
                messageId = timestamp.toString(),
                isGroup = false
            )

            onMessageReceived(incomingMessage)
        } catch (e: Exception) {
            logError("Poll error", e)
        }
    }
}
