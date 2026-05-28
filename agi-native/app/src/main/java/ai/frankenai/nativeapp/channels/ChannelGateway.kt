package ai.frankenai.nativeapp.channels

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 多通道网关系统 �?学习 OpenClaw �?25+ 通道架构
 * 
 * 功能�?
 * 1. Telegram Bot 通道
 * 2. Discord Bot 通道
 * 3. 统一消息接口
 * 4. 通道配置管理
 * 5. 消息路由
 */
object ChannelGateway {
    private const val TAG = "ChannelGateway"
    private const val CHANNELS_DIR = "gateway_channels"
    private const val CONFIG_FILE = "channels_config.json"

    // 通道接口
    interface Channel {
        val id: String
        val name: String
        val enabled: Boolean
        suspend fun start(context: Context)
        suspend fun stop()
        suspend fun sendMessage(chatId: String, message: String): Boolean
        suspend fun sendTyping(chatId: String)
        fun onMessageReceived(callback: (ChannelMessage) -> Unit)
    }

    data class ChannelMessage(
        val channelId: String,
        val chatId: String,
        val userId: String,
        val userName: String,
        val content: String,
        val timestamp: Long,
        val attachments: List<String> = emptyList()
    )

    data class ChannelConfig(
        val id: String,
        val name: String,
        val enabled: Boolean,
        val token: String,
        val settings: Map<String, String> = emptyMap()
    )

    // 注册的通道
    private val channels = mutableMapOf<String, Channel>()
    private val messageCallbacks = mutableListOf<(ChannelMessage) -> Unit>()
    internal val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /**
     * 注册通道
     */
    fun registerChannel(channel: Channel) {
        channels[channel.id] = channel
        Log.d(TAG, "Registered channel: ${channel.name}")
    }

    /**
     * 启动所有启用的通道
     */
    suspend fun startAllChannels(context: Context) {
        val configs = loadChannelConfigs(context)
        configs.forEach { config ->
            if (config.enabled) {
                val channel = channels[config.id]
                channel?.start(context)
            }
        }
    }

    /**
     * 停止所有通道
     */
    suspend fun stopAllChannels() {
        channels.values.forEach { it.stop() }
    }

    /**
     * 发送消息到指定通道
     */
    suspend fun sendMessage(channelId: String, chatId: String, message: String): Boolean {
        val channel = channels[channelId] ?: return false
        return channel.sendMessage(chatId, message)
    }

    /**
     * 广播消息到所有通道
     */
    suspend fun broadcastMessage(message: String) {
        channels.values.filter { it.enabled }.forEach { channel ->
            // 广播到所有活跃会�?
        }
    }

    /**
     * 注册消息回调
     */
    fun onMessage(callback: (ChannelMessage) -> Unit) {
        messageCallbacks.add(callback)
    }

    /**
     * 分发收到的消�?
     */
    private fun dispatchMessage(message: ChannelMessage) {
        messageCallbacks.forEach { it(message) }
    }

