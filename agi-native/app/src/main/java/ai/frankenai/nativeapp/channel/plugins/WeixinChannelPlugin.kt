package ai.frankenai.nativeapp.channel.plugins

import android.content.Context
import android.util.Log
import ai.frankenai.nativeapp.util.RuntimeLogger
import ai.frankenai.nativeapp.channel.MessageType
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class WeixinChannelPlugin : ChannelPlugin {
    override val id = "weixin"
    override val name = "微信"
    override val description = "微信通道 - 通过腾讯 iLink 平台连接微信"
    override val aliases = listOf("wechat", "weixin", "微信")
    override val markdownCapable = false

    private val TAG = "WeixinChannelPlugin"
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val JSON = "application/json; charset=utf-8".toMediaType()

    private var botToken: String? = null
    private var ilinkBotId: String? = null
    private var baseUrl: String = DEFAULT_BASE_URL
    private var isConnected = false
    private var messageCount: Long = 0
    private var pollJob: Job? = null
    private var scope: CoroutineScope? = null
    private var messageListener: ((String, String, MessageType, String) -> Unit)? = null
    private val contextTokens = mutableMapOf<String, String>()

    companion object {
        const val DEFAULT_BASE_URL = "https://ilinkai.weixin.qq.com"
        const val DEFAULT_BOT_TYPE = "3"
    }

    fun setMessageListener(listener: (String, String, MessageType, String) -> Unit) {
        messageListener = listener
    }

    override suspend fun initialize(context: Context, config: JSONObject): Boolean {
        return try {
            RuntimeLogger.i(TAG, "[微信通道] 开始初始化")
            RuntimeLogger.d(TAG, "[微信通道] config keys: ${config.keys().asSequence().toList()}")
            
            botToken = config.optString("botToken", "")
            ilinkBotId = config.optString("ilinkBotId", "")
            baseUrl = config.optString("baseUrl", DEFAULT_BASE_URL)

            RuntimeLogger.d(TAG, "[微信通道] botToken=${if (botToken!!.isNotEmpty()) "***" else "(�?"}")
            RuntimeLogger.d(TAG, "[微信通道] ilinkBotId=${if (ilinkBotId!!.isNotEmpty()) ilinkBotId else "(�?"}")
            RuntimeLogger.d(TAG, "[微信通道] baseUrl=$baseUrl")

            if (!baseUrl.endsWith("/")) {
                baseUrl += "/"
            }

            if (botToken!!.isNotEmpty() && ilinkBotId!!.isNotEmpty()) {
                RuntimeLogger.i(TAG, "[微信通道] 使用已有凭证，直接连�?)
                isConnected = true
                startMessagePoll()
                true
            } else {
                RuntimeLogger.i(TAG, "[微信通道] 无凭证，等待扫码配对")
                false
            }
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[微信通道] 初始化失�? ${e.message}", e)
            false
        }
    }

    override suspend fun shutdown() {
        RuntimeLogger.i(TAG, "[微信通道] 关闭通道")
        pollJob?.cancel()
        isConnected = false
    }

    suspend fun startQrLogin(context: Context, force: Boolean = false): QrLoginResult {
        return withContext(Dispatchers.IO) {
            try {
                Log.d(TAG, "[扫码登录] ===== 开始获取二维码 =====")
                Log.d(TAG, "[扫码登录] baseUrl=$baseUrl")
                Log.d(TAG, "[扫码登录] force=$force")
                
                val botType = DEFAULT_BOT_TYPE
                val url = if (baseUrl.endsWith("/")) {
                    "${baseUrl}ilink/bot/get_bot_qrcode?bot_type=$botType"
                } else {
                    "${baseUrl}/ilink/bot/get_bot_qrcode?bot_type=$botType"
                }
                
                Log.d(TAG, "[扫码登录] 请求URL: $url")
                
                val request = Request.Builder()
                    .url(url)
                    .get()
                    .addHeader("User-Agent", "OpenClaw/2026.3.0")
                    .addHeader("Accept", "application/json")
                    .build()

                Log.d(TAG, "[扫码登录] 发送请�?..")
                val response = client.newCall(request).execute()
                
                Log.d(TAG, "[扫码登录] HTTP状态码: ${response.code}")
                Log.d(TAG, "[扫码登录] 响应�? ${response.headers}")
                
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string() ?: ""
                    Log.e(TAG, "[扫码登录] 错误响应�? $errorBody")
                    return@withContext QrLoginResult(
                        success = false,
                        message = "获取二维码失�? HTTP ${response.code} - $errorBody"
                    )
                }

                val body = response.body?.string() ?: ""
                Log.d(TAG, "[扫码登录] 响应体长�? ${body.length}")
                Log.d(TAG, "[扫码登录] 响应�? $body")
                
                if (body.isEmpty()) {
                    return@withContext QrLoginResult(
                        success = false,
                        message = "服务器返回空响应"
                    )
                }
                
                val json = JSONObject(body)
                Log.d(TAG, "[扫码登录] JSON keys: ${json.keys().asSequence().toList()}")
                
                val qrcode = json.optString("qrcode", "")
                val qrcodeUrl = json.optString("qrcode_img_content", "")
                
                Log.d(TAG, "[扫码登录] qrcode长度=${qrcode.length}, qrcodeUrl长度=${qrcodeUrl.length}")
                Log.d(TAG, "[扫码登录] qrcode=$qrcode")
                Log.d(TAG, "[扫码登录] qrcodeUrl=$qrcodeUrl")
                
                if (qrcode.isEmpty() && qrcodeUrl.isEmpty()) {
                    return@withContext QrLoginResult(
                        success = false,
                        message = "服务器未返回二维码数�? $body"
                    )
                }
                
                Log.d(TAG, "[扫码登录] ===== 获取二维码成�?=====")
                QrLoginResult(
                    success = true,
                    message = "请使用微信扫描二维码",
                    qrcode = qrcode,
                    qrcodeUrl = qrcodeUrl
                )
            } catch (e: java.net.UnknownHostException) {
                Log.e(TAG, "[扫码登录] DNS解析失败: ${e.message}", e)
                QrLoginResult(success = false, message = "网络错误: 无法解析域名，请检查网络连�?)
            } catch (e: java.net.SocketTimeoutException) {
                Log.e(TAG, "[扫码登录] 超时: ${e.message}", e)
                QrLoginResult(success = false, message = "请求超时: 服务器响应太慢，请重�?)
            } catch (e: java.net.ConnectException) {
                Log.e(TAG, "[扫码登录] 连接失败: ${e.message}", e)
                QrLoginResult(success = false, message = "连接失败: ${e.message ?: "无法连接服务�?}")
            } catch (e: javax.net.ssl.SSLException) {
                Log.e(TAG, "[扫码登录] SSL错误: ${e.message}", e)
                QrLoginResult(success = false, message = "SSL证书错误: ${e.message ?: "证书验证失败"}")
            } catch (e: IOException) {
                Log.e(TAG, "[扫码登录] IO异常: ${e.message}", e)
                QrLoginResult(success = false, message = "网络异常: ${e.message ?: "请检查网络连�?}")
            } catch (e: Exception) {
                Log.e(TAG, "[扫码登录] 未知异常: ${e.javaClass.name} - ${e.message}", e)
                e.printStackTrace()
                QrLoginResult(success = false, message = "错误: ${e.javaClass.simpleName} - ${e.message ?: "未知错误"}")
            }
        }
    }

    suspend fun pollQrStatus(qrcode: String): QrStatusResult {
        return withContext(Dispatchers.IO) {
            try {
                RuntimeLogger.d(TAG, "[轮询状态] ===== 开始轮�?=====")
                RuntimeLogger.d(TAG, "[轮询状态] qrcode=${qrcode.take(20)}...")
                
                val url = if (baseUrl.endsWith("/")) {
                    "${baseUrl}ilink/bot/get_qrcode_status?qrcode=$qrcode"
                } else {
                    "${baseUrl}/ilink/bot/get_qrcode_status?qrcode=$qrcode"
                }
                RuntimeLogger.d(TAG, "[轮询状态] 请求URL: $url")
                
                val request = Request.Builder()
                    .url(url)
                    .header("iLink-App-ClientVersion", "1")
                    .get()
                    .build()

                RuntimeLogger.d(TAG, "[轮询状态] 发送请�?..")
                client.newCall(request).execute().use { response ->
                    RuntimeLogger.d(TAG, "[轮询状态] HTTP状态码: ${response.code}")
                    
                    if (!response.isSuccessful) {
                        val errorBody = response.body?.string() ?: ""
                        RuntimeLogger.e(TAG, "[轮询状态] 错误响应: $errorBody")
                        return@withContext QrStatusResult(
                            status = "error",
                            message = "轮询状态失�? HTTP ${response.code} - $errorBody"
                        )
                    }

                    val body = response.body?.string() ?: ""
                    RuntimeLogger.d(TAG, "[轮询状态] 响应�? $body")
                    
                    val json = JSONObject(body)
                    val status = json.optString("status", "wait")
                    RuntimeLogger.i(TAG, "[轮询状态] status=$status")
                    
                    when (status) {
                        "wait" -> QrStatusResult(status = "wait", message = "等待扫码")
                        "scaned" -> QrStatusResult(status = "scaned", message = "已扫码，请在微信中确�?)
                        "confirmed" -> {
                            val token = json.optString("bot_token", "")
                            val botId = json.optString("ilink_bot_id", "")
                            val userId = json.optString("ilink_user_id", "")
                            val returnedBaseUrl = json.optString("baseurl", DEFAULT_BASE_URL)
                            
                            RuntimeLogger.i(TAG, "[轮询状态] 登录确认! botId=$botId, userId=$userId")
                            
                            botToken = token
                            ilinkBotId = botId
                            baseUrl = if (returnedBaseUrl.endsWith("/")) returnedBaseUrl else "$returnedBaseUrl/"
                            isConnected = true
                            
                            startMessagePoll()
                            
                            RuntimeLogger.i(TAG, "[轮询状态] ===== 连接成功 =====")
                            QrStatusResult(
                                status = "confirmed",
                                message = "连接成功",
                                botToken = token,
                                ilinkBotId = botId,
                                userId = userId,
                                baseUrl = baseUrl
                            )
                        }
                        "expired" -> QrStatusResult(status = "expired", message = "二维码已过期")
                        else -> QrStatusResult(status = status, message = "未知状�? $status")
                    }
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[轮询状态] 失败: ${e.message}", e)
                QrStatusResult(status = "error", message = "轮询失败: ${e.message}")
            }
        }
    }

    private fun startMessagePoll() {
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        pollJob = scope?.launch {
            var getUpdatesBuf = ""
            RuntimeLogger.i(TAG, "[消息轮询] 开始轮询消�?)
            
            while (isActive && isConnected) {
                try {
                    val result = pollMessages(getUpdatesBuf)
                    if (result.success) {
                        getUpdatesBuf = result.newBuf
                        
                        if (result.messages.isNotEmpty()) {
                            RuntimeLogger.i(TAG, "[消息轮询] 收到 ${result.messages.size} 条消�?)
                        }
                        
                        for (msg in result.messages) {
                            messageCount++
                            val fromUserId = msg.optString("from_user_id", "")
                            val contextToken = msg.optString("context_token", "")
                            
                            if (fromUserId.isNotEmpty() && contextToken.isNotEmpty()) {
                                contextTokens[fromUserId] = contextToken
                                RuntimeLogger.d(TAG, "[收到消息] 保存context_token: user=$fromUserId token=${contextToken.take(20)}...")
                            }
                            
                            if (fromUserId.isNotEmpty()) {
                                val extracted = extractMessageContent(msg)
                                if (extracted.first != MessageType.TEXT || extracted.second.isNotEmpty()) {
                                    RuntimeLogger.i(TAG, "[收到消息] from=$fromUserId type=${extracted.first} content=${extracted.second.take(50)}")
                                    messageListener?.invoke(fromUserId, extracted.second, extracted.first, extracted.third)
                                }
                            }
                        }
                    } else {
                        RuntimeLogger.d(TAG, "[消息轮询] 轮询失败，buf=$getUpdatesBuf")
                    }
                } catch (e: Exception) {
                    RuntimeLogger.e(TAG, "[消息轮询] 异常: ${e.message}", e)
                }
                
                delay(5000)
            }
            RuntimeLogger.i(TAG, "[消息轮询] 轮询结束")
        }
    }

    private suspend fun pollMessages(buf: String): PollMessagesResult {
        return try {
            val url = if (baseUrl.endsWith("/")) {
                "${baseUrl}ilink/bot/getupdates"
            } else {
                "${baseUrl}/ilink/bot/getupdates"
            }
            val requestBody = JSONObject().apply {
                put("get_updates_buf", buf)
            }.toString()

            RuntimeLogger.d(TAG, "[轮询消息] 请求URL: $url")
            RuntimeLogger.d(TAG, "[轮询消息] 请求�? $requestBody")

            val request = Request.Builder()
                .url(url)
                .post(requestBody.toRequestBody(JSON))
                .header("Authorization", "Bearer $botToken")
                .header("AuthorizationType", "ilink_bot_token")
                .build()

            client.newCall(request).execute().use { response ->
                RuntimeLogger.d(TAG, "[轮询消息] HTTP状态码: ${response.code}")
                
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string() ?: ""
                    RuntimeLogger.e(TAG, "[轮询消息] 错误响应: $errorBody")
                    return PollMessagesResult(success = false, newBuf = buf)
                }

                val body = response.body?.string() ?: ""
                RuntimeLogger.d(TAG, "[轮询消息] 响应�? $body")
                
                val json = JSONObject(body)
                
                val newBuf = json.optString("get_updates_buf", buf)
                val msgs = json.optJSONArray("msgs") ?: JSONArray()
                
                RuntimeLogger.d(TAG, "[轮询消息] 消息数量: ${msgs.length()}, newBuf=$newBuf")
                
                val messages = mutableListOf<JSONObject>()
                for (i in 0 until msgs.length()) {
                    messages.add(msgs.getJSONObject(i))
                }

                PollMessagesResult(success = true, newBuf = newBuf, messages = messages)
            }
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[轮询消息] 失败: ${e.message}", e)
            PollMessagesResult(success = false, newBuf = buf)
        }
    }

    private fun extractMessageContent(msg: JSONObject): Triple<MessageType, String, String> {
        val itemList = msg.optJSONArray("item_list") ?: return Triple(MessageType.TEXT, "", "")
        
        for (i in 0 until itemList.length()) {
            val item = itemList.getJSONObject(i)
            val type = item.optInt("type", 0)
            
            if (type == 1) {
                val textItem = item.optJSONObject("text_item")
                val text = textItem?.optString("text", "") ?: ""
                return Triple(MessageType.TEXT, text, "")
            }
            
            if (type == 3) {
                val voiceItem = item.optJSONObject("voice_item")
                val voiceUrl = voiceItem?.optString("voice_url", "") ?: ""
                val voiceData = voiceItem?.optString("voice_data", "") ?: ""
                val voiceLength = voiceItem?.optInt("voice_length", 0) ?: 0
                val audioUrl = if (voiceUrl.isNotEmpty()) voiceUrl else voiceData
                RuntimeLogger.i(TAG, "[语音消息] voiceUrl=$voiceUrl voiceData=${voiceData.take(30)} length=$voiceLength")
                return Triple(MessageType.AUDIO, "[语音消息]", audioUrl)
            }

            if (type == 2) {
                val imageItem = item.optJSONObject("image_item")
                val imageUrl = imageItem?.optString("image_url", "") ?: ""
                if (imageUrl.isNotEmpty()) {
                    return Triple(MessageType.PHOTO, "[图片]", imageUrl)
                }
            }
        }
        
        return Triple(MessageType.TEXT, "", "")
    }

    override suspend fun sendMessage(chatId: String, message: String, options: JSONObject): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                if (botToken.isNullOrEmpty()) {
                    Log.e(TAG, "[发送消息] 未登�?)
                    return@withContext false
                }

                val url = if (baseUrl.endsWith("/")) {
                    "${baseUrl}ilink/bot/sendmessage"
                } else {
                    "${baseUrl}/ilink/bot/sendmessage"
                }
                
                val contextToken = contextTokens[chatId]
                val clientId = "frankenAI-android-${java.util.UUID.randomUUID()}"
                val msgObj = JSONObject().apply {
                    put("from_user_id", "")
                    put("to_user_id", chatId)
                    put("client_id", clientId)
                    put("message_type", 2)
                    put("message_state", 2)
                    put("item_list", JSONArray().apply {
                        put(JSONObject().apply {
                            put("type", 1)
                            put("text_item", JSONObject().apply {
                                put("text", message)
                            })
                        })
                    })
                    if (!contextToken.isNullOrEmpty()) {
                        put("context_token", contextToken)
                        Log.d(TAG, "[发送消息] 携带context_token: ${contextToken.take(20)}...")
                    } else {
                        Log.w(TAG, "[发送消息] 无context_token for $chatId")
                    }
                }
                
                val requestBody = JSONObject().apply {
                    put("msg", msgObj)
                }.toString()

                Log.d(TAG, "[发送消息] to=$chatId url=$url")
                Log.d(TAG, "[发送消息] 请求�? $requestBody")

                val request = Request.Builder()
                    .url(url)
                    .post(requestBody.toRequestBody(JSON))
                    .header("Authorization", "Bearer $botToken")
                    .header("AuthorizationType", "ilink_bot_token")
                    .build()

                client.newCall(request).execute().use { response ->
                    Log.d(TAG, "[发送消息] HTTP状态码: ${response.code}")
                    val responseBody = response.body?.string() ?: ""
                    Log.d(TAG, "[发送消息] 响应�? $responseBody")
                    val success = response.isSuccessful
                    Log.d(TAG, "[发送消息] to=$chatId success=$success")
                    success
                }
            } catch (e: Exception) {
                Log.e(TAG, "[发送消息] 失败: ${e.message}", e)
                false
            }
        }
    }

    override suspend fun sendTyping(chatId: String): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                if (botToken.isNullOrEmpty()) return@withContext false

                val url = if (baseUrl.endsWith("/")) {
                    "${baseUrl}ilink/bot/sendtyping"
                } else {
                    "${baseUrl}/ilink/bot/sendtyping"
                }
                val requestBody = JSONObject().apply {
                    put("ilink_user_id", chatId)
                    put("status", 1)
                }.toString()

                Log.d(TAG, "[发送输入状态] to=$chatId")

                val request = Request.Builder()
                    .url(url)
                    .post(requestBody.toRequestBody(JSON))
                    .header("Authorization", "Bearer $botToken")
                    .header("AuthorizationType", "ilink_bot_token")
                    .build()

                client.newCall(request).execute().use { response ->
                    Log.d(TAG, "[发送输入状态] HTTP状态码: ${response.code}")
                    response.isSuccessful
                }
            } catch (e: Exception) {
                Log.e(TAG, "[发送输入状态] 失败: ${e.message}", e)
                false
            }
        }
    }

    override fun getChannelStatus(): ChannelStatus {
        return ChannelStatus(
            connected = isConnected,
            status = if (isConnected) "已连�? else "未连�?,
            messageCount = messageCount
        )
    }

    fun getConfig(): JSONObject {
        return JSONObject().apply {
            put("botToken", botToken ?: "")
            put("ilinkBotId", ilinkBotId ?: "")
            put("baseUrl", baseUrl)
        }
    }
}

data class QrLoginResult(
    val success: Boolean,
    val message: String,
    val qrcode: String? = null,
    val qrcodeUrl: String? = null
)

data class QrStatusResult(
    val status: String,
    val message: String,
    val botToken: String? = null,
    val ilinkBotId: String? = null,
    val userId: String? = null,
    val baseUrl: String? = null
)

data class PollMessagesResult(
    val success: Boolean,
    val newBuf: String,
    val messages: List<JSONObject> = emptyList()
)
