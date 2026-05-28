package ai.frankenai.nativeapp.channel.plugins

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class WhatsAppChannelPlugin : ChannelPlugin {
    companion object {
        private const val TAG = "WhatsAppChannel"
        private const val API_BASE = "https://graph.facebook.com/v17.0"
    }

    override val id = "whatsapp"
    override val name = "WhatsApp"
    override val description = "WhatsApp Business messaging platform"
    override val aliases = listOf("wa", "whatsapp-business")
    override val markdownCapable = false

    private var phoneNumberId: String = ""
    private var accessToken: String = ""
    private var connected = false
    private var messageCount: Long = 0
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun initialize(context: Context, config: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                phoneNumberId = config.optString("phoneNumberId")
                accessToken = config.optString("accessToken")

                if (phoneNumberId.isEmpty() || accessToken.isEmpty()) {
                    Log.e(TAG, "Phone number ID and access token are required")
                    return@withContext false
                }

                connected = true
                Log.i(TAG, "WhatsApp Business initialized")
                true
            } catch (e: Exception) {
                Log.e(TAG, "WhatsApp initialization failed", e)
                false
            }
        }
    }

    override suspend fun shutdown() {
        connected = false
        Log.i(TAG, "WhatsApp channel shutdown")
    }

    override suspend fun sendMessage(chatId: String, message: String, options: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val url = "$API_BASE/$phoneNumberId/messages"
                val body = JSONObject().apply {
                    put("messaging_product", "whatsapp")
                    put("recipient_type", "individual")
                    put("to", chatId)
                    put("type", "text")
                    put("text", JSONObject().apply {
                        put("body", message)
                    })
                }

                val request = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $accessToken")
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()

                val response = client.newCall(request).execute()
                if (response.isSuccessful) {
                    messageCount++
                    true
                } else {
                    Log.e(TAG, "Failed to send WhatsApp message")
                    false
                }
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
