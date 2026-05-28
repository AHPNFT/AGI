package ai.frankenai.nativeapp.agent.context

import ai.frankenai.nativeapp.llm.ToolDefinition
import ai.frankenai.nativeapp.util.RuntimeLogger

/**
 * 工具 Schema 按需注入优化�?- 学习�?OpenClaw 的技能按需加载机制
 * 
 * 核心思想�?
 * - 系统提示仅含工具列表（名�?简短描述），不注入完整 schema
 * - 根据对话上下文动态选择最相关的工具定义注�?
 * - 减少上下文窗口占用，提升可用空间
 */
object ToolSchemaOptimizer {

    private const val TAG = "ToolSchemaOptimizer"

    // 工具类别定义
    enum class ToolCategory {
        APP_MANAGEMENT,      // 应用管理
        COMMUNICATION,       // 通讯（电�?短信�?
        SCREEN_CONTROL,      // 屏幕操控
        SYSTEM_CONTROL,      // 系统控制
        DEVICE_INFO,         // 设备信息
        NAVIGATION,          // 系统导航
        SHELL_ADB,          // Shell/ADB
        PERMISSION,          // 权限管理
        SCHEDULED_TASKS,     // 定时任务
        MEMORY,              // 记忆系统
        CONTEXT_FILES,       // 上下文文�?
        TASK_PLANNING,       // 任务规划
        CODE_EXECUTION,      // 代码执行
        SUB_AGENT,           // 子代�?
        WEB_SEARCH           // 网络搜索
    }

    // 工具类别映射
    private val TOOL_CATEGORY_MAP = mapOf(
        // 应用管理
        "list_installed_apps" to ToolCategory.APP_MANAGEMENT,
        "open_app_by_name" to ToolCategory.APP_MANAGEMENT,
        "open_app" to ToolCategory.APP_MANAGEMENT,

        // 通讯
        "call_phone" to ToolCategory.COMMUNICATION,
        "send_sms" to ToolCategory.COMMUNICATION,
        "search_contacts" to ToolCategory.COMMUNICATION,
        "create_contact" to ToolCategory.COMMUNICATION,

        // 屏幕操控
        "get_screen_info" to ToolCategory.SCREEN_CONTROL,
        "take_screenshot" to ToolCategory.SCREEN_CONTROL,
        "screen_click" to ToolCategory.SCREEN_CONTROL,
        "screen_swipe" to ToolCategory.SCREEN_CONTROL,
        "click_on_text" to ToolCategory.SCREEN_CONTROL,

        // 系统控制
        "set_volume" to ToolCategory.SYSTEM_CONTROL,
        "set_brightness" to ToolCategory.SYSTEM_CONTROL,
        "toggle_flashlight" to ToolCategory.SYSTEM_CONTROL,
        "set_alarm" to ToolCategory.SYSTEM_CONTROL,
        "play_media" to ToolCategory.SYSTEM_CONTROL,

        // 设备信息
        "get_battery_info" to ToolCategory.DEVICE_INFO,
        "get_device_info" to ToolCategory.DEVICE_INFO,
        "get_location" to ToolCategory.DEVICE_INFO,

        // 系统导航
        "go_home" to ToolCategory.NAVIGATION,
        "go_back" to ToolCategory.NAVIGATION,
        "open_recent_apps" to ToolCategory.NAVIGATION,
        "open_notifications" to ToolCategory.NAVIGATION,
        "open_quick_settings" to ToolCategory.NAVIGATION,

        // Shell/ADB
        "shell_exec" to ToolCategory.SHELL_ADB,
        "adb_connect" to ToolCategory.SHELL_ADB,
        "adb_shell" to ToolCategory.SHELL_ADB,
        "adb_tap" to ToolCategory.SHELL_ADB,
        "adb_swipe" to ToolCategory.SHELL_ADB,
        "adb_input_text" to ToolCategory.SHELL_ADB,
        "adb_keyevent" to ToolCategory.SHELL_ADB,
        "adb_screencap" to ToolCategory.SHELL_ADB,
        "adb_dump_ui" to ToolCategory.SHELL_ADB,

        // 权限管理
        "check_permission" to ToolCategory.PERMISSION,
        "auto_grant_permission" to ToolCategory.PERMISSION,

        // 定时任务
        "cron_create" to ToolCategory.SCHEDULED_TASKS,
        "cron_list" to ToolCategory.SCHEDULED_TASKS,
        "cron_delete" to ToolCategory.SCHEDULED_TASKS,
        "cron_toggle" to ToolCategory.SCHEDULED_TASKS,
        "cron_results" to ToolCategory.SCHEDULED_TASKS,

        // 记忆系统
        "memory" to ToolCategory.MEMORY,
        "session_search" to ToolCategory.MEMORY,

        // 上下文文�?
        "context_add" to ToolCategory.CONTEXT_FILES,
        "context_list" to ToolCategory.CONTEXT_FILES,
        "context_remove" to ToolCategory.CONTEXT_FILES,

        // 任务规划
        "todo_create" to ToolCategory.TASK_PLANNING,
        "todo_update" to ToolCategory.TASK_PLANNING,
        "todo_list" to ToolCategory.TASK_PLANNING,
        "todo_complete" to ToolCategory.TASK_PLANNING,

        // 代码执行
        "execute_code" to ToolCategory.CODE_EXECUTION,

        // 子代�?
        "delegate_task" to ToolCategory.SUB_AGENT,

        // 网络搜索
        "web_search" to ToolCategory.WEB_SEARCH,
        "web_fetch" to ToolCategory.WEB_SEARCH,
        "web_search_and_fetch" to ToolCategory.WEB_SEARCH
    )

