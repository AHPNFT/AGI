package ai.frankenai.nativeapp.channel

import android.content.Context
import android.content.SharedPreferences
import android.util.Log

/**
 * Access Policy Manager
 *
 * Manages how unauthorized users are handled on each platform.
 *
 * Policy types:
 *   - DM policies: open, pairing, allowlist, owner
 *   - Group policies: open, mention, allowlist, disabled
 *
 * Resolution order for unauthorized DM behavior:
 *   1. Explicit per-platform policy override
 *   2. Global policy override
 *   3. When allowlist is configured, default to "ignore" (no pairing codes)
 *   4. No allowlist and no explicit config -> "pair" (open-gateway default)
 */

enum class DmPolicy {
    OPEN,       // Anyone can DM
    PAIRING,    // Unknown users get a pairing code
    ALLOWLIST,  // Only whitelisted users can DM
    OWNER       // Only the owner can DM
}

enum class GroupPolicy {
    OPEN,       // Anyone in group can interact
    MENTION,    // Only responds when mentioned
    ALLOWLIST,  // Only whitelisted users can interact
    DISABLED    // Bot ignores group messages
}

data class ChannelPolicy(
    val platform: String,
    val dmPolicy: DmPolicy = DmPolicy.PAIRING,
    val groupPolicy: GroupPolicy = GroupPolicy.MENTION,
    val allowedUsers: Set<String> = emptySet(),
    val unauthorizedDmBehavior: String = "pair" // "pair", "ignore", "reject"
)

class AccessPolicyManager(context: Context) {

    private val prefs: SharedPreferences = context.getSharedPreferences("channel_policies", Context.MODE_PRIVATE)

    companion object {
        private const val TAG = "AccessPolicy"

        // Platform to allowed users env var mapping (Hermes compatible)
        val PLATFORM_ALLOWED_USERS_MAP = mapOf(
            "telegram" to "TELEGRAM_ALLOWED_USERS",
            "discord" to "DISCORD_ALLOWED_USERS",
            "whatsapp" to "WHATSAPP_ALLOWED_USERS",
            "slack" to "SLACK_ALLOWED_USERS",
            "signal" to "SIGNAL_ALLOWED_USERS",
            "email" to "EMAIL_ALLOWED_USERS",
            "sms" to "SMS_ALLOWED_USERS",
            "mattermost" to "MATTERMOST_ALLOWED_USERS",
            "matrix" to "MATRIX_ALLOWED_USERS",
            "dingtalk" to "DINGTALK_ALLOWED_USERS",
            "feishu" to "FEISHU_ALLOWED_USERS",
            "wecom" to "WECOM_ALLOWED_USERS",
            "wecom_callback" to "WECOM_CALLBACK_ALLOWED_USERS",
            "weixin" to "WEIXIN_ALLOWED_USERS",
            "bluebubbles" to "BLUEBUBBLES_ALLOWED_USERS",
            "qqbot" to "QQ_ALLOWED_USERS"
        )

        // Supported platforms with their configuration requirements
        val SUPPORTED_PLATFORMS = mapOf(
            "weixin" to PlatformConfig(
                label = "微信",
                emoji = "💬",
                tokenVars = listOf("WEIXIN_BOT_TOKEN", "WEIXIN_BOT_ID"),
                allowListVar = "WEIXIN_ALLOWED_USERS",
                supportsPairing = true,
                requiresQr = true
            ),
            "telegram" to PlatformConfig(
                label = "Telegram",
                emoji = "📱",
                tokenVars = listOf("TELEGRAM_BOT_TOKEN"),
                allowListVar = "TELEGRAM_ALLOWED_USERS",
                supportsPairing = true
            )
        )
    }

    fun getDmPolicy(platform: String): DmPolicy {
        val policyStr = prefs.getString("dm_policy_$platform", "pairing") ?: "pairing"
        return runCatching { DmPolicy.valueOf(policyStr.uppercase()) }.getOrDefault(DmPolicy.PAIRING)
    }

    fun getGroupPolicy(platform: String): GroupPolicy {
        val policyStr = prefs.getString("group_policy_$platform", "mention") ?: "mention"
        return runCatching { GroupPolicy.valueOf(policyStr.uppercase()) }.getOrDefault(GroupPolicy.MENTION)
    }

