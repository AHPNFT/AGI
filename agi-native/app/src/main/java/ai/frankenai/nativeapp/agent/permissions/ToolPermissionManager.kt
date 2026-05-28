package ai.frankenai.nativeapp.agent.permissions

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ToolPermissionLevel {
    AUTO_ALLOW,
    REQUIRE_CONFIRM,
    DENY
}

@Serializable
data class ToolPermissionRule(
    val toolName: String,
    val level: String = "auto_allow",
    val reason: String = "",
    val createdAt: String = "",
    val confirmedBy: String = "system"
)

@Serializable
data class PermissionAuditLog(
    val id: String,
    val toolName: String,
    val arguments: String,
    val level: String,
    val action: String,
    val timestamp: String
)

class ToolPermissionManager(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    private val permDir = File(context.filesDir, "permissions").apply { mkdirs() }
    private val rulesFile = File(permDir, "tool_rules.json")
    private val auditFile = File(permDir, "audit_log.json")
    private val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    private val defaultRules = mapOf(
        "call_phone" to "require_confirm",
        "send_sms" to "require_confirm",
        "shell_exec" to "require_confirm",
        "adb_shell" to "require_confirm",
        "adb_install" to "deny",
        "adb_uninstall" to "deny",
        "adb_grant_permission" to "require_confirm",
        "set_brightness" to "auto_allow",
        "set_volume" to "auto_allow",
        "open_app_by_name" to "auto_allow",
        "open_url" to "auto_allow",
        "list_installed_apps" to "auto_allow",
        "search_contacts" to "auto_allow",
        "get_battery_info" to "auto_allow",
        "get_device_info" to "auto_allow",
        "get_location" to "require_confirm",
        "take_screenshot" to "require_confirm",
        "screen_click" to "auto_allow",
        "screen_swipe" to "auto_allow",
        "set_alarm" to "auto_allow",
        "set_timer" to "auto_allow",
        "toggle_flashlight" to "auto_allow",
        "play_media" to "auto_allow",
        "go_home" to "auto_allow",
        "go_back" to "auto_allow",
        "create_contact" to "require_confirm",
        "vibrate" to "auto_allow",
        "share_text" to "auto_allow",
        "show_toast" to "auto_allow"
    )

    fun getRules(): List<ToolPermissionRule> {
        val saved = try {
            if (rulesFile.exists()) {
                json.decodeFromString<List<ToolPermissionRule>>(rulesFile.readText())
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        if (saved.isEmpty()) {
            val defaults = defaultRules.map { (tool, level) ->
                ToolPermissionRule(
                    toolName = tool,
                    level = level,
                    reason = "default",
                    createdAt = dateTimeFormat.format(Date())
                )
            }
            saveRules(defaults)
            return defaults
        }
        return saved
    }

    private fun saveRules(rules: List<ToolPermissionRule>) {
        try {
            rulesFile.writeText(json.encodeToString(ListSerializer(ToolPermissionRule.serializer()), rules))
        } catch (_: Exception) {}
    }

    fun setRule(toolName: String, level: ToolPermissionLevel, reason: String = "") {
        val rules = getRules().toMutableList()
        val existing = rules.indexOfFirst { it.toolName == toolName }
        val rule = ToolPermissionRule(
            toolName = toolName,
            level = level.name.lowercase(),
            reason = reason,
            createdAt = dateTimeFormat.format(Date())
        )
        if (existing >= 0) {
            rules[existing] = rule
        } else {
            rules.add(rule)
        }
        saveRules(rules)
    }

    fun checkPermission(toolName: String): ToolPermissionLevel {
        val rules = getRules()
        val rule = rules.find { it.toolName == toolName }
        if (rule != null) {
            return when (rule.level) {
                "auto_allow" -> ToolPermissionLevel.AUTO_ALLOW
                "require_confirm" -> ToolPermissionLevel.REQUIRE_CONFIRM
                "deny" -> ToolPermissionLevel.DENY
                else -> ToolPermissionLevel.AUTO_ALLOW
            }
        }
        return ToolPermissionLevel.REQUIRE_CONFIRM
    }

    fun logAudit(toolName: String, arguments: String, level: ToolPermissionLevel, action: String) {
        try {
            val logs = getAuditLogs().toMutableList()
            logs.add(PermissionAuditLog(
                id = "audit_${System.currentTimeMillis()}",
                toolName = toolName,
                arguments = arguments.take(200),
                level = level.name,
                action = action,
                timestamp = dateTimeFormat.format(Date())
            ))
            if (logs.size > 500) {
                saveAuditLogs(logs.takeLast(500))
            } else {
                saveAuditLogs(logs)
            }
        } catch (_: Exception) {}
    }

    fun getAuditLogs(): List<PermissionAuditLog> {
        return try {
            if (auditFile.exists()) {
                json.decodeFromString<List<PermissionAuditLog>>(auditFile.readText())
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveAuditLogs(logs: List<PermissionAuditLog>) {
        try {
            auditFile.writeText(json.encodeToString(ListSerializer(PermissionAuditLog.serializer()), logs))
        } catch (_: Exception) {}
    }

    fun getPermissionSummary(): Map<String, Int> {
        val rules = getRules()
        return mapOf(
            "auto_allow" to rules.count { it.level == "auto_allow" },
            "require_confirm" to rules.count { it.level == "require_confirm" },
            "deny" to rules.count { it.level == "deny" }
        )
    }
}
