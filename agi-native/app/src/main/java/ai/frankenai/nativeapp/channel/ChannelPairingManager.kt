package ai.frankenai.nativeapp.channel

import android.content.Context
import org.json.JSONObject

object ChannelPairingManager {

    fun generatePairing(context: Context, platform: String, userId: String, userName: String): String {
        val store = PairingStore(context)
        val code = kotlinx.coroutines.runBlocking {
            store.generateCode(platform, userId, userName)
        }
        return if (code != null) {
            JSONObject().apply {
                put("success", true)
                put("code", code)
                put("platform", platform)
                put("user_id", userId)
                put("user_name", userName)
                put("expires_in", "1 hour")
            }.toString(2)
        } else {
            JSONObject().apply {
                put("success", false)
                put("error", "Failed to generate code. Platform may be locked out, rate limited, or have too many pending codes.")
            }.toString(2)
        }
    }

    fun approvePairing(context: Context, platform: String, code: String): String {
        val store = PairingStore(context)
        val result = kotlinx.coroutines.runBlocking {
            store.approveCode(platform, code)
        }
        return if (result != null) {
            JSONObject().apply {
                put("success", true)
                put("user_id", result.first)
                put("user_name", result.second)
                put("platform", platform)
                put("message", "User ${result.second} approved and added to allowlist")
            }.toString(2)
        } else {
            JSONObject().apply {
                put("success", false)
                put("error", "Invalid or expired pairing code")
            }.toString(2)
        }
    }

    fun revokeUser(context: Context, platform: String, userId: String): String {
        val store = PairingStore(context)
        val revoked = kotlinx.coroutines.runBlocking {
            store.revoke(platform, userId)
        }
        val policyManager = AccessPolicyManager(context)
        policyManager.removeAllowedUser(platform, userId)

        return if (revoked) {
            JSONObject().apply {
                put("success", true)
                put("user_id", userId)
                put("platform", platform)
                put("message", "User access revoked")
            }.toString(2)
        } else {
            JSONObject().apply {
                put("success", false)
                put("error", "User not found in approved list")
            }.toString(2)
        }
    }

    fun setAllowlist(context: Context, platform: String, userIds: String): String {
        val policyManager = AccessPolicyManager(context)
        val users = userIds.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        policyManager.setAllowedUsers(platform, users)
        policyManager.setDmPolicy(platform, DmPolicy.ALLOWLIST)

        return JSONObject().apply {
            put("success", true)
            put("platform", platform)
            put("allowed_users", users.size)
            put("users", users.joinToString(", "))
            put("policy", "allowlist")
        }.toString(2)
    }

    fun clearPending(context: Context, platform: String?): String {
        val store = PairingStore(context)
        val count = kotlinx.coroutines.runBlocking {
            store.clearPending(platform)
        }

        return JSONObject().apply {
            put("success", true)
            put("cleared", count)
            put("platform", platform ?: "all")
        }.toString(2)
    }

    fun listPending(context: Context, platform: String?): String {
        val store = PairingStore(context)
        val pending = kotlinx.coroutines.runBlocking {
            store.listPending(platform)
        }

        return if (pending.isEmpty()) {
            JSONObject().apply {
                put("success", true)
                put("pending", 0)
                put("message", "No pending pairing requests")
            }.toString(2)
        } else {
            val array = org.json.JSONArray()
            pending.forEach { req ->
                array.put(JSONObject().apply {
                    put("platform", req.platform)
                    put("code", req.code)
                    put("user_id", req.userId)
                    put("user_name", req.userName)
                    put("age_minutes", req.ageMinutes)
                })
            }
            JSONObject().apply {
                put("success", true)
                put("pending", pending.size)
                put("requests", array)
            }.toString(2)
        }
    }

    fun listApproved(context: Context, platform: String?): String {
        val store = PairingStore(context)
        val approved = kotlinx.coroutines.runBlocking {
            store.listApproved(platform)
        }

        return if (approved.isEmpty()) {
            JSONObject().apply {
                put("success", true)
                put("approved", 0)
                put("message", "No approved users")
            }.toString(2)
        } else {
            val array = org.json.JSONArray()
            approved.forEach { user ->
                array.put(JSONObject().apply {
                    put("user_id", user.userId)
                    put("user_name", user.userName)
                    put("approved_at", user.approvedAt)
                })
            }
            JSONObject().apply {
                put("success", true)
                put("approved", approved.size)
                put("users", array)
            }.toString(2)
        }
    }

    fun getPlatformStatus(context: Context, platform: String): String {
        val policyManager = AccessPolicyManager(context)
        val config = AccessPolicyManager.SUPPORTED_PLATFORMS[platform]

        return if (config == null) {
            JSONObject().apply {
                put("success", false)
                put("error", "Unsupported platform: $platform")
                put("supported", AccessPolicyManager.SUPPORTED_PLATFORMS.keys.sorted())
            }.toString(2)
        } else {
            val status = policyManager.getPlatformStatus(platform)
            val dmPolicy = policyManager.getDmPolicy(platform)
            val groupPolicy = policyManager.getGroupPolicy(platform)
            val allowedUsers = policyManager.getAllowedUsers(platform)

            JSONObject().apply {
                put("success", true)
                put("platform", platform)
                put("label", config.label)
                put("status", status)
                put("dm_policy", dmPolicy.name.lowercase())
                put("group_policy", groupPolicy.name.lowercase())
                put("supports_pairing", config.supportsPairing)
                put("requires_qr", config.requiresQr)
                put("allowed_users_count", allowedUsers.size)
                put("token_vars", config.tokenVars)
            }.toString(2)
        }
    }

    fun listAllPlatforms(context: Context): String {
        val policyManager = AccessPolicyManager(context)
        val array = org.json.JSONArray()

        AccessPolicyManager.SUPPORTED_PLATFORMS.forEach { (key, config) ->
            val status = policyManager.getPlatformStatus(key)
            array.put(JSONObject().apply {
                put("platform", key)
                put("label", config.label)
                put("emoji", config.emoji)
                put("status", status)
                put("supports_pairing", config.supportsPairing)
                put("requires_qr", config.requiresQr)
            })
        }

        return JSONObject().apply {
            put("success", true)
            put("platforms", array)
            put("total", AccessPolicyManager.SUPPORTED_PLATFORMS.size)
        }.toString(2)
    }
}
