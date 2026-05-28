package ai.frankenai.desktop.agent.context

import ai.frankenai.desktop.llm.ToolDefinition
import ai.frankenai.desktop.util.RuntimeLogger

object ToolSchemaOptimizer {

    private const val TAG = "ToolSchemaOptimizer"

    enum class ToolCategory {
        APP_MANAGEMENT, COMMUNICATION, SCREEN_CONTROL, SYSTEM_CONTROL,
        DEVICE_INFO, NAVIGATION, SHELL, PERMISSION, SCHEDULED_TASKS,
        MEMORY, CONTEXT_FILES, TASK_PLANNING, CODE_EXECUTION, WEB_SEARCH,
        DESKTOP, FILE_OPS, MODEL_MANAGEMENT
    }

    private val TOOL_CATEGORY_MAP = mapOf(
        "list_apps" to ToolCategory.APP_MANAGEMENT,
        "open_app" to ToolCategory.APP_MANAGEMENT,
        "open_app_by_name" to ToolCategory.APP_MANAGEMENT,
        "web_search" to ToolCategory.WEB_SEARCH,
        "web_fetch" to ToolCategory.WEB_SEARCH,
        "read_file" to ToolCategory.FILE_OPS,
        "write_file" to ToolCategory.FILE_OPS,
        "list_directory" to ToolCategory.FILE_OPS,
        "delete_file" to ToolCategory.FILE_OPS,
        "move_file" to ToolCategory.FILE_OPS,
        "execute_command" to ToolCategory.SHELL,
        "execute_code" to ToolCategory.CODE_EXECUTION,
        "get_system_info" to ToolCategory.SYSTEM_CONTROL,
        "get_device_info" to ToolCategory.DEVICE_INFO,
        "set_volume" to ToolCategory.SYSTEM_CONTROL,
        "set_brightness" to ToolCategory.SYSTEM_CONTROL,
        "take_screenshot" to ToolCategory.SCREEN_CONTROL,
        "show_notification" to ToolCategory.DESKTOP,
        "set_clipboard" to ToolCategory.DESKTOP,
        "todo_add" to ToolCategory.TASK_PLANNING,
        "todo_list" to ToolCategory.TASK_PLANNING,
        "todo_remove" to ToolCategory.TASK_PLANNING,
        "memory_save" to ToolCategory.MEMORY,
        "memory_recall" to ToolCategory.MEMORY,
        "memory_delete" to ToolCategory.MEMORY,
        "context_add" to ToolCategory.CONTEXT_FILES,
        "context_list" to ToolCategory.CONTEXT_FILES,
        "context_remove" to ToolCategory.CONTEXT_FILES,
        "cron_add" to ToolCategory.SCHEDULED_TASKS,
        "cron_list" to ToolCategory.SCHEDULED_TASKS,
        "cron_remove" to ToolCategory.SCHEDULED_TASKS,
        "tool_permission_allow" to ToolCategory.PERMISSION,
        "tool_permission_deny" to ToolCategory.PERMISSION,
        "list_cloud_models" to ToolCategory.MODEL_MANAGEMENT,
        "switch_cloud_provider" to ToolCategory.MODEL_MANAGEMENT
    )

    private val RELEVANCE_KEYWORDS = mapOf(
        ToolCategory.APP_MANAGEMENT to listOf("app", "application", "program", "software", "launch", "open", "install"),
        ToolCategory.WEB_SEARCH to listOf("search", "web", "internet", "find", "lookup", "google", "browse"),
        ToolCategory.FILE_OPS to listOf("file", "read", "write", "directory", "folder", "document", "save", "load"),
        ToolCategory.SHELL to listOf("command", "shell", "terminal", "cmd", "bash", "execute", "run"),
        ToolCategory.CODE_EXECUTION to listOf("code", "script", "python", "javascript", "compute", "calculate"),
        ToolCategory.SYSTEM_CONTROL to listOf("system", "volume", "brightness", "settings", "configure"),
        ToolCategory.DESKTOP to listOf("desktop", "window", "screen", "clipboard", "notification"),
        ToolCategory.TASK_PLANNING to listOf("task", "todo", "plan", "schedule", "remind"),
        ToolCategory.MEMORY to listOf("memory", "remember", "recall", "forget", "note"),
        ToolCategory.CONTEXT_FILES to listOf("context", "reference", "knowledge", "document"),
        ToolCategory.SCHEDULED_TASKS to listOf("cron", "schedule", "timer", "periodic", "recurring"),
        ToolCategory.PERMISSION to listOf("permission", "allow", "deny", "security", "access"),
        ToolCategory.MODEL_MANAGEMENT to listOf("model", "provider", "switch", "llm", "engine")
    )

    fun selectRelevantTools(
        allTools: List<ToolDefinition>,
        recentMessages: List<String>,
        maxTools: Int = 20
    ): List<ToolDefinition> {
        if (allTools.size <= maxTools) return allTools

        val recentText = recentMessages.takeLast(5).joinToString(" ").lowercase()
        val categoryScores = mutableMapOf<ToolCategory, Int>()

        for ((category, keywords) in RELEVANCE_KEYWORDS) {
            var score = 0
            for (keyword in keywords) {
                if (keyword in recentText) score += 2
            }
            categoryScores[category] = score
        }

        categoryScores[ToolCategory.SHELL] = (categoryScores[ToolCategory.SHELL] ?: 0) + 1
        categoryScores[ToolCategory.FILE_OPS] = (categoryScores[ToolCategory.FILE_OPS] ?: 0) + 1
        categoryScores[ToolCategory.WEB_SEARCH] = (categoryScores[ToolCategory.WEB_SEARCH] ?: 0) + 1

        val scoredTools = allTools.map { tool ->
            val category = TOOL_CATEGORY_MAP[tool.name] ?: ToolCategory.SYSTEM_CONTROL
            val score = categoryScores[category] ?: 0
            tool to score
        }.sortedByDescending { it.second }

        return scoredTools.take(maxTools).map { it.first }
    }

    fun buildCompactToolList(tools: List<ToolDefinition>): String {
        return tools.joinToString("\n") { tool ->
            val params = if (tool.parameters.isEmpty()) "" else
                tool.parameters.entries.joinToString(", ") { "${it.key}: ${it.value.type}" }
            "- ${tool.name}($params): ${tool.description}"
        }
    }
}
