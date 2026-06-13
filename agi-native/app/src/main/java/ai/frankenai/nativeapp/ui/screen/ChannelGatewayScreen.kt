package ai.frankenai.nativeapp.ui.screen

import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.channel.AccessPolicyManager
import ai.frankenai.nativeapp.channel.ChannelBotManager
import ai.frankenai.nativeapp.channel.ChannelMessage
import ai.frankenai.nativeapp.channel.DmPolicy
import ai.frankenai.nativeapp.channel.GroupPolicy
import ai.frankenai.nativeapp.channel.PairingStore
import ai.frankenai.nativeapp.channel.PlatformConfig
import ai.frankenai.nativeapp.channel.QrCodeState
import ai.frankenai.nativeapp.channel.QrPairingManager
import ai.frankenai.nativeapp.channel.QrStatus
import ai.frankenai.nativeapp.util.RuntimeLogger
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.frankenai.nativeapp.FrankenAIApplication
import ai.frankenai.nativeapp.agiDataStore
import ai.frankenai.nativeapp.ui.theme.AGIAccent
import ai.frankenai.nativeapp.ui.theme.AGIPrimary
import ai.frankenai.nativeapp.ui.theme.AGISurface
import ai.frankenai.nativeapp.ui.theme.AGISurfaceVariant
import ai.frankenai.nativeapp.ui.theme.AGIText
import ai.frankenai.nativeapp.ui.theme.AGITextSecondary
import ai.frankenai.nativeapp.ui.theme.AGISuccess
import ai.frankenai.nativeapp.ui.theme.AGIWarning
import ai.frankenai.nativeapp.ui.theme.AGIError
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlatformChannel(
    val id: String,
    val name: String,
    val emoji: String,
    val description: String,
    val enabled: Boolean = false,
    val status: String = "not_configured",
    val dmPolicy: DmPolicy = DmPolicy.PAIRING,
    val groupPolicy: GroupPolicy = GroupPolicy.MENTION,
    val allowedUsers: Set<String> = emptySet(),
    val tokenVars: Map<String, String> = emptyMap(),
    val supportsPairing: Boolean = true,
    val requiresQr: Boolean = false
)

data class PairingRequestInfo(
    val platform: String,
    val code: String,
    val userId: String,
    val userName: String,
    val ageMinutes: Int
)

data class ApprovedUserInfo(
    val platform: String,
    val userId: String,
    val userName: String,
    val approvedAt: Long
)

data class ValidationResult(
    val isValid: Boolean,
    val message: String = "",
    val botName: String? = null,
    val botId: String? = null
)

enum class WeixinQrStatus {
    IDLE,
    WAITING_FOR_SCAN,
    SCANNED,
    CONNECTED,
    EXPIRED,
    ERROR
}

data class WeixinQrState(
    val status: WeixinQrStatus = WeixinQrStatus.IDLE,
    val qrcodeUrl: String = "",
    val qrcode: String = "",
    val message: String = "",
    val botToken: String = "",
    val ilinkBotId: String = "",
    val baseUrl: String = "",
    val errorMessage: String = ""
)

class ChannelViewModel(private val appContext: android.app.Application) : ViewModel() {

    private val pairingStore = PairingStore(appContext)
    private val policyManager = AccessPolicyManager(appContext)
    private val botManager = ChannelBotManager.getInstance(appContext)
    private val qrManager = QrPairingManager(appContext)

    private val channelsKey = stringPreferencesKey("channel_platforms")

    val channels = appContext.agiDataStore.data.map { prefs ->
        val channelsJson = prefs[channelsKey] ?: ""
        RuntimeLogger.d("ChannelViewModel", "[通道加载] DataStore channelsJson长度=${channelsJson.length}, isEmpty=${channelsJson.isEmpty()}")
        if (channelsJson.isNotEmpty()) {
            RuntimeLogger.d("ChannelViewModel", "[通道加载] DataStore内容: ${channelsJson.take(200)}...")
        }
        val result = if (channelsJson.isEmpty()) getDefaultChannels() else parseChannels(channelsJson)
        RuntimeLogger.i("ChannelViewModel", "[通道加载] 解析完成: ${result.size}个通道, ${result.filter { it.enabled }.size}个已启用")
        result
    }.stateIn(viewModelScope, SharingStarted.Eagerly, getDefaultChannels())

    val botConnectionStates = botManager.connectionStates
    val botPendingRequests = botManager.pendingRequests
    val channelMessages = botManager.allMessages
    val platformStats = botManager.platformStats

    private val _pairingRequests = MutableStateFlow<List<PairingRequestInfo>>(emptyList())
    val pairingRequests: StateFlow<List<PairingRequestInfo>> = _pairingRequests.asStateFlow()

    private val _approvedUsers = MutableStateFlow<List<ApprovedUserInfo>>(emptyList())
    val approvedUsers: StateFlow<List<ApprovedUserInfo>> = _approvedUsers.asStateFlow()

    private val _validationResult = MutableStateFlow<ValidationResult?>(null)
    val validationResult: StateFlow<ValidationResult?> = _validationResult.asStateFlow()

    private val _generatedCode = MutableStateFlow<String?>(null)
    val generatedCode: StateFlow<String?> = _generatedCode.asStateFlow()

    private val _qrCodeState = MutableStateFlow<QrCodeState>(QrCodeState())
    val qrCodeState: StateFlow<QrCodeState> = _qrCodeState.asStateFlow()

    private val _weixinQrState = MutableStateFlow<WeixinQrState>(WeixinQrState())
    val weixinQrState: StateFlow<WeixinQrState> = _weixinQrState.asStateFlow()

    private var qrPollingJob: kotlinx.coroutines.Job? = null
    private var weixinPollingJob: kotlinx.coroutines.Job? = null

    init {
        refreshData()
        observeBotStates()
        startConfiguredBots()
    }

    private fun startConfiguredBots() {
        viewModelScope.launch {
            val currentChannels = channels.first()
            for (channel in currentChannels) {
                if (channel.enabled && channel.status == "configured" && channel.tokenVars.isNotEmpty()) {
                    if (channel.id == "weixin") {
                        val botToken = channel.tokenVars["WEIXIN_BOT_TOKEN"] ?: ""
                        val botId = channel.tokenVars["WEIXIN_BOT_ID"] ?: ""
                        val baseUrl = channel.tokenVars["WEIXIN_BASE_URL"] ?: ""
                        
                        if (botToken.isNotEmpty()) {
                            RuntimeLogger.i("ChannelViewModel", "[自动启动] 启动微信通道: botId=$botId")
                            val extra = mapOf(
                                "WEIXIN_BOT_ID" to botId,
                                "WEIXIN_BASE_URL" to baseUrl
                            )
                            startBotForChannel("weixin", botToken, extra)
                        } else {
                            RuntimeLogger.w("ChannelViewModel", "[自动启动] 微信通道缺少 botToken")
                        }
                    } else {
                        val token = channel.tokenVars.values.firstOrNull() ?: ""
                        if (token.isNotEmpty() && !isBotRunning(channel.id)) {
                            RuntimeLogger.i("ChannelViewModel", "[自动启动] 启动通道: ${channel.id}")
                            startBotForChannel(channel.id, token, channel.tokenVars - channel.tokenVars.keys.first())
                        }
                    }
                } else {
                    RuntimeLogger.d("ChannelViewModel", "[自动启动] 跳过通道: ${channel.id} enabled=${channel.enabled} status=${channel.status} hasToken=${channel.tokenVars.isNotEmpty()}")
                }
            }
        }
    }

