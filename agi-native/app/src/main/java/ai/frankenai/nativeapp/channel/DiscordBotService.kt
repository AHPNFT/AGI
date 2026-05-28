package ai.frankenai.nativeapp.channel

import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class DiscordBotService : BaseChannelMessageListener("discord") {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private var pollingJob: Job? = null
    private var lastMessageId: String = ""

    companion object {
        private const val DISCORD_API = "https://discord.com/api/v10"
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
            val url = "$DISCORD_API/channels/$userId/messages"
            val json = JSONObject().apply {
                put("content", text)
                messageId?.let { put("message_reference", JSONObject().apply {
                    put("message_id", it)
                }) }
            }

            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bot $token")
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
            val url = "$DISCORD_API/users/@me/channels"
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bot $token")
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

            val channels = org.json.JSONArray(body)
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
            var url = "$DISCORD_API/channels/$channelId/messages?limit=10"
            if (lastMessageId.isNotEmpty()) {
                url += "&after=$lastMessageId"
            }

            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bot $token")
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

            val messages = org.json.JSONArray(body)
            for (i in 0 until messages.length()) {
                val message = messages.getJSONObject(i)
                handleMessage(message, channelId)
            }
        } catch (e: Exception) {
            logError("Get messages error", e)
        }
    }

    private suspend fun handleMessage(message: JSONObject, channelId: String) {
        val messageId = message.getString("id")
        if (messageId == lastMessageId) return
        lastMessageId = messageId

        val author = message.getJSONObject("author")
        if (author.optBoolean("bot")) return

        val userId = author.getString("id")
        val userName = author.optString("username", "Unknown")
        val content = message.optString("content", "").trim()

        if (content.isEmpty()) return

        val incomingMessage = IncomingMessage(
            platform = platform,
            userId = userId,
            userName = userName,
            content = content,
            messageId = messageId,
            isGroup = false,
            groupId = channelId
        )

        onMessageReceived(incomingMessage)
    }
}
