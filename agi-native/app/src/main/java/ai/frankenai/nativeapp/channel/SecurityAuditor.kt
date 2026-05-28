package ai.frankenai.nativeapp.channel

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Date

data class SecurityFinding(
    val id: String,
    val severity: Severity,
    val title: String,
    val detail: String,
    val remediation: String? = null,
    val channel: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)

enum class Severity {
    INFO, WARN, CRITICAL
}

data class ChannelSecurityState(
    val channel: String,
    val dmPolicy: ai.frankenai.nativeapp.channel.DmPolicy = ai.frankenai.nativeapp.channel.DmPolicy.PAIRING,
    val allowFrom: List<String> = emptyList(),
    val hasWildcard: Boolean = false,
    val pendingPairingCount: Int = 0,
    val isConnected: Boolean = false,
    val lastAuditTime: Long = 0
)

interface SecurityAuditor {
    fun auditChannel(channel: String, config: Map<String, Any>): List<SecurityFinding>
    fun getChannelSecurityState(channel: String): ChannelSecurityState
    fun getAllSecurityStates(): List<ChannelSecurityState>
    fun runFullAudit(): List<SecurityFinding>
    val securityFindings: StateFlow<List<SecurityFinding>>
}

class ChannelSecurityAuditor(private val context: Context) : SecurityAuditor {
    
    private val _securityFindings = MutableStateFlow<List<SecurityFinding>>(emptyList())
    override val securityFindings: StateFlow<List<SecurityFinding>> = _securityFindings.asStateFlow()
    
    private val channelStates = mutableMapOf<String, ChannelSecurityState>()
    
    companion object {
        private const val TAG = "ChannelSecurityAuditor"
        private const val MAX_PENDING_PAIRING = 3
    }
    
    override fun auditChannel(channel: String, config: Map<String, Any>): List<SecurityFinding> {
        val findings = mutableListOf<SecurityFinding>()
        
        val dmPolicy = when (config["dmPolicy"]) {
            "open" -> ai.frankenai.nativeapp.channel.DmPolicy.OPEN
            "disabled" -> ai.frankenai.nativeapp.channel.DmPolicy.OWNER
            else -> ai.frankenai.nativeapp.channel.DmPolicy.PAIRING
        }
        
        val allowFrom = (config["allowFrom"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
        val hasWildcard = allowFrom.contains("*")
        val isConnected = config["isConnected"] as? Boolean ?: false
        val pendingCount = config["pendingPairingCount"] as? Int ?: 0
        
        val state = ChannelSecurityState(
            channel = channel,
            dmPolicy = dmPolicy,
            allowFrom = allowFrom,
            hasWildcard = hasWildcard,
            pendingPairingCount = pendingCount,
            isConnected = isConnected,
            lastAuditTime = System.currentTimeMillis()
        )
        channelStates[channel] = state
        
        if (hasWildcard) {
            findings.add(
                SecurityFinding(
                    id = "channels.$channel.allowFrom.wildcard",
                    severity = Severity.CRITICAL,
                    title = "$channel 允许列表包含通配�?,
                    detail = "$channel �?allowFrom 包含 \"*\"，允许任何用户访�?,
                    remediation = "�?allowFrom 中移�?\"*\"，使用明确的用户 ID",
                    channel = channel
                )
            )
        }
        
        if (dmPolicy == ai.frankenai.nativeapp.channel.DmPolicy.OPEN && !hasWildcard && allowFrom.isEmpty()) {
            findings.add(
                SecurityFinding(
                    id = "channels.$channel.dmPolicy.open_no_allowlist",
                    severity = Severity.WARN,
                    title = "$channel 开放访问但无允许列�?,
                    detail = "$channel 设置为开放访问，但没有配置允许列�?,
                    remediation = "配置 allowFrom 或切换到 pairing 模式",
                    channel = channel
                )
            )
        }
        
        if (dmPolicy == ai.frankenai.nativeapp.channel.DmPolicy.PAIRING && pendingCount > MAX_PENDING_PAIRING) {
            findings.add(
                SecurityFinding(
                    id = "channels.$channel.pairing.excess_pending",
                    severity = Severity.WARN,
                    title = "$channel 待处理配对请求过�?,
                    detail = "$channel �?$pendingCount 个待处理配对请求，超过限�?$MAX_PENDING_PAIRING",
                    remediation = "批准或拒绝多余的配对请求",
                    channel = channel
                )
            )
        }
        
        if (!isConnected && dmPolicy != ai.frankenai.nativeapp.channel.DmPolicy.OWNER) {
            findings.add(
                SecurityFinding(
                    id = "channels.$channel.not_connected",
                    severity = Severity.INFO,
                    title = "$channel 未连�?,
                    detail = "$channel 配置了但未建立连�?,
                    remediation = "检查渠道配置并重新连接",
                    channel = channel
                )
            )
        }
        
        if (allowFrom.isEmpty() && dmPolicy == ai.frankenai.nativeapp.channel.DmPolicy.PAIRING) {
            findings.add(
                SecurityFinding(
                    id = "channels.$channel.allowFrom.empty",
                    severity = Severity.INFO,
                    title = "$channel 允许列表为空",
                    detail = "$channel 使用配对模式，但还没有批准任何用�?,
                    remediation = "通过配对流程批准用户",
                    channel = channel
                )
            )
        }
        
        Log.d(TAG, "Audit completed for $channel: ${findings.size} findings")
        return findings
    }
    
    override fun getChannelSecurityState(channel: String): ChannelSecurityState {
        return channelStates[channel] ?: ChannelSecurityState(channel = channel)
    }
    
    override fun getAllSecurityStates(): List<ChannelSecurityState> {
        return channelStates.values.toList()
    }
    
    override fun runFullAudit(): List<SecurityFinding> {
        val allFindings = mutableListOf<SecurityFinding>()
        
        val botManager = ChannelBotManager(context)
        val connectionStates = botManager.getConnectionStates()
        
        for ((channel, state) in connectionStates) {
            val config = mapOf(
                "dmPolicy" to state.dmPolicy,
                "allowFrom" to state.allowFrom,
                "isConnected" to state.isConnected,
                "pendingPairingCount" to state.pendingPairingCount
            )
            allFindings.addAll(auditChannel(channel, config))
        }
        
        _securityFindings.value = allFindings.sortedByDescending { it.severity.ordinal }
        return allFindings
    }
    
    fun updateChannelState(channel: String, updates: Map<String, Any>) {
        val currentState = channelStates[channel] ?: ChannelSecurityState(channel = channel)
        val newState = currentState.copy(
            dmPolicy = updates["dmPolicy"] as? DmPolicy ?: currentState.dmPolicy,
            allowFrom = updates["allowFrom"] as? List<String> ?: currentState.allowFrom,
            hasWildcard = updates["hasWildcard"] as? Boolean ?: currentState.allowFrom.contains("*"),
            pendingPairingCount = updates["pendingPairingCount"] as? Int ?: currentState.pendingPairingCount,
            isConnected = updates["isConnected"] as? Boolean ?: currentState.isConnected,
            lastAuditTime = System.currentTimeMillis()
        )
        channelStates[channel] = newState
    }
}
