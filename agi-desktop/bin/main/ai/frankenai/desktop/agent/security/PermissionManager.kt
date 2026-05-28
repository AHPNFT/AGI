package ai.frankenai.desktop.agent.security

import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class PermissionManager(private val workspaceDir: File) {

    companion object {
        private const val TAG = "PermissionManager"

        val PERMISSION_CATEGORIES = mapOf(
            "shell" to listOf("execute_command", "execute_code"),
            "files" to listOf("read_file", "write_file", "delete_file", "move_file", "list_directory"),
            "web" to listOf("web_search", "web_fetch"),
            "desktop" to listOf("open_app", "take_screenshot", "set_clipboard", "show_notification", "set_volume", "set_brightness"),
            "system" to listOf("get_system_info", "get_device_info"),
            "memory" to listOf("memory_save", "memory_recall", "memory_delete"),
            "scheduler" to listOf("cron_add", "cron_list", "cron_remove"),
            "network" to listOf("web_search", "web_fetch")
        )
    }

    enum class PermissionState {
        ALLOW,
        DENY,
        ASK
    }

    private val permissions = ConcurrentHashMap<String, PermissionState>()
    private val permissionFile = File(workspaceDir, "permissions.json")

    init {
        loadPermissions()
        setDefaults()
    }

    fun setPermission(toolName: String, state: PermissionState) {
        permissions[toolName] = state
        savePermissions()
        RuntimeLogger.i(TAG, "Permission set: $toolName â†?$state")
    }

    fun getPermission(toolName: String): PermissionState {
        return permissions[toolName] ?: PermissionState.ASK
    }

    fun checkPermission(toolName: String): Boolean {
        val state = getPermission(toolName)
        return state == PermissionState.ALLOW
    }

    fun needsApproval(toolName: String): Boolean {
        return getPermission(toolName) == PermissionState.ASK
    }

    fun getAllPermissions(): Map<String, PermissionState> = permissions.toMap()

    fun resetToDefaults() {
        permissions.clear()
        setDefaults()
        savePermissions()
    }

    private fun setDefaults() {
        val safeDefaults = mapOf(
            "get_system_info" to PermissionState.ALLOW,
            "get_device_info" to PermissionState.ALLOW,
            "list_directory" to PermissionState.ALLOW,
            "read_file" to PermissionState.ALLOW,
            "web_search" to PermissionState.ALLOW,
            "web_fetch" to PermissionState.ALLOW,
            "memory_save" to PermissionState.ALLOW,
            "memory_recall" to PermissionState.ALLOW,
            "cron_list" to PermissionState.ALLOW
        )
        for ((tool, state) in safeDefaults) {
            if (!permissions.containsKey(tool)) {
                permissions[tool] = state
            }
        }
    }

    private fun savePermissions() {
        try {
            val json = buildString {
                appendLine("{")
                val entries = permissions.entries.toList()
                entries.forEachIndexed { index, (tool, state) ->
                    appendLine("  \"$tool\": \"${state.name}\"${if (index < entries.size - 1) "," else ""}")
                }
                appendLine("}")
            }
            permissionFile.writeText(json)
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to save permissions: ${e.message}")
        }
    }

    private fun loadPermissions() {
        if (!permissionFile.exists()) return
        try {
            val content = permissionFile.readText()
            val regex = Regex(""""([^"]+)"\s*:\s*"([^"]+)"""")
            regex.findAll(content).forEach { match ->
                val tool = match.groupValues[1]
                val state = try { PermissionState.valueOf(match.groupValues[2]) } catch (_: Exception) { PermissionState.ASK }
                permissions[tool] = state
            }
            RuntimeLogger.i(TAG, "Loaded ${permissions.size} permissions")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to load permissions: ${e.message}")
        }
    }
}
