package ai.frankenai.nativeapp.channel.plugins

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class TelegramChannelPlugin : ChannelPlugin {
    companion object {
        private const val TAG = "TelegramChannel"
        private const val API_BASE = "https://api.telegram.org/bot"
    }

    override val id = "telegram"
    override val name = "Telegram"
    override val description = "Telegram messaging platform"
    override val aliases = listOf("tg")
    override val markdownCapable = true

    private var botToken: String = ""
    private var connected = false
    private var messageCount: Long = 0
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun initialize(context: Context, config: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                botToken = config.optString("botToken")
                if (botToken.isEmpty()) {
                    Log.e(TAG, "Bot token is required")
                    return@withContext false
                }

                val response = client.newCall(
                    Request.Builder()
                        .url("$API_BASE$botToken/getMe")
                        .build()
                ).execute()

                if (response.isSuccessful) {
                    connected = true
                    Log.i(TAG, "Telegram bot initialized")
                    true
                } else {
                    Log.e(TAG, "Failed to initialize Telegram bot")
                    false
                }
            } catch (e: Exception) {
                Log.e(TAG, "Telegram initialization failed", e)
                false
            }
        }
    }

    override suspend fun shutdown() {
        connected = false
        Log.i(TAG, "Telegram channel shutdown")
    }

    override suspend fun sendMessage(chatId: String, message: String, options: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val parseMode = options.optString("parseMode", "Markdown")
                val url = "$API_BASE$botToken/sendMessage"
                val body = JSONObject().apply {
                    put("chat_id", chatId)
                    put("text", message)
                    put("parse_mode", parseMode)
                }

                val request = Request.Builder()
                    .url(url)
                    .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()!!))
                    .build()

                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    messageCount++
                    true
                } else {
                    Log.e(TAG, "Failed to send message")
                    false
                }
            } catch (e: Exception) {
                Log.e(TAG, "Send message failed", e)
                false
            }
        }
    }

    override suspend fun sendTyping(chatId: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val url = "$API_BASE$botToken/sendChatAction"
                val body = JSONObject().apply {
                    put("chat_id", chatId)
                    put("action", "typing")
                }

                val request = Request.Builder()
                    .url(url)
                    .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()!!))
                    .build()

                val response = client.newCall(request).execute()
                response.isSuccessful
            } catch (e: Exception) {
                Log.e(TAG, "Send typing failed", e)
                false
            }
        }
    }

    override fun getChannelStatus(): ChannelStatus {
        return ChannelStatus(
            connected = connected,
            status = if (connected) "connected" else "disconnected",
            messageCount = messageCount
        )
    }
}