    fun setDmPolicy(platform: String, policy: DmPolicy) {
        prefs.edit().putString("dm_policy_$platform", policy.name.lowercase()).apply()
        Log.i(TAG, "DM policy for $platform set to ${policy.name.lowercase()}")
    }

    fun setGroupPolicy(platform: String, policy: GroupPolicy) {
        prefs.edit().putString("group_policy_$platform", policy.name.lowercase()).apply()
        Log.i(TAG, "Group policy for $platform set to ${policy.name.lowercase()}")
    }

    fun getAllowedUsers(platform: String): Set<String> {
        return prefs.getStringSet("allowed_users_$platform", emptySet()) ?: emptySet()
    }

    fun setAllowedUsers(platform: String, users: Set<String>) {
        prefs.edit().putStringSet("allowed_users_$platform", users).apply()
        Log.i(TAG, "Allowed users for $platform updated: ${users.size} users")
    }

    fun addAllowedUser(platform: String, userId: String) {
        val current = getAllowedUsers(platform).toMutableSet()
        current.add(userId)
        setAllowedUsers(platform, current)
    }

    fun removeAllowedUser(platform: String, userId: String) {
        val current = getAllowedUsers(platform).toMutableSet()
        current.remove(userId)
        setAllowedUsers(platform, current)
    }

    fun isUserAllowed(platform: String, userId: String): Boolean {
        val policy = getDmPolicy(platform)
        return when (policy) {
            DmPolicy.OPEN -> true
            DmPolicy.OWNER -> userId == getOwnerUserId(platform)
            DmPolicy.ALLOWLIST -> getAllowedUsers(platform).contains(userId)
            DmPolicy.PAIRING -> {
                // Pairing mode: check if user is in approved list
                false // This will be checked by PairingStore.isApproved()
            }
        }
    }

    fun getUnauthorizedDmBehavior(platform: String, hasAllowlist: Boolean): String {
        val explicit = prefs.getString("unauthorized_dm_$platform", null)
        if (explicit != null) return explicit

        val global = prefs.getString("unauthorized_dm_global", null)
        if (global != null && global != "pair") return global

        if (hasAllowlist) return "ignore"

        return "pair"
    }

    fun setUnauthorizedDmBehavior(platform: String, behavior: String) {
        prefs.edit().putString("unauthorized_dm_$platform", behavior).apply()
        Log.i(TAG, "Unauthorized DM behavior for $platform set to $behavior")
    }

    fun getOwnerUserId(platform: String): String? {
        return prefs.getString("owner_id_$platform", null)
    }

    fun setOwnerUserId(platform: String, userId: String) {
        prefs.edit().putString("owner_id_$platform", userId).apply()
    }

    fun isPlatformConfigured(platform: String): Boolean {
        val config = SUPPORTED_PLATFORMS[platform] ?: return false
        return config.tokenVars.all { varName ->
            val envValue = getEnvVar(varName)
            !envValue.isNullOrEmpty()
        }
    }

    fun getPlatformStatus(platform: String): String {
        val config = SUPPORTED_PLATFORMS[platform] ?: return "unsupported"

        if (config.requiresQr) {
            val enabled = getEnvVar(config.tokenVars.firstOrNull() ?: "")
            if (enabled?.lowercase() == "true") {
                val sessionFile = android.os.Environment.getExternalStorageDirectory()
                if (sessionFile.exists()) return "configured + paired"
                return "enabled, not paired"
            }
            return "not configured"
        }

        val allConfigured = config.tokenVars.all { varName ->
            !getEnvVar(varName).isNullOrEmpty()
        }
        val anyConfigured = config.tokenVars.any { varName ->
            !getEnvVar(varName).isNullOrEmpty()
        }

        return when {
            allConfigured -> "configured"
            anyConfigured -> "partially configured"
            else -> "not configured"
        }
    }

    private fun getEnvVar(varName: String): String? {
        return System.getenv(varName)
    }
}

data class PlatformConfig(
    val label: String,
    val emoji: String,
    val tokenVars: List<String>,
    val allowListVar: String,
    val supportsPairing: Boolean = true,
    val requiresQr: Boolean = false
)
