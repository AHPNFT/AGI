package ai.frankenai.nativeapp.channel

import ai.frankenai.nativeapp.channel.PairingStore
import android.content.Context
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class TelegramBotService : BaseChannelMessageListener("telegram"), PlatformAdapter {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private var lastUpdateId = 0L
    private var pollingJob: Job? = null
    private var pairingStore: PairingStore? = null
    private var botUsername: String = ""

    private val _messageFlow = MutableStateFlow<List<ChannelMessage>>(emptyList())
    override val messageFlow: StateFlow<List<ChannelMessage>> = _messageFlow.asStateFlow()

    override val isConnected: Boolean
        get() = isRunning

    companion object {
        private const val TAG = "TelegramBot"
        private const val POLLING_INTERVAL_MS = 2000L
        private const val POLLING_TIMEOUT_SEC = 30
    }

    override fun startListening() {
        if (isRunning) {
            logInfo("Already running")
            return
        }

        isRunning = true
        pairingStore = PairingStore(context)

        pollingJob = CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
            try {
                loadLastUpdateId()
                getBotInfo()
                while (isRunning) {
                    try {
                        pollUpdates()
                    } catch (e: Exception) {
                        logError("Polling error", e)
                        delay(POLLING_INTERVAL_MS)
                    }
                }
            } catch (e: Exception) {
                logError("Fatal error in polling loop", e)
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
        sendMessagePlatform(chatId = userId, content = text, replyTo = messageId)
    }

    override suspend fun connect(token: String, extra: Map<String, String>): Boolean {
        this.token = token
        startListening()
        return true
    }

    override suspend fun disconnect() {
        stopListening()
    }

    override suspend fun sendPlatformMessage(chatId: String, content: String, replyTo: String?): Boolean {
        return sendMessagePlatform(chatId, content, replyTo)
    }

    private suspend fun sendMessagePlatform(chatId: String, content: String, replyTo: String?): Boolean {
        return try {
            val url = "https://api.telegram.org/bot${token}/sendMessage"
            val json = JSONObject().apply {
                put("chat_id", chatId)
                put("text", content)
                put("parse_mode", "Markdown")
                replyTo?.let { put("reply_to_message_id", it.toLongOrNull()) }
            }

            val request = Request.Builder()
                .url(url)
                .post(json.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val response = client.newCall(request).execute()
            val success = response.isSuccessful
            response.close()
            success
        } catch (e: Exception) {
            logError("Send message error", e)
            false
        }
    }

    override fun getAdapterInfo(): Map<String, String> {
        return mapOf(
            "platform" to platform,
            "username" to botUsername,
            "connected" to isConnected.toString()
        )
    }

    private suspend fun pollUpdates() {
        val url = "https://api.telegram.org/bot${token}/getUpdates" +
                "?offset=${lastUpdateId + 1}" +
                "&timeout=$POLLING_TIMEOUT_SEC" +
                "&allowed_updates=[\"message\"]"

        val request = Request.Builder().url(url).build()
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

        val results = json.optJSONArray("result") ?: return

        for (i in 0 until results.length()) {
            val update = results.getJSONObject(i)
            val updateId = update.getLong("update_id")
            lastUpdateId = updateId
            saveLastUpdateId()

            if (update.has("message")) {
                handleMessage(update.getJSONObject("message"))
            }
        }
    }

    private suspend fun handleMessage(message: JSONObject) {
        val messageId = message.getLong("message_id").toString()
        val chat = message.getJSONObject("chat")
        val userId = chat.getLong("id").toString()
        val userName = chat.optString("username", chat.optString("first_name", "Unknown"))
        val text = message.optString("text", "").trim()
        val isGroup = chat.optString("type") != "private"
        val groupId = if (isGroup) chat.getLong("id").toString() else null

        var finalText = text
        var msgType = MessageType.TEXT
        var audioUrl = ""

        if (message.has("voice")) {
            val voice = message.getJSONObject("voice")
            val fileId = voice.optString("file_id", "")
            if (fileId.isNotEmpty()) {
                audioUrl = fileId
                finalText = "[语音消息]"
                msgType = MessageType.AUDIO
                logInfo("Received voice message from $userName ($userId): fileId=$fileId")
            }
        } else if (message.has("audio")) {
            val audio = message.getJSONObject("audio")
            val fileId = audio.optString("file_id", "")
            if (fileId.isNotEmpty()) {
                audioUrl = fileId
                finalText = if (text.isNotEmpty()) "[音频] $text" else "[音频消息]"
                msgType = MessageType.AUDIO
                logInfo("Received audio message from $userName ($userId): fileId=$fileId")
            }
        }

        if (finalText.isEmpty() && msgType == MessageType.TEXT) return

        logInfo("Received from $userName ($userId): $finalText (type=$msgType)")

        val channelMessage = ChannelMessage(
            platform = platform,
            chatId = userId,
            userId = userId,
            userName = userName,
            content = finalText,
            messageType = msgType,
            timestamp = System.currentTimeMillis(),
            isFromUser = true,
            replyTo = null
        )

        val currentMessages = _messageFlow.value.toMutableList()
        currentMessages.add(0, channelMessage)
        _messageFlow.value = currentMessages.take(100)

        val incomingMessage = IncomingMessage(
            platform = platform,
            userId = userId,
            userName = userName,
            content = finalText,
            messageId = messageId,
            isGroup = isGroup,
            groupId = groupId,
            messageType = msgType,
            audioUrl = audioUrl
        )

        onMessageReceived(incomingMessage)

        val store = pairingStore ?: return
        val policyManager = AccessPolicyManager(context)
        val dmPolicy = policyManager.getDmPolicy(platform)

        if (dmPolicy == DmPolicy.PAIRING && !isGroup) {
            handlePairingFlow(store, incomingMessage)
        }
    }

    private suspend fun handlePairingFlow(store: PairingStore, message: IncomingMessage) {
        if (store.isApproved(platform, message.userId)) {
            logInfo("User ${message.userId} is already approved")
            return
        }

        if (store.isRateLimited(platform, message.userId)) {
            logInfo("User ${message.userId} is rate limited")
            return
        }

        val code = store.generateCode(platform, message.userId, message.userName)
        if (code != null) {
            val replyText = buildPairingReply(code)
            sendMessage(message.userId, replyText, message.messageId)
            logInfo("Generated pairing code $code for ${message.userName}")
        } else {
            logInfo("Failed to generate code for ${message.userName} (rate limited or max pending)")
        }
    }

    private fun buildPairingReply(code: String): String {
        return """
            🔐 **配对请求**

            你需要获�?Bot 主人的批准才能使用此服务�?

            你的配对码：
            `$code`

            请将此代码发送给 Bot 主人以获得批准�?
            此代码将�?1 小时后过期�?
        """.trimIndent()
    }

    private suspend fun getBotInfo() {
        try {
            val url = "https://api.telegram.org/bot${token}/getMe"
            val request = Request.Builder().url(url).build()
            val response = client.newCall(request).execute()

            if (response.isSuccessful) {
                val body = response.body?.string() ?: ""
                val json = JSONObject(body)
                if (json.getBoolean("ok")) {
                    val result = json.getJSONObject("result")
                    botUsername = result.optString("username", "")
                    logInfo("Bot info: @$botUsername")
                }
            }
            response.close()
        } catch (e: Exception) {
            logError("Failed to get bot info", e)
        }
    }

    suspend fun downloadVoiceFile(fileId: String): String? {
        return try {
            val fileUrl = "https://api.telegram.org/bot${token}/getFile"
            val request = Request.Builder()
                .url(fileUrl)
                .post(JSONObject().apply { put("file_id", fileId) }.toString()
                    .toRequestBody("application/json".toMediaType()))
                .build()
            val response = client.newCall(request).execute()
            if (!response.isSuccessful) {
                response.close()
                return null
            }
            val body = response.body?.string() ?: ""
            response.close()
            val json = JSONObject(body)
            if (!json.optBoolean("ok", false)) return null
            val filePath = json.getJSONObject("result").optString("file_path", "")
            if (filePath.isEmpty()) return null
            
            val downloadUrl = "https://api.telegram.org/file/bot${token}/$filePath"
            val dlRequest = Request.Builder().url(downloadUrl).build()
            val dlResponse = client.newCall(dlRequest).execute()
            if (!dlResponse.isSuccessful) {
                dlResponse.close()
                return null
            }
            
            val voiceDir = java.io.File(context.filesDir, "voice_messages/telegram")
            if (!voiceDir.exists()) voiceDir.mkdirs()
            val targetFile = java.io.File(voiceDir, "${fileId.take(20)}_${System.currentTimeMillis()}.ogg")
            dlResponse.body?.byteStream()?.use { input ->
                java.io.FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(8192)
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        output.write(buffer, 0, read)
                    }
                }
            }
            dlResponse.close()
            logInfo("Downloaded voice file: ${targetFile.absolutePath}")
            targetFile.absolutePath
        } catch (e: Exception) {
            logError("Failed to download voice file", e)
            null
        }
    }

    private fun loadLastUpdateId() {
        try {
            val file = File(context.filesDir, "telegram_last_update.json")
            if (file.exists()) {
                val json = JSONObject(file.readText())
                lastUpdateId = json.optLong("last_update_id", 0L)
            }
        } catch (e: Exception) {
            logError("Failed to load last update ID", e)
        }
    }

    private fun saveLastUpdateId() {
        try {
            val file = File(context.filesDir, "telegram_last_update.json")
            val json = JSONObject().apply {
                put("last_update_id", lastUpdateId)
            }
            file.writeText(json.toString())
        } catch (e: Exception) {
            logError("Failed to save last update ID", e)
        }
    }
}
