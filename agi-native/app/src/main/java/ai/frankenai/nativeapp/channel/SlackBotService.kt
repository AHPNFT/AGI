package ai.frankenai.nativeapp.channel

import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class SlackBotService : BaseChannelMessageListener("slack") {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private var pollingJob: Job? = null
    private var latestTs: String = ""

    companion object {
        private const val SLACK_API = "https://slack.com/api"
        private const val POLLING_INTERVAL_MS = 3000L
    }

    override fun startListening() {
        if (isRunning) return
        isRunning = true

        pollingJob = CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            try {
                while (isRunning) {
                    pollEvents()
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
            val url = "$SLACK_API/chat.postMessage"
            val json = JSONObject().apply {
                put("channel", userId)
                put("text", text)
                messageId?.let { put("thread_ts", it) }
            }

            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json; charset=utf-8")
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

    private suspend fun pollEvents() {
        try {
            var url = "$SLACK_API/conversations.list?types=im"
            if (latestTs.isNotEmpty()) {
                url += "&latest=$latestTs"
            }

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
            if (!json.getBoolean("ok")) return

            val channels = json.optJSONArray("channels") ?: return
            for (i in 0 until channels.length()) {
                val channel = channels.getJSONObject(i)
                val channelId = channel.getString("id")
                getChannelMessages(channelId)
            }
        } catch (e: Exception) {
            logError("Poll error", e)
        }
    }

    private suspend fun getChannelMessages(channelId: String) {
        try {
            var url = "$SLACK_API/conversations.history?channel=$channelId&limit=10"
            if (latestTs.isNotEmpty()) {
                url += "&oldest=$latestTs"
            }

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
            if (!json.getBoolean("ok")) return

            val messages = json.optJSONArray("messages") ?: return
            for (i in 0 until messages.length()) {
                val message = messages.getJSONObject(i)
                handleMessage(message, channelId)
            }
        } catch (e: Exception) {
            logError("Get messages error", e)
        }
    }

    private suspend fun handleMessage(message: JSONObject, channelId: String) {
        val ts = message.optString("ts", "")
        if (ts <= latestTs) return
        latestTs = ts

        val userId = message.optString("user", "")
        if (userId.isEmpty()) return

        val text = message.optString("text", "").trim()
        if (text.isEmpty()) return

        val incomingMessage = IncomingMessage(
            platform = platform,
            userId = userId,
            userName = userId,
            content = text,
            messageId = ts,
            isGroup = false,
            groupId = channelId
        )

        onMessageReceived(incomingMessage)
    }
}