    private fun observeBotStates() {
        viewModelScope.launch {
            botPendingRequests.collect { pending ->
                _pairingRequests.value = pending.map {
                    PairingRequestInfo(
                        platform = it.platform,
                        code = it.code,
                        userId = it.userId,
                        userName = it.userName,
                        ageMinutes = it.ageMinutes
                    )
                }
            }
        }
    }

    fun startBotForChannel(platformId: String, token: String, extra: Map<String, String> = emptyMap()) {
        botManager.startBot(platformId, token, extra)
    }

    fun stopBotForChannel(platformId: String) {
        botManager.stopBot(platformId)
    }

    fun isBotRunning(platformId: String): Boolean {
        return botManager.isBotRunning(platformId)
    }

    fun refreshData() {
        viewModelScope.launch {
            loadPairingRequests()
            loadApprovedUsers()
        }
    }

    private suspend fun loadPairingRequests() {
        val pending = pairingStore.listPending()
        _pairingRequests.value = pending.map {
            PairingRequestInfo(
                platform = it.platform,
                code = it.code,
                userId = it.userId,
                userName = it.userName,
                ageMinutes = it.ageMinutes
            )
        }
    }

    private suspend fun loadApprovedUsers() {
        val approved = pairingStore.listApproved()
        _approvedUsers.value = approved.map {
            ApprovedUserInfo(
                platform = "",
                userId = it.userId,
                userName = it.userName,
                approvedAt = it.approvedAt
            )
        }
    }

    fun enableChannel(platformId: String) {
        viewModelScope.launch {
            val currentChannels = channels.first()
            val channel = currentChannels.find { it.id == platformId }
            if (channel != null && channel.status == "configured" && channel.tokenVars.isNotEmpty()) {
                val token = channel.tokenVars.values.firstOrNull() ?: ""
                if (token.isNotEmpty()) {
                    startBotForChannel(platformId, token, channel.tokenVars - channel.tokenVars.keys.first())
                }
            }
            val updatedChannels = currentChannels.map {
                if (it.id == platformId) it.copy(enabled = true) else it
            }
            appContext.agiDataStore.edit { it[channelsKey] = serializeChannels(updatedChannels) }
        }
    }

    fun disableChannel(platformId: String) {
        stopBotForChannel(platformId)
        viewModelScope.launch {
            val currentChannels = channels.first()
            val updatedChannels = currentChannels.map {
                if (it.id == platformId) it.copy(enabled = false) else it
            }
            appContext.agiDataStore.edit { it[channelsKey] = serializeChannels(updatedChannels) }
        }
    }

    suspend fun updateChannelConfigSync(platformId: String, config: Map<String, String>) {
        val currentChannels = channels.first()
        val channel = currentChannels.find { it.id == platformId }
        RuntimeLogger.i("ChannelViewModel", "[通道配置] 更新配置: platform=$platformId configKeys=${config.keys.joinToString(",")} channelEnabled=${channel?.enabled} channelStatus=${channel?.status}")
        
        val updatedChannels = currentChannels.map {
            if (it.id == platformId) {
                it.copy(
                    tokenVars = it.tokenVars + config,
                    status = "configured",
                    enabled = true
                )
            } else it
        }
        appContext.agiDataStore.edit { it[channelsKey] = serializeChannels(updatedChannels) }
        RuntimeLogger.i("ChannelViewModel", "[通道配置] 配置已保存到 DataStore: platform=$platformId")
        
        if (config.isNotEmpty()) {
            if (platformId == "weixin") {
                val botToken = config["WEIXIN_BOT_TOKEN"] ?: ""
                val botId = config["WEIXIN_BOT_ID"] ?: ""
                val baseUrl = config["WEIXIN_BASE_URL"] ?: ""
                if (botToken.isNotEmpty()) {
                    RuntimeLogger.i("ChannelViewModel", "[通道配置] 启动微信机器�? botId=$botId")
                    val extra = mapOf(
                        "WEIXIN_BOT_ID" to botId,
                        "WEIXIN_BASE_URL" to baseUrl
                    )
                    startBotForChannel("weixin", botToken, extra)
                } else {
                    RuntimeLogger.w("ChannelViewModel", "[通道配置] 微信配置缺少 botToken")
                }
            } else {
                val token = config.values.firstOrNull() ?: ""
                if (token.isNotEmpty()) {
                    RuntimeLogger.i("ChannelViewModel", "[通道配置] 启动机器�? $platformId")
                    startBotForChannel(platformId, token, config - config.keys.first())
                }
            }
        }
    }

    fun updateChannelConfig(platformId: String, config: Map<String, String>) {
        viewModelScope.launch {
            updateChannelConfigSync(platformId, config)
        }
    }

    fun setDmPolicy(platformId: String, policy: DmPolicy) {
        policyManager.setDmPolicy(platformId, policy)
        viewModelScope.launch {
            val currentChannels = channels.first()
            val updatedChannels = currentChannels.map {
                if (it.id == platformId) it.copy(dmPolicy = policy) else it
            }
            appContext.agiDataStore.edit { it[channelsKey] = serializeChannels(updatedChannels) }
        }
    }

    fun setGroupPolicy(platformId: String, policy: GroupPolicy) {
        policyManager.setGroupPolicy(platformId, policy)
        viewModelScope.launch {
            val currentChannels = channels.first()
            val updatedChannels = currentChannels.map {
                if (it.id == platformId) it.copy(groupPolicy = policy) else it
            }
            appContext.agiDataStore.edit { it[channelsKey] = serializeChannels(updatedChannels) }
        }
    }

    fun setAllowedUsers(platformId: String, users: Set<String>) {
        policyManager.setAllowedUsers(platformId, users)
        viewModelScope.launch {
            val currentChannels = channels.first()
            val updatedChannels = currentChannels.map {
                if (it.id == platformId) it.copy(allowedUsers = users) else it
            }
            appContext.agiDataStore.edit { it[channelsKey] = serializeChannels(updatedChannels) }
        }
    }

    suspend fun generatePairingCode(platform: String, userId: String, userName: String): String? {
        return pairingStore.generateCode(platform, userId, userName).also {
            _generatedCode.value = it
            refreshData()
        }
    }

    suspend fun approveCode(platform: String, code: String): Pair<String, String>? {
        val result = pairingStore.approveCode(platform, code)
        if (result != null) {
            refreshData()
        }
        return result
    }

    suspend fun revokeUser(platform: String, userId: String): Boolean {
        val result = pairingStore.revoke(platform, userId)
        if (result) {
            refreshData()
        }
        return result
    }

    suspend fun clearPending(platform: String? = null): Int {
        val count = pairingStore.clearPending(platform)
        refreshData()
        return count
    }