    // 关键词到工具类别的映�?
    private val KEYWORD_CATEGORY_MAP = mapOf(
        "打开" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.NAVIGATION, ToolCategory.SCREEN_CONTROL),
        "app" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL),
        "应用" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL),
        "电话" to listOf(ToolCategory.COMMUNICATION),
        "call" to listOf(ToolCategory.COMMUNICATION),
        "短信" to listOf(ToolCategory.COMMUNICATION),
        "sms" to listOf(ToolCategory.COMMUNICATION),
        "联系�? to listOf(ToolCategory.COMMUNICATION),
        "contact" to listOf(ToolCategory.COMMUNICATION),
        "屏幕" to listOf(ToolCategory.SCREEN_CONTROL),
        "screen" to listOf(ToolCategory.SCREEN_CONTROL),
        "点击" to listOf(ToolCategory.SCREEN_CONTROL),
        "click" to listOf(ToolCategory.SCREEN_CONTROL),
        "滑动" to listOf(ToolCategory.SCREEN_CONTROL),
        "swipe" to listOf(ToolCategory.SCREEN_CONTROL),
        "音量" to listOf(ToolCategory.SYSTEM_CONTROL),
        "volume" to listOf(ToolCategory.SYSTEM_CONTROL),
        "亮度" to listOf(ToolCategory.SYSTEM_CONTROL),
        "brightness" to listOf(ToolCategory.SYSTEM_CONTROL),
        "电池" to listOf(ToolCategory.DEVICE_INFO),
        "battery" to listOf(ToolCategory.DEVICE_INFO),
        "设备" to listOf(ToolCategory.DEVICE_INFO),
        "device" to listOf(ToolCategory.DEVICE_INFO),
        "位置" to listOf(ToolCategory.DEVICE_INFO, ToolCategory.NAVIGATION),
        "location" to listOf(ToolCategory.DEVICE_INFO),
        "home" to listOf(ToolCategory.NAVIGATION),
        "返回" to listOf(ToolCategory.NAVIGATION),
        "back" to listOf(ToolCategory.NAVIGATION),
        "shell" to listOf(ToolCategory.SHELL_ADB),
        "adb" to listOf(ToolCategory.SHELL_ADB),
        "命令" to listOf(ToolCategory.SHELL_ADB),
        "command" to listOf(ToolCategory.SHELL_ADB),
        "权限" to listOf(ToolCategory.PERMISSION),
        "permission" to listOf(ToolCategory.PERMISSION),
        "定时" to listOf(ToolCategory.SCHEDULED_TASKS),
        "cron" to listOf(ToolCategory.SCHEDULED_TASKS),
        "schedule" to listOf(ToolCategory.SCHEDULED_TASKS),
        "记忆" to listOf(ToolCategory.MEMORY),
        "memory" to listOf(ToolCategory.MEMORY),
        "搜索" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB, ToolCategory.MEMORY, ToolCategory.WEB_SEARCH),
        "search" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB, ToolCategory.MEMORY, ToolCategory.WEB_SEARCH),
        "查找" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB, ToolCategory.MEMORY, ToolCategory.WEB_SEARCH),
        "find" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB, ToolCategory.MEMORY, ToolCategory.WEB_SEARCH),
        "�? to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB),
        "购物" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB),
        "淘宝" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB),
        "京东" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB),
        "抖音" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB),
        "微信" to listOf(ToolCategory.APP_MANAGEMENT, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB),
        "上下�? to listOf(ToolCategory.CONTEXT_FILES),
        "context" to listOf(ToolCategory.CONTEXT_FILES),
        "任务" to listOf(ToolCategory.TASK_PLANNING, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB),
        "todo" to listOf(ToolCategory.TASK_PLANNING, ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB),
        "代码" to listOf(ToolCategory.CODE_EXECUTION),
        "code" to listOf(ToolCategory.CODE_EXECUTION),
        "脚本" to listOf(ToolCategory.CODE_EXECUTION),
        "script" to listOf(ToolCategory.CODE_EXECUTION),
        "子代�? to listOf(ToolCategory.SUB_AGENT),
        "delegate" to listOf(ToolCategory.SUB_AGENT),
        "网络" to listOf(ToolCategory.WEB_SEARCH),
        "web" to listOf(ToolCategory.WEB_SEARCH),
        "输入" to listOf(ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB),
        "输入�? to listOf(ToolCategory.SHELL_ADB),
        "操作" to listOf(ToolCategory.SCREEN_CONTROL, ToolCategory.SHELL_ADB, ToolCategory.NAVIGATION),
        "执行" to listOf(ToolCategory.SHELL_ADB, ToolCategory.CODE_EXECUTION),
        "运行" to listOf(ToolCategory.SHELL_ADB, ToolCategory.CODE_EXECUTION),
        "安装" to listOf(ToolCategory.SHELL_ADB, ToolCategory.APP_MANAGEMENT),
        "卸载" to listOf(ToolCategory.SHELL_ADB, ToolCategory.APP_MANAGEMENT)
    )

    /**
     * 根据用户消息动态选择相关工具
     * 
     * @param userMessage 用户消息
     * @param allTools 所有可用工�?
     * @param maxTools 最大注入工具数
     * @return 相关工具列表
     */
    fun selectRelevantTools(
        userMessage: String,
        allTools: List<ToolDefinition>,
        maxTools: Int = 20
    ): List<ToolDefinition> {
        val messageLower = userMessage.lowercase()

        val matchedCategories = mutableSetOf<ToolCategory>()
        KEYWORD_CATEGORY_MAP.forEach { (keyword, categories) ->
            if (messageLower.contains(keyword)) {
                matchedCategories.addAll(categories)
            }
        }

        val relevantTools = mutableListOf<ToolDefinition>()
        val addedNames = mutableSetOf<String>()

        allTools.forEach { tool ->
            val category = TOOL_CATEGORY_MAP[tool.name]
            if (category != null && category in matchedCategories && tool.name !in addedNames) {
                relevantTools.add(tool)
                addedNames.add(tool.name)
            }
        }

        val alwaysIncludeTools = listOf(
            "open_app_by_name", "list_installed_apps",
            "get_screen_info", "screen_click", "screen_swipe", "click_on_text",
            "go_home", "go_back",
            "shell_exec", "adb_tap", "adb_input_text", "adb_keyevent",
            "memory"
        )
        alwaysIncludeTools.forEach { name ->
            if (name !in addedNames) {
                allTools.find { it.name == name }?.let {
                    relevantTools.add(it)
                    addedNames.add(name)
                }
            }
        }

        if (relevantTools.size < maxTools) {
            val commonTools = listOf(
                "search_contacts", "take_screenshot",
                "screen_long_click", "adb_swipe", "adb_shell", "adb_screencap", "adb_dump_ui"
            )
            commonTools.forEach { name ->
                if (name !in addedNames) {
                    allTools.find { it.name == name }?.let {
                        relevantTools.add(it)
                        addedNames.add(name)
                    }
                }
            }
        }

        return relevantTools.take(maxTools)
    }

    /**
     * 生成工具列表文本（仅名称+简短描述，用于系统提示�?
     */
    fun generateToolListText(tools: List<ToolDefinition>): String {
        return buildString {
            appendLine("=== 可用工具 ===")
            tools.forEach { tool ->
                appendLine("- ${tool.name}: ${tool.description.take(80)}")
            }
        }
    }

    /**
     * 生成完整工具 Schema（用�?LLM 工具调用�?
     */
    fun generateFullToolSchema(tools: List<ToolDefinition>): String {
        return buildString {
            tools.forEach { tool ->
                appendLine("Tool: ${tool.name}")
                appendLine("Description: ${tool.description}")
                if (tool.parameters.isNotEmpty()) {
                    appendLine("Parameters:")
                    tool.parameters.forEach { (key, param) ->
                        appendLine("  - $key (${param.type})${if (param.required) "" else ", optional"}: ${param.description}")
                    }
                }
                appendLine()
            }
        }
    }

    /**
     * 估算工具 Schema �?token �?
     */
    fun estimateToolSchemaTokens(tools: List<ToolDefinition>): Int {
        return tools.sumOf { tool ->
            TokenEstimator.estimateToolSchemaTokens(
                tool.name,
                tool.description,
                tool.parameters.mapValues { it.value.toString() }
            )
        }
    }

    /**
     * 获取上下文状态报�?
     */
    fun getContextStatusReport(
        allTools: List<ToolDefinition>,
        selectedTools: List<ToolDefinition>,
        totalContextTokens: Int
    ): String {
        val fullSchemaTokens = estimateToolSchemaTokens(allTools)
        val selectedSchemaTokens = estimateToolSchemaTokens(selectedTools)
        val savedTokens = fullSchemaTokens - selectedSchemaTokens
        val savedPercent = if (fullSchemaTokens > 0) {
            (savedTokens.toFloat() / fullSchemaTokens * 100f).toInt()
        } else 0

        return buildString {
            appendLine("=== 工具 Schema 优化状�?===")
            appendLine("总工具数: ${allTools.size}")
            appendLine("注入工具�? ${selectedTools.size}")
            appendLine("完整 Schema: $fullSchemaTokens tokens")
            appendLine("优化�?Schema: $selectedSchemaTokens tokens")
            appendLine("节省: $savedTokens tokens ($savedPercent%)")
            appendLine("剩余上下�? ${totalContextTokens - selectedSchemaTokens} tokens")
        }
    }
}