    /**
     * 加载通道配置
     */
    private fun loadChannelConfigs(context: Context): List<ChannelConfig> {
        return try {
            val configFile = File(context.filesDir, "$CHANNELS_DIR/$CONFIG_FILE")
            if (!configFile.exists()) return createDefaultConfigs(context)

            val json = JSONObject(configFile.readText())
            val channelsArray = json.getJSONArray("channels")
            List(channelsArray.length()) { i ->
                val ch = channelsArray.getJSONObject(i)
                ChannelConfig(
                    id = ch.getString("id"),
                    name = ch.getString("name"),
                    enabled = ch.getBoolean("enabled"),
                    token = ch.getString("token"),
                    settings = ch.optJSONObject("settings")?.let { settingsObj ->
                        settingsObj.keys().asSequence().associateWith { key -> settingsObj.getString(key) }.toMap()
                    } ?: emptyMap()
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load channel configs", e)
            emptyList()
        }
    }

    private fun createDefaultConfigs(context: Context): List<ChannelConfig> {
        val defaultConfigs = listOf(
            ChannelConfig(
                id = "telegram",
                name = "Telegram",
                enabled = false,
                token = "",
                settings = mapOf(
                    "webhook_url" to "",
                    "polling_interval" to "1000"
                )
            ),
            ChannelConfig(
                id = "discord",
                name = "Discord",
                enabled = false,
                token = "",
                settings = mapOf(
                    "gateway_url" to "wss://gateway.discord.gg",
                    "intents" to "513"
                )
            ),
            ChannelConfig(
                id = "whatsapp",
                name = "WhatsApp",
                enabled = false,
                token = "",
                settings = mapOf(
                    "phone_number_id" to "",
                    "verify_token" to ""
                )
            ),
            ChannelConfig(
                id = "signal",
                name = "Signal",
                enabled = false,
                token = "",
                settings = mapOf(
                    "signal_cli_path" to "/usr/bin/signal-cli"
                )
            )
        )

        saveChannelConfigs(context, defaultConfigs)
        return defaultConfigs
    }

    private fun saveChannelConfigs(context: Context, configs: List<ChannelConfig>) {
        try {
            val configDir = File(context.filesDir, CHANNELS_DIR)
            if (!configDir.exists()) configDir.mkdirs()

            val configFile = File(configDir, CONFIG_FILE)
            val json = JSONObject().apply {
                val channelsArray = JSONArray()
                configs.forEach { config ->
                    channelsArray.put(JSONObject().apply {
                        put("id", config.id)
                        put("name", config.name)
                        put("enabled", config.enabled)
                        put("token", config.token)
                        put("settings", JSONObject(config.settings))
                    })
                }
                put("channels", channelsArray)
            }
            configFile.writeText(json.toString(2))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save channel configs", e)
        }
    }

    /**
     * 获取通道状�?
     */
    fun getChannelStatus(): Map<String, String> {
        return channels.mapValues { (_, channel) ->
            if (channel.enabled) "active" else "inactive"
        }
    }
}

/**
 * Telegram Bot 通道实现
 */
class TelegramChannel(
    private val config: ChannelGateway.ChannelConfig,
    private val httpClient: OkHttpClient = ChannelGateway.client
) : ChannelGateway.Channel {
    private val baseUrl = "https://api.telegram.org/bot${config.token}"
    private var polling = false
    private var lastUpdateId = 0
    private var messageCallback: ((ChannelGateway.ChannelMessage) -> Unit)? = null

    override val id = "telegram"
    override val name = "Telegram"
    override var enabled = config.enabled

    override suspend fun start(context: Context) {
        polling = true
        Log.i(TAG, "Telegram channel started")
        
        // 开始轮询消�?
        while (polling) {
            try {
                val updates = getUpdates()
                updates.forEach { update ->
                    val message = parseUpdate(update)
                    if (message != null) {
                        messageCallback?.invoke(message)
                    }
                    lastUpdateId = maxOf(lastUpdateId, update.getInt("update_id") + 1)
                }
                kotlinx.coroutines.delay(1000)
            } catch (e: Exception) {
                Log.e(TAG, "Telegram polling error", e)
                kotlinx.coroutines.delay(5000)
            }
        }
    }

    override suspend fun stop() {
        polling = false
        Log.i(TAG, "Telegram channel stopped")
    }

    override suspend fun sendMessage(chatId: String, message: String): Boolean {
        return try {
            val url = "$baseUrl/sendMessage"
            val body = JSONObject().apply {
                put("chat_id", chatId)
                put("text", message)
                put("parse_mode", "Markdown")
            }.toString()

            val request = Request.Builder()
                .url(url)
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()

            val response = httpClient.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send Telegram message", e)
            false
        }
    }

    override suspend fun sendTyping(chatId: String) {
        try {
            val url = "$baseUrl/sendChatAction"
            val body = JSONObject().apply {
                put("chat_id", chatId)
                put("action", "typing")
            }.toString()

            val request = Request.Builder()
                .url(url)
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()

            httpClient.newCall(request).execute()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send typing action", e)
        }
    }

    override fun onMessageReceived(callback: (ChannelGateway.ChannelMessage) -> Unit) {
        messageCallback = callback
    }

    private suspend fun getUpdates(): List<JSONObject> {
        val url = "$baseUrl/getUpdates?offset=$lastUpdateId&timeout=30"
        val request = Request.Builder().url(url).build()
        
        return try {
            val response = httpClient.newCall(request).execute()
            if (response.isSuccessful) {
                val json = JSONObject(response.body?.string() ?: "")
                val result = json.getJSONArray("result")
                List(result.length()) { i -> result.getJSONObject(i) }
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun parseUpdate(update: JSONObject): ChannelGateway.ChannelMessage? {
        return try {
            val message = update.getJSONObject("message")
            val chat = message.getJSONObject("chat")
            val from = message.getJSONObject("from")

            ChannelGateway.ChannelMessage(
                channelId = id,
                chatId = chat.getString("id").toString(),
                userId = from.getString("id").toString(),
                userName = from.optString("username", from.optString("first_name")),
                content = message.getString("text"),
                timestamp = message.getLong("date") * 1000
            )
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        private const val TAG = "TelegramChannel"
    }
}

/**
 * Discord Bot 通道实现
 */
class DiscordChannel(
    private val config: ChannelGateway.ChannelConfig,
    private val httpClient: OkHttpClient = ChannelGateway.client
) : ChannelGateway.Channel {
    private val baseUrl = "https://discord.com/api/v10"
    private var messageCallback: ((ChannelGateway.ChannelMessage) -> Unit)? = null

    override val id = "discord"
    override val name = "Discord"
    override var enabled = config.enabled

    override suspend fun start(context: Context) {
        Log.i(TAG, "Discord channel started")
        // 实际实现需�?WebSocket 连接�?Discord Gateway
    }

    override suspend fun stop() {
        Log.i(TAG, "Discord channel stopped")
    }

    override suspend fun sendMessage(chatId: String, message: String): Boolean {
        return try {
            val url = "$baseUrl/channels/$chatId/messages"
            val body = JSONObject().apply {
                put("content", message)
            }.toString()

            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bot ${config.token}")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()

            val response = httpClient.newCall(request).execute()
            response.isSuccessful
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send Discord message", e)
            false
        }
    }

    override suspend fun sendTyping(chatId: String) {
        try {
            val url = "$baseUrl/channels/$chatId/typing"
            val request = Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bot ${config.token}")
                .post("".toRequestBody())
                .build()

            httpClient.newCall(request).execute()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send typing", e)
        }
    }

    override fun onMessageReceived(callback: (ChannelGateway.ChannelMessage) -> Unit) {
        messageCallback = callback
    }

    companion object {
        private const val TAG = "DiscordChannel"
    }
}