    fun startQrPairing(platform: String, extra: Map<String, String> = emptyMap()) {
        android.util.Log.d("ChannelViewModel", "[QR配对] 开始配对流�?- 平台: $platform")
        qrPollingJob?.cancel()
        qrPollingJob = viewModelScope.launch {
            try {
                android.util.Log.d("ChannelViewModel", "[QR配对] 生成初始状�?..")
                val initialState = when (platform) {
                    "gateway", "weixin" -> {
                        android.util.Log.d("ChannelViewModel", "[QR配对] 使用Gateway配对模式")
                        qrManager.generateGatewayQrCode()
                    }
                    else -> {
                        android.util.Log.w("ChannelViewModel", "[QR配对] 不支持的平台: $platform")
                        QrCodeState(status = QrStatus.ERROR, errorMessage = "不支持的平台: $platform")
                    }
                }

                android.util.Log.d("ChannelViewModel", "[QR配对] 初始状�? ${initialState.status}, 错误: ${initialState.errorMessage}")
                _qrCodeState.value = initialState

                if (initialState.status == QrStatus.WAITING_FOR_SCAN) {
                    android.util.Log.d("ChannelViewModel", "[QR配对] 开始轮询配对状�?..")
                    val finalState = qrManager.pollQrStatus(
                        platform = platform,
                        qrcode = initialState.token,
                        extra = initialState.extra,
                        maxAttempts = 60,
                        intervalMs = 5000
                    )
                    android.util.Log.d("ChannelViewModel", "[QR配对] 最终状�? ${finalState.status}")
                    _qrCodeState.value = finalState

                    if (finalState.status == QrStatus.CONNECTED) {
                        android.util.Log.d("ChannelViewModel", "[QR配对] 配对成功，更新通道配置...")
                        val config = when (platform) {
                            "gateway", "weixin" -> mapOf(
                                "GATEWAY_URL" to initialState.gatewayUrl,
                                "DEVICE_TOKEN" to finalState.token,
                                "DEVICE_ID" to (finalState.extra["device_id"] ?: ""),
                                "DEVICE_NAME" to (finalState.extra["device_name"] ?: "")
                            )
                            else -> emptyMap()
                        }
                        if (config.isNotEmpty()) {
                            updateChannelConfig(platform, config)
                        }
                    }
                }
            } catch (e: Exception) {
                val msg = "QR配对异常: ${e.javaClass.simpleName} - ${e.message}"
                android.util.Log.e("ChannelViewModel", "[QR配对] $msg", e)
                _qrCodeState.value = QrCodeState(status = QrStatus.ERROR, errorMessage = msg)
            }
        }
    }

    fun stopQrPairing() {
        qrPollingJob?.cancel()
        qrPollingJob = null
        _qrCodeState.value = QrCodeState()
    }

    fun startWeixinQrLogin() {
        android.util.Log.d("ChannelViewModel", "[微信扫码] 开始微信登录流�?)
        weixinPollingJob?.cancel()
        weixinPollingJob = viewModelScope.launch {
            try {
                val plugin = ai.frankenai.nativeapp.channel.plugins.WeixinChannelPlugin()
                
                android.util.Log.d("ChannelViewModel", "[微信扫码] 获取二维�?..")
                val qrResult = plugin.startQrLogin(appContext)
                
                if (!qrResult.success) {
                    _weixinQrState.value = WeixinQrState(
                        status = WeixinQrStatus.ERROR,
                        errorMessage = qrResult.message
                    )
                    return@launch
                }

                _weixinQrState.value = WeixinQrState(
                    status = WeixinQrStatus.WAITING_FOR_SCAN,
                    qrcodeUrl = qrResult.qrcodeUrl ?: "",
                    qrcode = qrResult.qrcode ?: ""
                )

                android.util.Log.d("ChannelViewModel", "[微信扫码] 开始轮询状�?..")
                
                var refreshCount = 0
                val maxRefresh = 3
                
                while (weixinPollingJob?.isActive == true && refreshCount < maxRefresh) {
                    delay(3000)
                    
                    val statusResult = plugin.pollQrStatus(qrResult.qrcode ?: "")
                    
                    when (statusResult.status) {
                        "wait" -> {
                            _weixinQrState.value = _weixinQrState.value.copy(
                                status = WeixinQrStatus.WAITING_FOR_SCAN,
                                message = "等待扫码"
                            )
                        }
                        "scaned" -> {
                            _weixinQrState.value = _weixinQrState.value.copy(
                                status = WeixinQrStatus.SCANNED,
                                message = "已扫码，请在微信中确�?
                            )
                        }
                        "confirmed" -> {
                            RuntimeLogger.i("ChannelViewModel", "[微信扫码] 登录成功! botToken=${statusResult.botToken?.take(10)}..., ilinkBotId=${statusResult.ilinkBotId}, baseUrl=${statusResult.baseUrl}")
                            
                            _weixinQrState.value = WeixinQrState(
                                status = WeixinQrStatus.CONNECTED,
                                message = "连接成功",
                                botToken = statusResult.botToken ?: "",
                                ilinkBotId = statusResult.ilinkBotId ?: "",
                                baseUrl = statusResult.baseUrl ?: ""
                            )
                            
                            val channelConfig = mapOf(
                                "WEIXIN_BOT_TOKEN" to (statusResult.botToken ?: ""),
                                "WEIXIN_BOT_ID" to (statusResult.ilinkBotId ?: ""),
                                "WEIXIN_BASE_URL" to (statusResult.baseUrl ?: "")
                            )
                            RuntimeLogger.i("ChannelViewModel", "[微信扫码] 调用 updateChannelConfigSync: $channelConfig")
                            updateChannelConfigSync("weixin", channelConfig)
                            RuntimeLogger.i("ChannelViewModel", "[微信扫码] 配置已持久化")
                            
                            plugin.shutdown()
                            return@launch
                        }
                        "expired" -> {
                            refreshCount++
                            if (refreshCount >= maxRefresh) {
                                _weixinQrState.value = WeixinQrState(
                                    status = WeixinQrStatus.EXPIRED,
                                    message = "二维码多次过期，请重�?
                                )
                                return@launch
                            }
                            
                            android.util.Log.d("ChannelViewModel", "[微信扫码] 刷新二维�?($refreshCount/$maxRefresh)")
                            val newQrResult = plugin.startQrLogin(appContext, force = true)
                            if (newQrResult.success) {
                                _weixinQrState.value = WeixinQrState(
                                    status = WeixinQrStatus.WAITING_FOR_SCAN,
                                    qrcodeUrl = newQrResult.qrcodeUrl ?: "",
                                    qrcode = newQrResult.qrcode ?: "",
                                    message = "二维码已刷新"
                                )
                            }
                        }
                        else -> {
                            _weixinQrState.value = _weixinQrState.value.copy(
                                message = "状�? ${statusResult.status}"
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                val msg = "微信登录异常: ${e.javaClass.simpleName} - ${e.message}"
                android.util.Log.e("ChannelViewModel", "[微信扫码] $msg", e)
                _weixinQrState.value = WeixinQrState(
                    status = WeixinQrStatus.ERROR,
                    errorMessage = msg
                )
            }
        }
    }

    fun stopWeixinQrLogin() {
        weixinPollingJob?.cancel()
        weixinPollingJob = null
        _weixinQrState.value = WeixinQrState()
    }

    fun setWeixinQrStateDirect(state: WeixinQrState) {
        _weixinQrState.value = state
    }

    fun getQrBitmap(): android.graphics.Bitmap? {
        val state = _qrCodeState.value
        return if (state.qrData.isNotEmpty()) {
            qrManager.generateQrBitmap(state.qrData)
        } else {
            null
        }
    }

    suspend fun validateToken(platformId: String, token: String, extra: Map<String, String> = emptyMap()): ValidationResult {
        return withContext(kotlinx.coroutines.Dispatchers.IO) {
            try {
                when (platformId) {
                    "telegram" -> validateTelegramToken(token)
                    "discord" -> validateDiscordToken(token)
                    "slack" -> validateSlackToken(token)
                    "dingtalk" -> validateDingTalkToken(token, extra)
                    "feishu" -> validateFeishuToken(token, extra)
                    "wecom" -> validateWeComToken(token, extra)
                    "matrix" -> validateMatrixToken(token, extra)
                    "mattermost" -> validateMattermostToken(token, extra)
                    "bluebubbles" -> validateBlueBubblesToken(extra)
                    "qqbot" -> validateQQBotToken(token, extra)
                    "email" -> validateEmailToken(token, extra)
                    "sms" -> validateSmsToken(token, extra)
                    else -> ValidationResult(false, "Unsupported platform")
                }
            } catch (e: Exception) {
                ValidationResult(false, "Validation failed: ${e.message}")
            }
        }
    }

    private suspend fun validateTelegramToken(token: String): ValidationResult {
        return try {
            val url = "https://api.telegram.org/bot${token}/getMe"
            val client = okhttp3.OkHttpClient.Builder()
                .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            val request = okhttp3.Request.Builder().url(url).build()
            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val body = response.body?.string() ?: ""
                val json = org.json.JSONObject(body)
                if (json.getBoolean("ok")) {
                    val result = json.getJSONObject("result")
                    ValidationResult(
                        isValid = true,
                        message = "Valid - @${result.optString("username", "")}",
                        botName = result.optString("username", ""),
                        botId = result.optLong("id").toString()
                    )
                } else {
                    ValidationResult(false, "Invalid token")
                }
            } else {
                ValidationResult(false, "Connection failed")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Connection failed: ${e.message}")
        }
    }

    private suspend fun validateDiscordToken(token: String): ValidationResult {
        return try {
            val url = "https://discord.com/api/users/@me"
            val client = okhttp3.OkHttpClient.Builder()
                .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            val request = okhttp3.Request.Builder()
                .url(url)
                .header("Authorization", "Bot $token")
                .build()
            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val body = response.body?.string() ?: ""
                val json = org.json.JSONObject(body)
                ValidationResult(
                    isValid = true,
                    message = "Valid - ${json.optString("username", "")}",
                    botName = json.optString("username", ""),
                    botId = json.optString("id", "")
                )
            } else {
                ValidationResult(false, "Invalid token")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Connection failed: ${e.message}")
        }
    }

    private suspend fun validateSlackToken(token: String): ValidationResult {
        return try {
            val url = "https://slack.com/api/auth.test"
            val client = okhttp3.OkHttpClient.Builder()
                .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            val request = okhttp3.Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .build()
            val response = client.newCall(request).execute()
            if (response.isSuccessful) {
                val body = response.body?.string() ?: ""
                val json = org.json.JSONObject(body)
                if (json.getBoolean("ok")) {
                    ValidationResult(
                        isValid = true,
                        message = "Valid - ${json.optString("team", "")}",
                        botName = json.optString("bot_id", "")
                    )
                } else {
                    ValidationResult(false, "Invalid token: ${json.optString("error", "")}")
                }
            } else {
                ValidationResult(false, "Connection failed")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Connection failed: ${e.message}")
        }
    }

    private suspend fun validateDingTalkToken(token: String, extra: Map<String, String>): ValidationResult {
        return try {
            val clientId = extra["DINGTALK_CLIENT_ID"] ?: token
            val clientSecret = extra["DINGTALK_CLIENT_SECRET"] ?: ""
            if (clientId.length >= 8 && clientSecret.length >= 8) {
                ValidationResult(isValid = true, message = "Token format valid")
            } else {
                ValidationResult(false, "Token too short")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Validation failed: ${e.message}")
        }
    }

    private suspend fun validateFeishuToken(token: String, extra: Map<String, String>): ValidationResult {
        return try {
            val appId = extra["FEISHU_APP_ID"] ?: token
            val appSecret = extra["FEISHU_APP_SECRET"] ?: ""
            if (appId.length >= 8 && appSecret.length >= 8) {
                ValidationResult(isValid = true, message = "Token format valid")
            } else {
                ValidationResult(false, "Token too short")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Validation failed: ${e.message}")
        }
    }

    private suspend fun validateWeComToken(token: String, extra: Map<String, String>): ValidationResult {
        return try {
            val botId = extra["WECOM_BOT_ID"] ?: token
            val secret = extra["WECOM_SECRET"] ?: ""
            if (botId.length >= 8 && secret.length >= 8) {
                ValidationResult(isValid = true, message = "Token format valid")
            } else {
                ValidationResult(false, "Token too short")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Validation failed: ${e.message}")
        }
    }

    private suspend fun validateMatrixToken(token: String, extra: Map<String, String>): ValidationResult {
        return try {
            val homeserver = extra["MATRIX_HOMESERVER"] ?: ""
            if (homeserver.isNotEmpty() && token.length >= 16) {
                ValidationResult(isValid = true, message = "Token format valid")
            } else {
                ValidationResult(false, "Homeserver URL required")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Validation failed: ${e.message}")
        }
    }

    private suspend fun validateMattermostToken(token: String, extra: Map<String, String>): ValidationResult {
        return try {
            val url = extra["MATTERMOST_URL"] ?: ""
            if (url.isNotEmpty() && token.length >= 16) {
                ValidationResult(isValid = true, message = "Token format valid")
            } else {
                ValidationResult(false, "Server URL required")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Validation failed: ${e.message}")
        }
    }

    private suspend fun validateBlueBubblesToken(extra: Map<String, String>): ValidationResult {
        return try {
            val serverUrl = extra["BLUEBUBBLES_SERVER_URL"] ?: ""
            val password = extra["BLUEBUBBLES_PASSWORD"] ?: ""
            if (serverUrl.isNotEmpty() && password.isNotEmpty()) {
                ValidationResult(isValid = true, message = "Configuration valid")
            } else {
                ValidationResult(false, "Server URL and password required")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Validation failed: ${e.message}")
        }
    }

    private suspend fun validateQQBotToken(token: String, extra: Map<String, String>): ValidationResult {
        return try {
            val appId = extra["QQ_APP_ID"] ?: token
            val secret = extra["QQ_CLIENT_SECRET"] ?: ""
            if (appId.length >= 8 && secret.length >= 8) {
                ValidationResult(isValid = true, message = "Token format valid")
            } else {
                ValidationResult(false, "Token too short")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Validation failed: ${e.message}")
        }
    }

    private suspend fun validateEmailToken(token: String, extra: Map<String, String>): ValidationResult {
        return try {
            val email = extra["EMAIL_ADDRESS"] ?: token
            val password = extra["EMAIL_PASSWORD"] ?: ""
            val imapHost = extra["EMAIL_IMAP_HOST"] ?: ""
            val smtpHost = extra["EMAIL_SMTP_HOST"] ?: ""
            if (email.contains("@") && password.isNotEmpty() && imapHost.isNotEmpty() && smtpHost.isNotEmpty()) {
                ValidationResult(isValid = true, message = "Configuration valid")
            } else {
                ValidationResult(false, "All email fields required")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Validation failed: ${e.message}")
        }
    }

    private suspend fun validateSmsToken(token: String, extra: Map<String, String>): ValidationResult {
        return try {
            val accountSid = extra["TWILIO_ACCOUNT_SID"] ?: token
            val authToken = extra["TWILIO_AUTH_TOKEN"] ?: ""
            val phoneNumber = extra["TWILIO_PHONE_NUMBER"] ?: ""
            if (accountSid.length >= 16 && authToken.isNotEmpty() && phoneNumber.startsWith("+")) {
                ValidationResult(isValid = true, message = "Configuration valid")
            } else {
                ValidationResult(false, "All Twilio fields required")
            }
        } catch (e: Exception) {
            ValidationResult(false, "Validation failed: ${e.message}")
        }
    }

    fun clearValidationResult() {
        _validationResult.value = null
    }

    fun setValidationResult(result: ValidationResult) {
        _validationResult.value = result
    }

    private fun getDefaultChannels(): List<PlatformChannel> {
        return AccessPolicyManager.SUPPORTED_PLATFORMS.map { (id, config) ->
            PlatformChannel(
                id = id,
                name = config.label,
                emoji = config.emoji,
                description = "Connect via $id",
                enabled = false,
                status = "not_configured",
                dmPolicy = DmPolicy.PAIRING,
                groupPolicy = GroupPolicy.MENTION,
                supportsPairing = config.supportsPairing,
                requiresQr = config.requiresQr
            )
        }
    }

    private fun parseChannels(json: String): List<PlatformChannel> {
        return try {
            val array = org.json.JSONArray(json)
            (0 until array.length()).map { index ->
                val obj = array.getJSONObject(index)
                val id = obj.getString("id")
                val config = AccessPolicyManager.SUPPORTED_PLATFORMS[id]
                PlatformChannel(
                    id = id,
                    name = obj.optString("name", config?.label ?: id),
                    emoji = obj.optString("emoji", config?.emoji ?: ""),
                    description = obj.optString("description", ""),
                    enabled = obj.optBoolean("enabled", false),
                    status = obj.optString("status", "not_configured"),
                    dmPolicy = runCatching { DmPolicy.valueOf(obj.optString("dmPolicy", "PAIRING").uppercase()) }.getOrDefault(DmPolicy.PAIRING),
                    groupPolicy = runCatching { GroupPolicy.valueOf(obj.optString("groupPolicy", "MENTION").uppercase()) }.getOrDefault(GroupPolicy.MENTION),
                    allowedUsers = parseStringSet(obj.optJSONArray("allowedUsers")),
                    tokenVars = parseTokenVars(obj.optJSONObject("tokenVars")),
                    supportsPairing = obj.optBoolean("supportsPairing", config?.supportsPairing ?: true),
                    requiresQr = obj.optBoolean("requiresQr", config?.requiresQr ?: false)
                )
            }
        } catch (e: Exception) {
            getDefaultChannels()
        }
    }

    private fun parseStringSet(array: org.json.JSONArray?): Set<String> {
        if (array == null) return emptySet()
        val set = mutableSetOf<String>()
        for (i in 0 until array.length()) {
            set.add(array.getString(i))
        }
        return set
    }

    private fun parseTokenVars(obj: org.json.JSONObject?): Map<String, String> {
        if (obj == null) return emptyMap()
        val map = mutableMapOf<String, String>()
        obj.keys().forEach { key ->
            map[key] = obj.getString(key)
        }
        return map
    }

    private fun serializeChannels(channels: List<PlatformChannel>): String {
        val array = org.json.JSONArray()
        channels.forEach { channel ->
            val obj = org.json.JSONObject()
            obj.put("id", channel.id)
            obj.put("name", channel.name)
            obj.put("emoji", channel.emoji)
            obj.put("description", channel.description)
            obj.put("enabled", channel.enabled)
            obj.put("status", channel.status)
            obj.put("dmPolicy", channel.dmPolicy.name)
            obj.put("groupPolicy", channel.groupPolicy.name)
            val allowedArray = org.json.JSONArray()
            channel.allowedUsers.forEach { allowedArray.put(it) }
            obj.put("allowedUsers", allowedArray)
            val tokenVarsObj = org.json.JSONObject()
            channel.tokenVars.forEach { (key, value) -> tokenVarsObj.put(key, value) }
            obj.put("tokenVars", tokenVarsObj)
            obj.put("supportsPairing", channel.supportsPairing)
            obj.put("requiresQr", channel.requiresQr)
            array.put(obj)
        }
        return array.toString()
    }
}

class ChannelViewModelFactory(private val appContext: android.app.Application) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(ChannelViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return ChannelViewModel(appContext) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChannelGatewayScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel: ChannelViewModel = viewModel(factory = ChannelViewModelFactory(context.applicationContext as android.app.Application))
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val channels by viewModel.channels.collectAsState()
    val approvedUsers by viewModel.approvedUsers.collectAsState()
    val pairingRequests by viewModel.pairingRequests.collectAsState()
    val validationResult by viewModel.validationResult.collectAsState()
    val generatedCode by viewModel.generatedCode.collectAsState()
    val botStates by viewModel.botConnectionStates.collectAsState()
    val channelMessages by viewModel.channelMessages.collectAsState()
    val platformStats by viewModel.platformStats.collectAsState()

    var showTokenDialog by remember { mutableStateOf<PlatformChannel?>(null) }
    var showPolicyDialog by remember { mutableStateOf<PlatformChannel?>(null) }
    var showAllowlistDialog by remember { mutableStateOf<PlatformChannel?>(null) }
    var showQrDialog by remember { mutableStateOf<PlatformChannel?>(null) }
    var showWeixinQrDialog by remember { mutableStateOf(false) }
    var inputPairingCode by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }
    var showApproveDialog by remember { mutableStateOf(false) }

    val currentQrState by viewModel.qrCodeState.collectAsState()

    Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState)) {
        TopAppBar(
            title = { Text(stringResource(R.string.channel_gateway_title), color = AGIText) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = AGIText)
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
        )

        Column(modifier = Modifier.padding(16.dp)) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = AGISurface),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.channel_gateway_desc),
                        color = AGIText,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "🔐 OpenClaw 配对流程：第三方用户�?Bot 发消�?�?Bot 自动生成配对码回�?�?frankenAI 端显示待审批列表 �?点击审批/拒绝",
                        color = AGIPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                stringResource(R.string.channel_connected_platforms),
                color = AGIPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            channels.forEach { channel ->
                val botState = botStates[channel.id]
                PlatformChannelCard(
                    channel = channel,
                    isBotRunning = botState?.isConnected == true,
                    botMessageCount = botState?.messageCount ?: 0,
                    onToggle = { enabled ->
                        if (enabled) viewModel.enableChannel(channel.id)
                        else viewModel.disableChannel(channel.id)
                    },
                    onConfigure = { 
                        if (channel.id == "weixin") {
                            if (channel.status == "configured" && channel.enabled) {
                                viewModel.setWeixinQrStateDirect(WeixinQrState(
                                    status = WeixinQrStatus.CONNECTED,
                                    message = "已连�?,
                                    botToken = channel.tokenVars["WEIXIN_BOT_TOKEN"] ?: "",
                                    ilinkBotId = channel.tokenVars["WEIXIN_BOT_ID"] ?: "",
                                    baseUrl = channel.tokenVars["WEIXIN_BASE_URL"] ?: ""
                                ))
                            }
                            showWeixinQrDialog = true
                        } else if (channel.requiresQr) {
                            showQrDialog = channel
                        } else {
                            showTokenDialog = channel 
                        }
                    },
                    onPolicyChange = { showPolicyDialog = channel },
                    onAllowlistChange = { showAllowlistDialog = channel }
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                stringResource(R.string.channel_pairing_section),
                color = AGIPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (pairingRequests.isNotEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AGIWarning.copy(alpha = 0.15f)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Message, contentDescription = null, tint = AGIWarning, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "${pairingRequests.size} ${stringResource(R.string.channel_pending_requests)}",
                                color = AGIWarning,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        pairingRequests.forEach { request ->
                            PendingRequestCard(
                                request = request,
                                onApprove = {
                                    scope.launch {
                                        val result = viewModel.approveCode(request.platform, request.code)
                                        if (result != null) {
                                            Toast.makeText(context, context.getString(R.string.channel_pairing_success, result.second), Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                onReject = {
                                    scope.launch {
                                        viewModel.clearPending(request.platform)
                                    }
                                }
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AGISurface),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.channel_no_pending),
                            color = AGITextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                stringResource(R.string.channel_approved_users),
                color = AGIPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (approvedUsers.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AGISurface),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.channel_no_approved_users),
                            color = AGITextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                approvedUsers.forEach { user ->
                    ApprovedUserCard(
                        user = user,
                        onRevoke = {
                            scope.launch {
                                viewModel.revokeUser(user.platform, user.userId)
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                "📨 各渠道实时消�?,
                color = AGIPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (channelMessages.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = AGISurface),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "暂无消息",
                            color = AGITextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(channelMessages.take(50)) { message ->
                        ChannelMessageCard(message = message)
                    }
                }
            }
        }
    }

    showTokenDialog?.let { channel ->
        TokenConfigDialog(
            channel = channel,
            onDismiss = { showTokenDialog = null },
            onSave = { token, extra ->
                viewModel.updateChannelConfig(channel.id, mapOf("token" to token) + extra)
                showTokenDialog = null
            },
            onValidate = { token, extra ->
                scope.launch {
                    val result = viewModel.validateToken(channel.id, token, extra)
                    viewModel.setValidationResult(result)
                }
            },
            validationResult = validationResult
        )
    }

    showPolicyDialog?.let { channel ->
        PolicyConfigDialog(
            channel = channel,
            onDismiss = { showPolicyDialog = null },
            onSave = { dmPolicy, groupPolicy ->
                viewModel.setDmPolicy(channel.id, dmPolicy)
                viewModel.setGroupPolicy(channel.id, groupPolicy)
                showPolicyDialog = null
            }
        )
    }

    showAllowlistDialog?.let { channel ->
        AllowlistConfigDialog(
            channel = channel,
            onDismiss = { showAllowlistDialog = null },
            onSave = { users ->
                viewModel.setAllowedUsers(channel.id, users)
                showAllowlistDialog = null
            }
        )
    }

    showQrDialog?.let { channel ->
        QrPairingDialog(
            channel = channel,
            qrState = currentQrState,
            onDismiss = {
                viewModel.stopQrPairing()
                showQrDialog = null
            },
            onStartPairing = { extra ->
                viewModel.startQrPairing(channel.id, extra)
            },
            onConnected = { token ->
                viewModel.updateChannelConfig(channel.id, mapOf("token" to token))
                showQrDialog = null
            }
        )
    }

    if (showWeixinQrDialog) {
        val weixinQrState by viewModel.weixinQrState.collectAsState()
        WeixinQrDialog(
            qrState = weixinQrState,
            onDismiss = {
                viewModel.stopWeixinQrLogin()
                showWeixinQrDialog = false
            },
            onStartLogin = {
                viewModel.startWeixinQrLogin()
            }
        )
    }
}

@Composable
private fun PlatformChannelCard(
    channel: PlatformChannel,
    isBotRunning: Boolean = false,
    botMessageCount: Int = 0,
    onToggle: (Boolean) -> Unit,
    onConfigure: () -> Unit,
    onPolicyChange: () -> Unit,
    onAllowlistChange: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = AGISurface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    channel.emoji,
                    fontSize = 24.sp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            channel.name,
                            color = AGIText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (isBotRunning) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                Icons.Filled.Wifi,
                                contentDescription = null,
                                tint = AGISuccess,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            channel.status.replace("_", " ").capitalize(),
                            color = when (channel.status) {
                                "configured" -> AGISuccess
                                "partially_configured" -> AGIWarning
                                else -> AGITextSecondary
                            },
                            fontSize = 12.sp
                        )
                        if (isBotRunning) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Bot 运行�?| $botMessageCount 条消�?,
                                color = AGISuccess,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
                Switch(
                    checked = channel.enabled,
                    onCheckedChange = onToggle,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = AGISuccess,
                        checkedTrackColor = AGISuccess.copy(alpha = 0.5f)
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onConfigure,
                    colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f),
                    enabled = channel.enabled
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.channel_configure_btn))
                }

                Button(
                    onClick = onPolicyChange,
                    colors = ButtonDefaults.buttonColors(containerColor = AGISurfaceVariant),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f),
                    enabled = channel.enabled
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.channel_policy_btn))
                }

                if (channel.dmPolicy == DmPolicy.ALLOWLIST) {
                    Button(
                        onClick = onAllowlistChange,
                        colors = ButtonDefaults.buttonColors(containerColor = AGISurfaceVariant),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                        enabled = channel.enabled
                    ) {
                        Icon(Icons.Filled.Group, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Allowlist")
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "DM: ${channel.dmPolicy.name.lowercase()} | Group: ${channel.groupPolicy.name.lowercase()}",
                    color = AGITextSecondary,
                    fontSize = 12.sp
                )
                if (channel.supportsPairing) {
                    Text(
                        "配对：已启用",
                        color = AGISuccess,
                        fontSize = 12.sp
                    )
                } else if (channel.requiresQr) {
                    Text(
                        "QR: required",
                        color = AGIWarning,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun TokenConfigDialog(
    channel: PlatformChannel,
    onDismiss: () -> Unit,
    onSave: (String, Map<String, String>) -> Unit,
    onValidate: (String, Map<String, String>) -> Unit,
    validationResult: ValidationResult? = null
) {
    var token by remember { mutableStateOf(channel.tokenVars.values.firstOrNull() ?: "") }
    var showToken by remember { mutableStateOf(false) }
    var extraFields by remember { mutableStateOf(channel.tokenVars) }
    var isValidation by remember { mutableStateOf(false) }
    var validationMessage by remember { mutableStateOf("") }
    var isValid by remember { mutableStateOf(false) }

    LaunchedEffect(validationResult) {
        validationResult?.let { result ->
            isValidation = false
            isValid = result.isValid
            validationMessage = result.message
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Settings, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Configure ${channel.name}", color = AGIPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                val config = AccessPolicyManager.SUPPORTED_PLATFORMS[channel.id]
                config?.tokenVars?.forEach { varName ->
                    val isPassword = varName.contains("SECRET") || varName.contains("PASSWORD") || varName.contains("TOKEN")
                    OutlinedTextField(
                        value = extraFields[varName] ?: "",
                        onValueChange = { extraFields = extraFields + (varName to it) },
                        label = { Text(varName, color = AGITextSecondary, fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AGIPrimary,
                            unfocusedBorderColor = AGISurfaceVariant
                        ),
                        visualTransformation = if (isPassword && !showToken) PasswordVisualTransformation() else VisualTransformation.None,
                        singleLine = true
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            isValidation = true
                            validationMessage = "Validating..."
                            onValidate(token, extraFields)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                        enabled = extraFields.isNotEmpty()
                    ) {
                        if (isValidation) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.channel_validate_btn))
                    }

                    Button(
                        onClick = {
                            onSave(token, extraFields)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AGISuccess),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                        enabled = extraFields.isNotEmpty()
                    ) {
                        Icon(Icons.Filled.Done, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.channel_save_btn))
                    }
                }

                if (validationMessage.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isValid) AGISuccess.copy(alpha = 0.1f) else AGIError.copy(alpha = 0.1f)
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (isValid) Icons.Filled.CheckCircle else Icons.Filled.Error,
                                contentDescription = null,
                                tint = if (isValid) AGISuccess else AGIError,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                validationMessage,
                                color = if (isValid) AGISuccess else AGIError,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = AGISurfaceVariant)
            ) {
                Text(stringResource(R.string.channel_close_btn))
            }
        }
    )
}

@Composable
private fun ChannelMessageCard(message: ChannelMessage) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (message.isFromUser) AGISurface else AGISuccess.copy(alpha = 0.1f)
        ),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        message.platform.uppercase(),
                        color = AGIPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text(
                        message.userName,
                        color = AGIText,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Text(
                    formatTimestamp(message.timestamp),
                    color = AGITextSecondary,
                    fontSize = 10.sp
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                message.content,
                color = AGIText,
                fontSize = 13.sp
            )
        }
    }
}

private fun formatTimestamp(timestamp: Long): String {
    val now = System.currentTimeMillis()
    val diff = now - timestamp
    
    return when {
        diff < 60_000 -> "刚刚"
        diff < 3600_000 -> "${diff / 60_000}分钟�?
        diff < 86400_000 -> "${diff / 3600_000}小时�?
        else -> {
            val date = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.getDefault())
            date.format(java.util.Date(timestamp))
        }
    }
}

@Composable
private fun PolicyConfigDialog(
    channel: PlatformChannel,
    onDismiss: () -> Unit,
    onSave: (DmPolicy, GroupPolicy) -> Unit
) {
    var dmPolicy by remember { mutableStateOf(channel.dmPolicy) }
    var groupPolicy by remember { mutableStateOf(channel.groupPolicy) }

    val dmPolicies = listOf(
        DmPolicy.OPEN to "Open - Anyone can DM",
        DmPolicy.PAIRING to "Pairing - Unknown users get a code",
        DmPolicy.ALLOWLIST to "Allowlist - Only whitelisted users",
        DmPolicy.OWNER to "Owner - Only the bot owner"
    )

    val groupPolicies = listOf(
        GroupPolicy.OPEN to "Open - Anyone in group",
        GroupPolicy.MENTION to "Mention - Only when mentioned",
        GroupPolicy.ALLOWLIST to "Allowlist - Only whitelisted users",
        GroupPolicy.DISABLED to "Disabled - Ignore group messages"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Access Policy - ${channel.name}", color = AGIPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "DM Policy",
                    color = AGIText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )

                dmPolicies.forEach { (policy, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { dmPolicy = policy }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (dmPolicy == policy) Icons.Filled.CheckCircle else Icons.Filled.Person,
                            contentDescription = null,
                            tint = if (dmPolicy == policy) AGISuccess else AGITextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                label,
                                color = if (dmPolicy == policy) AGIPrimary else AGITextSecondary,
                                fontSize = 14.sp
                            )
                            if (policy == DmPolicy.PAIRING) {
                                Text(
                                    "8-char code, 1h expiry, rate limited",
                                    color = AGITextSecondary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    "Group Policy",
                    color = AGIText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )

                groupPolicies.forEach { (policy, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { groupPolicy = policy }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (groupPolicy == policy) Icons.Filled.CheckCircle else Icons.Filled.Group,
                            contentDescription = null,
                            tint = if (groupPolicy == policy) AGISuccess else AGITextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            label,
                            color = if (groupPolicy == policy) AGIPrimary else AGITextSecondary,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(dmPolicy, groupPolicy) },
                colors = ButtonDefaults.buttonColors(containerColor = AGISuccess)
            ) {
                Icon(Icons.Filled.Done, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.channel_save_btn))
            }
        },
        dismissButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = AGISurfaceVariant)
            ) {
                Text(stringResource(R.string.channel_close_btn))
            }
        }
    )
}

@Composable
private fun AllowlistConfigDialog(
    channel: PlatformChannel,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    var allowlistText by remember { mutableStateOf(channel.allowedUsers.joinToString(",")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Group, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Allowlist - ${channel.name}", color = AGIPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column {
                Text(
                    "Enter user IDs, comma-separated",
                    color = AGITextSecondary,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = allowlistText,
                    onValueChange = { allowlistText = it },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp),
                    minLines = 3,
                    placeholder = { Text("user1,user2,user3") }
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    "Current: ${channel.allowedUsers.size} users",
                    color = AGITextSecondary,
                    fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val users = allowlistText.split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .toSet()
                    onSave(users)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AGISuccess)
            ) {
                Icon(Icons.Filled.Done, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.channel_save_btn))
            }
        },
        dismissButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = AGISurfaceVariant)
            ) {
                Text(stringResource(R.string.channel_close_btn))
            }
        }
    )
}

@Composable
private fun PendingRequestCard(
    request: PairingRequestInfo,
    onApprove: () -> Unit,
    onReject: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = AGISurface),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    request.userName.ifEmpty { request.userId },
                    color = AGIText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Code: ${request.code} | ${request.platform} | ${request.ageMinutes}m ago",
                    color = AGITextSecondary,
                    fontSize = 12.sp
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onApprove,
                    colors = ButtonDefaults.buttonColors(containerColor = AGISuccess),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Filled.Done, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.channel_approve_btn))
                }
                Button(
                    onClick = onReject,
                    colors = ButtonDefaults.buttonColors(containerColor = AGIError),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.channel_reject_btn))
                }
            }
        }
    }
}

@Composable
private fun ApprovedUserCard(
    user: ApprovedUserInfo,
    onRevoke: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = AGISurface),
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.Person,
                contentDescription = null,
                tint = AGISuccess,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    user.userName.ifEmpty { user.userId },
                    color = AGIText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "ID: ${user.userId}",
                    color = AGITextSecondary,
                    fontSize = 12.sp
                )
            }
            Button(
                onClick = onRevoke,
                colors = ButtonDefaults.buttonColors(containerColor = AGIError),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.channel_revoke_btn))
            }
        }
    }
}

@Composable
private fun QrPairingDialog(
    channel: PlatformChannel,
    qrState: QrCodeState,
    onDismiss: () -> Unit,
    onStartPairing: (Map<String, String>) -> Unit,
    onConnected: (String) -> Unit
) {
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(qrState.qrData) {
        if (qrState.qrData.isNotEmpty()) {
            try {
                val writer = com.google.zxing.qrcode.QRCodeWriter()
                val hints = hashMapOf<com.google.zxing.EncodeHintType, Any>()
                hints[com.google.zxing.EncodeHintType.MARGIN] = 1
                val bitMatrix = writer.encode(qrState.qrData, com.google.zxing.BarcodeFormat.QR_CODE, 512, 512, hints)
                val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.RGB_565)
                for (x in 0 until 512) {
                    for (y in 0 until 512) {
                        bitmap.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                    }
                }
                qrBitmap = bitmap
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.QrCode, contentDescription = null, tint = AGIAccent, modifier = Modifier.size(24.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.qr_pairing_title, channel.name), color = AGIPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (qrState.status) {
                    QrStatus.IDLE -> {
                        Text(
                            "使用 ${channel.name} 应用扫描二维码进行配�?,
                            color = AGIText,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = { onStartPairing(emptyMap()) },
                            colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.QrCode, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.generate_qr_code))
                        }
                    }

                    QrStatus.GENERATING -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(48.dp),
                            strokeWidth = 4.dp,
                            color = AGIPrimary
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(stringResource(R.string.generating_qr_code), color = AGIText, fontSize = 14.sp)
                    }

                    QrStatus.WAITING_FOR_SCAN -> {
                        Text(
                            "使用 ${channel.name} 应用扫描此二维码",
                            color = AGIText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap!!.asImageBitmap(),
                                contentDescription = stringResource(R.string.qr_code),
                                modifier = Modifier.size(256.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(256.dp)
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(48.dp),
                                    strokeWidth = 4.dp,
                                    color = AGIPrimary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.waiting_scan),
                            color = AGIWarning,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = AGISurfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(stringResource(R.string.debug_info), color = AGITextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("Gateway: ${qrState.gatewayUrl}", color = AGITextSecondary, fontSize = 10.sp)
                                Text("Token: ${qrState.token.take(16)}...", color = AGITextSecondary, fontSize = 10.sp)
                                Text(stringResource(R.string.qr_expires, (qrState.expiresAt - System.currentTimeMillis()) / 1000), color = AGITextSecondary, fontSize = 10.sp)
                            }
                        }
                    }

                    QrStatus.SCANNED_WAITING_CONFIRM -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(48.dp),
                            strokeWidth = 4.dp,
                            color = AGIPrimary
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.qr_scanned_confirm),
                            color = AGIPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    QrStatus.CONNECTED -> {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = AGISuccess,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.pairing_success),
                            color = AGISuccess,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.account_connected, channel.name),
                            color = AGIText,
                            fontSize = 14.sp
                        )
                    }

                    QrStatus.EXPIRED -> {
                        Icon(
                            Icons.Filled.Error,
                            contentDescription = null,
                            tint = AGIError,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.qr_expired),
                            color = AGIError,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { onStartPairing(emptyMap()) },
                            colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.regenerate))
                        }
                    }

                    QrStatus.ERROR -> {
                        Icon(
                            Icons.Filled.Error,
                            contentDescription = null,
                            tint = AGIError,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.qr_generate_failed),
                            color = AGIError,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = AGISurfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(stringResource(R.string.error_details), color = AGITextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    qrState.errorMessage.ifEmpty { stringResource(R.string.unknown_error_check_log) },
                                    color = AGIError,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.tip_check_logcat),
                            color = AGITextSecondary,
                            fontSize = 10.sp
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { onStartPairing(emptyMap()) },
                            colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.retry))
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (qrState.status == QrStatus.CONNECTED) {
                Button(
                    onClick = { onConnected(qrState.token) },
                    colors = ButtonDefaults.buttonColors(containerColor = AGISuccess)
                ) {
                    Text(stringResource(R.string.done))
                }
            } else {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = AGISurfaceVariant)
                ) {
                    Text(stringResource(R.string.cancel_action))
                }
            }
        }
    )
}

@Composable
private fun WeixinQrDialog(
    qrState: WeixinQrState,
    onDismiss: () -> Unit,
    onStartLogin: () -> Unit
) {
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(qrState.qrcodeUrl) {
        if (qrState.qrcodeUrl.isNotEmpty()) {
            try {
                val writer = com.google.zxing.qrcode.QRCodeWriter()
                val hints = hashMapOf<com.google.zxing.EncodeHintType, Any>()
                hints[com.google.zxing.EncodeHintType.MARGIN] = 1
                val bitMatrix = writer.encode(qrState.qrcodeUrl, com.google.zxing.BarcodeFormat.QR_CODE, 512, 512, hints)
                val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.RGB_565)
                for (x in 0 until 512) {
                    for (y in 0 until 512) {
                        bitmap.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                    }
                }
                qrBitmap = bitmap
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("💬", fontSize = 24.sp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.wechat_qr_login), color = AGIPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (qrState.status) {
                    WeixinQrStatus.IDLE -> {
                        Text(
                            stringResource(R.string.wechat_scan_hint),
                            color = AGIText,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            stringResource(R.string.wechat_scan_confirm),
                            color = AGITextSecondary,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        Button(
                            onClick = { onStartLogin() },
                            colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.get_qr_code))
                        }
                    }

                    WeixinQrStatus.WAITING_FOR_SCAN -> {
                        Text(
                            stringResource(R.string.wechat_wait_scan),
                            color = AGIText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(16.dp))

                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap!!.asImageBitmap(),
                                contentDescription = stringResource(R.string.wechat_qr_desc),
                                modifier = Modifier.size(256.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(256.dp)
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(48.dp),
                                    strokeWidth = 4.dp,
                                    color = AGIPrimary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            qrState.message.ifEmpty { stringResource(R.string.wechat_waiting_scan) },
                            color = AGIWarning,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    WeixinQrStatus.SCANNED -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(48.dp),
                            strokeWidth = 4.dp,
                            color = AGIPrimary
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            qrState.message.ifEmpty { stringResource(R.string.wechat_scanned_confirm) },
                            color = AGIPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    WeixinQrStatus.CONNECTED -> {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = AGISuccess,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.wechat_login_success),
                            color = AGISuccess,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.wechat_account_connected),
                            color = AGIText,
                            fontSize = 14.sp
                        )
                    }

                    WeixinQrStatus.EXPIRED -> {
                        Icon(
                            Icons.Filled.Error,
                            contentDescription = null,
                            tint = AGIError,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.qr_expired),
                            color = AGIError,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { onStartLogin() },
                            colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.refetch_qr_code))
                        }
                    }

                    WeixinQrStatus.ERROR -> {
                        Icon(
                            Icons.Filled.Error,
                            contentDescription = null,
                            tint = AGIError,
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            stringResource(R.string.wechat_login_failed),
                            color = AGIError,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = AGISurfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(stringResource(R.string.error_details), color = AGITextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    qrState.errorMessage.ifEmpty { stringResource(R.string.unknown_error_check_log) },
                                    color = AGIError,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { onStartLogin() },
                            colors = ButtonDefaults.buttonColors(containerColor = AGIPrimary),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.retry))
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (qrState.status == WeixinQrStatus.CONNECTED) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = AGISuccess)
                ) {
                    Text(stringResource(R.string.done))
                }
            } else {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = AGISurfaceVariant)
                ) {
                    Text(stringResource(R.string.cancel_action))
                }
            }
        }
    )
}
