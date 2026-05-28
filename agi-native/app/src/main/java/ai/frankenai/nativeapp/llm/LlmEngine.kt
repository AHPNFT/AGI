package ai.frankenai.nativeapp.llm

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

sealed class LlmMessage {
    data class User(val content: String) : LlmMessage()
    data class Assistant(val content: String, val reasoningContent: String = "") : LlmMessage()
    data class System(val content: String) : LlmMessage()
    data class ToolCall(val id: String, val name: String, val arguments: String, val content: String = "", val reasoningContent: String = "") : LlmMessage()
    data class ToolResult(val id: String, val result: String) : LlmMessage()
}

sealed class LlmResponse {
    data class Text(val content: String, val reasoningContent: String = "") : LlmResponse()
    data class ToolCall(val id: String, val name: String, val arguments: String, val reasoningContent: String = "") : LlmResponse()
    data class Error(val message: String) : LlmResponse()
    data object End : LlmResponse()
}

data class LlmConfig(
    val localModelPath: String = "",
    val cloudApiKey: String = "",
    val cloudApiUrl: String = "https://generativelanguage.googleapis.com/v1beta",
    val cloudModel: String = "gemini-2.0-flash",
    val cloudProviderId: String = "",
    val preferLocal: Boolean = true,
    val maxTokens: Int = 4096,
    val temperature: Float = 0.7f
)

interface LlmEngine {
    suspend fun generate(
        messages: List<LlmMessage>,
        config: LlmConfig,
        tools: List<ToolDefinition>? = null
    ): Flow<LlmResponse>

    suspend fun isReady(): Boolean
    fun name(): String
}

data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: Map<String, ToolParam>
)

data class ToolParam(
    val type: String,
    val description: String,
    val required: Boolean = true,
    val enum: List<String>? = null
)

data class ToolEntry(
    val name: String,
    val toolset: String,
    val schema: ToolDefinition,
    val handler: ((Map<String, String>) -> String)? = null,
    val checkFn: (() -> Boolean)? = null,
    val description: String = "",
    val emoji: String = ""
)

object ToolRegistry {

    private val tools = mutableListOf<ToolDefinition>()
    private val entries = mutableMapOf<String, ToolEntry>()
    private val toolsetChecks = mutableMapOf<String, () -> Boolean>()

    fun register(tool: ToolDefinition) {
        tools.add(tool)
    }

    fun registerAll(toolsList: List<ToolDefinition>) {
        tools.addAll(toolsList)
    }

    fun getAll(): List<ToolDefinition> = tools.toList()

    fun clear() {
        tools.clear()
    }

    fun registerEntry(entry: ToolEntry) {
        val existing = entries[entry.name]
        if (existing != null && existing.toolset != entry.toolset) {
            val bothMcp = existing.toolset.startsWith("mcp-") && entry.toolset.startsWith("mcp-")
            if (!bothMcp) return
        }
        entries[entry.name] = entry
        if (entry.checkFn != null && entry.toolset !in toolsetChecks) {
            toolsetChecks[entry.toolset] = entry.checkFn
        }
    }

    fun deregister(name: String) {
        entries.remove(name)
    }

    fun getEntry(name: String): ToolEntry? = entries[name]

    fun getDefinitions(toolNames: Set<String>): List<ToolDefinition> {
        val result = mutableListOf<ToolDefinition>()
        for (name in toolNames.sorted()) {
            val entry = entries[name] ?: continue
            if (entry.checkFn != null) {
                try {
                    if (!entry.checkFn.invoke()) continue
                } catch (_: Exception) { continue }
            }
            result.add(entry.schema)
        }
        return result
    }

    fun dispatch(name: String, args: Map<String, String>): String {
        val entry = entries[name]
        if (entry == null) return """{"error":"Unknown tool: $name"}"""
        if (entry.handler == null) return """{"error":"Tool '$name' has no handler registered"}"""
        return try {
            entry.handler.invoke(args)
        } catch (e: Exception) {
            """{"error":"Tool execution failed: ${e.message}"}"""
        }
    }

    fun getAllToolNames(): Set<String> = entries.keys.toSet()

    fun getToolsetNames(): List<String> = entries.values.map { it.toolset }.distinct().sorted()

    fun getToolsForToolset(toolset: String): List<String> {
        return entries.values.filter { it.toolset == toolset }.map { it.name }.sorted()
    }

    fun isToolsetAvailable(toolset: String): Boolean {
        val check = toolsetChecks[toolset] ?: return true
        return try { check() } catch (_: Exception) { false }
    }

    fun checkToolAvailability(): Pair<List<String>, List<Map<String, Any>>> {
        val available = mutableListOf<String>()
        val unavailable = mutableListOf<Map<String, Any>>()
        val seen = mutableSetOf<String>()
        for (entry in entries.values) {
            if (entry.toolset in seen) continue
            seen.add(entry.toolset)
            if (isToolsetAvailable(entry.toolset)) {
                available.add(entry.toolset)
            } else {
                unavailable.add(mapOf(
                    "name" to entry.toolset,
                    "tools" to getToolsForToolset(entry.toolset)
                ))
            }
        }
        return available to unavailable
    }

    val AGENT_TOOLS: List<ToolDefinition> = listOf(
        ToolDefinition(
            name = "call_phone",
            description = "Make a phone call to the specified number",
            parameters = mapOf(
                "phone_number" to ToolParam("string", "The phone number to call")
            )
        ),
        ToolDefinition(
            name = "send_sms",
            description = "Send an SMS message",
            parameters = mapOf(
                "phone_number" to ToolParam("string", "The recipient phone number"),
                "message" to ToolParam("string", "The SMS message content")
            )
        ),
        ToolDefinition(
            name = "open_app",
            description = "DEPRECATED: Use open_app_by_name instead. Open an application by package name. Only use this if you know the exact package name.",
            parameters = mapOf(
                "package_name" to ToolParam("string", "The package name of the app to open")
            )
        ),
        ToolDefinition(
            name = "open_url",
            description = "Open a URL in the browser",
            parameters = mapOf(
                "url" to ToolParam("string", "The URL to open")
            )
        ),
        ToolDefinition(
            name = "set_volume",
            description = "Set the device volume",
            parameters = mapOf(
                "stream_type" to ToolParam("string", "Type: music, ring, alarm, notification", enum = listOf("music", "ring", "alarm", "notification")),
                "volume" to ToolParam("integer", "Volume level (0 to max)")
            )
        ),
        ToolDefinition(
            name = "set_brightness",
            description = "Set the screen brightness",
            parameters = mapOf(
                "brightness" to ToolParam("integer", "Brightness level (0-255)")
            )
        ),
        ToolDefinition(
            name = "open_settings",
            description = "Open a system settings page",
            parameters = mapOf(
                "setting" to ToolParam("string", "Setting to open: wifi, bluetooth, location, battery, display, sound, storage, about, accessibility, apps, notifications")
            )
        ),
        ToolDefinition(
            name = "create_contact",
            description = "Create a new contact",
            parameters = mapOf(
                "name" to ToolParam("string", "Contact name"),
                "phone" to ToolParam("string", "Phone number"),
                "email" to ToolParam("string", "Email address", required = false)
            )
        ),
        ToolDefinition(
            name = "screen_click",
            description = "Click on a specific screen coordinate",
            parameters = mapOf(
                "x" to ToolParam("number", "X coordinate"),
                "y" to ToolParam("number", "Y coordinate")
            )
        ),
        ToolDefinition(
            name = "screen_swipe",
            description = "Swipe on the screen from one point to another",
            parameters = mapOf(
                "start_x" to ToolParam("number", "Start X coordinate"),
                "start_y" to ToolParam("number", "Start Y coordinate"),
                "end_x" to ToolParam("number", "End X coordinate"),
                "end_y" to ToolParam("number", "End Y coordinate"),
                "duration" to ToolParam("integer", "Duration in milliseconds", required = false)
            )
        ),
        ToolDefinition(
            name = "screen_long_click",
            description = "Long press on a specific screen coordinate",
            parameters = mapOf(
                "x" to ToolParam("number", "X coordinate"),
                "y" to ToolParam("number", "Y coordinate")
            )
        ),
        ToolDefinition(
            name = "click_on_text",
            description = "Find and click on text visible on screen",
            parameters = mapOf(
                "text" to ToolParam("string", "The text to find and click")
            )
        ),
        ToolDefinition(
            name = "get_screen_info",
            description = "Get information about the current screen state including visible UI elements",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "go_home",
            description = "Go to the home screen",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "go_back",
            description = "Press the back button",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "open_recent_apps",
            description = "Open the recent apps view",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "open_notifications",
            description = "Open the notification panel",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "open_quick_settings",
            description = "Open the quick settings panel",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "share_text",
            description = "Share text content via system share dialog",
            parameters = mapOf(
                "text" to ToolParam("string", "Text to share")
            )
        ),
        ToolDefinition(
            name = "show_toast",
            description = "Show a brief toast message on screen",
            parameters = mapOf(
                "message" to ToolParam("string", "Message to display")
            )
        ),
        ToolDefinition(
            name = "list_installed_apps",
            description = "List installed applications on the device. Returns app name and package name. Use filter to search for specific apps (e.g. 'music', 'weixin', 'contact').",
            parameters = mapOf(
                "filter" to ToolParam("string", "Optional filter keyword to search apps by name or package name", required = false)
            )
        ),
        ToolDefinition(
            name = "search_contacts",
            description = "Search contacts by name. Returns matching contacts with their phone numbers. Requires READ_CONTACTS permission.",
            parameters = mapOf(
                "query" to ToolParam("string", "Name or partial name to search for in contacts")
            )
        ),
        ToolDefinition(
            name = "open_app_by_name",
            description = "Open an app by its display name (e.g. '微信', '汽水音乐', '设置', '通讯�?). Searches installed apps by name and opens the best match. Use this instead of open_app when you don't know the exact package name.",
            parameters = mapOf(
                "app_name" to ToolParam("string", "The display name of the app to open (e.g. '微信', '设置', '通讯�?)")
            )
        ),
        ToolDefinition(
            name = "switch_input_method",
            description = "Switch the device input method (keyboard). Use this to switch between different keyboards like ADBKeyBoard, Gboard, etc. Common IME IDs: 'com.android.adbkeyboard/.AdbIME' (ADBKeyBoard), 'com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME' (Gboard).",
            parameters = mapOf(
                "ime_id" to ToolParam("string", "The IME ID to switch to (e.g. 'com.android.adbkeyboard/.AdbIME')")
            )
        ),
        ToolDefinition(
            name = "list_input_methods",
            description = "List all available input methods (keyboards) on the device. Use this to see what keyboards are installed before switching.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "get_current_input_method",
            description = "Get the current active input method (keyboard) ID",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "toggle_flashlight",
            description = "Turn the flashlight on or off",
            parameters = mapOf(
                "on" to ToolParam("boolean", "true to turn on, false to turn off")
            )
        ),
        ToolDefinition(
            name = "vibrate",
            description = "Vibrate the device",
            parameters = mapOf(
                "duration_ms" to ToolParam("integer", "Duration in milliseconds (1-5000)", required = false),
                "pattern" to ToolParam("string", "Comma-separated vibration pattern in ms (e.g. 0,200,100,200)", required = false)
            )
        ),
        ToolDefinition(
            name = "get_location",
            description = "Get the current GPS location (latitude, longitude, accuracy, altitude)",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "list_sensors",
            description = "List all available sensors on the device",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "read_sensor",
            description = "Read data from a specific sensor (accelerometer, gyroscope, magnetometer, barometer, proximity, light, step_counter, gravity, linear_acceleration, rotation_vector)",
            parameters = mapOf(
                "sensor_type" to ToolParam("string", "Type of sensor to read")
            )
        ),
        ToolDefinition(
            name = "list_cameras",
            description = "List all available cameras on the device with their facing direction and flash support",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "open_camera_app",
            description = "Open the system camera application",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "set_alarm",
            description = "Set an alarm on the device",
            parameters = mapOf(
                "hour" to ToolParam("integer", "Hour (0-23)"),
                "minute" to ToolParam("integer", "Minute (0-59)"),
                "message" to ToolParam("string", "Alarm label/message", required = false)
            )
        ),
        ToolDefinition(
            name = "set_timer",
            description = "Set a countdown timer",
            parameters = mapOf(
                "seconds" to ToolParam("integer", "Timer duration in seconds"),
                "message" to ToolParam("string", "Timer label/message", required = false)
            )
        ),
        ToolDefinition(
            name = "get_battery_info",
            description = "Get the current battery level and charging status",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "get_device_info",
            description = "Get device information (model, Android version, CPU, RAM)",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "play_media",
            description = "Control media playback (play, pause, next, previous, stop)",
            parameters = mapOf(
                "action" to ToolParam("string", "Media action: play, pause, next, previous, stop", enum = listOf("play", "pause", "next", "previous", "stop"))
            )
        ),
        ToolDefinition(
            name = "take_screenshot",
            description = "Read the current screen content and UI elements via accessibility service (returns text and layout info, not an image)",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "set_wallpaper",
            description = "Open the wallpaper picker to change the device wallpaper",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "open_file_picker",
            description = "Open the system file picker to browse files",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "shell_exec",
            description = "Execute a local shell command on the device (no root, limited permissions). Use for file operations, listing directories, checking processes, etc.",
            parameters = mapOf(
                "command" to ToolParam("string", "The shell command to execute"),
                "timeout" to ToolParam("integer", "Timeout in seconds (default 10)", required = false)
            )
        ),
        ToolDefinition(
            name = "adb_connect",
            description = "Connect to a device via ADB over WiFi. Requires ADB binary path configured in Settings and wireless debugging enabled on the device.",
            parameters = mapOf(
                "device_address" to ToolParam("string", "Device address in format ip:port (e.g. 192.168.1.100:5555)")
            )
        ),
        ToolDefinition(
            name = "adb_disconnect",
            description = "Disconnect from the current ADB device",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "adb_shell",
            description = "Execute an ADB shell command on the connected device (requires ADB connection). Full device control: input, pm, am, settings, etc.",
            parameters = mapOf(
                "command" to ToolParam("string", "The ADB shell command to execute (e.g. 'input tap 500 500', 'pm list packages')"),
                "timeout" to ToolParam("integer", "Timeout in seconds (default 10)", required = false)
            )
        ),
        ToolDefinition(
            name = "adb_tap",
            description = "Tap on screen coordinates via ADB (requires ADB connection, more reliable than accessibility service)",
            parameters = mapOf(
                "x" to ToolParam("integer", "X coordinate"),
                "y" to ToolParam("integer", "Y coordinate")
            )
        ),
        ToolDefinition(
            name = "adb_swipe",
            description = "Swipe on screen via ADB (requires ADB connection)",
            parameters = mapOf(
                "start_x" to ToolParam("integer", "Start X coordinate"),
                "start_y" to ToolParam("integer", "Start Y coordinate"),
                "end_x" to ToolParam("integer", "End X coordinate"),
                "end_y" to ToolParam("integer", "End Y coordinate"),
                "duration" to ToolParam("integer", "Duration in milliseconds (default 300)", required = false)
            )
        ),
        ToolDefinition(
            name = "adb_input_text",
            description = "Type text via ADB input (requires ADB connection, works in any text field)",
            parameters = mapOf(
                "text" to ToolParam("string", "Text to type")
            )
        ),
        ToolDefinition(
            name = "adb_keyevent",
            description = "Send a key event via ADB (requires ADB connection). Common keycodes: 3=HOME, 4=BACK, 24=VOLUME_UP, 25=VOLUME_DOWN, 26=POWER, 82=MENU, 187=RECENT_APPS, 220=BRIGHTNESS_UP, 221=BRIGHTNESS_DOWN",
            parameters = mapOf(
                "keycode" to ToolParam("integer", "Android keycode number")
            )
        ),
        ToolDefinition(
            name = "adb_screencap",
            description = "Take a screenshot via ADB and save to device (requires ADB connection)",
            parameters = mapOf(
                "output_path" to ToolParam("string", "Path to save screenshot (e.g. /sdcard/screenshot.png)")
            )
        ),
        ToolDefinition(
            name = "adb_dump_ui",
            description = "Dump the UI hierarchy via ADB uiautomator (requires ADB connection, returns XML of all visible UI elements)",
            parameters = mapOf(
                "output_path" to ToolParam("string", "Path to save UI dump (e.g. /sdcard/ui.xml)", required = false)
            )
        ),
        ToolDefinition(
            name = "adb_install",
            description = "Install an APK via ADB (requires ADB connection)",
            parameters = mapOf(
                "apk_path" to ToolParam("string", "Path to the APK file to install")
            )
        ),
        ToolDefinition(
            name = "adb_uninstall",
            description = "Uninstall an app via ADB (requires ADB connection)",
            parameters = mapOf(
                "package_name" to ToolParam("string", "Package name to uninstall")
            )
        ),
        ToolDefinition(
            name = "adb_grant_permission",
            description = "Grant a permission to an app via ADB (requires ADB connection)",
            parameters = mapOf(
                "package_name" to ToolParam("string", "Package name"),
                "permission" to ToolParam("string", "Permission to grant (e.g. android.permission.READ_CONTACTS)")
            )
        ),
        ToolDefinition(
            name = "adb_get_prop",
            description = "Get a system property via ADB (requires ADB connection)",
            parameters = mapOf(
                "property" to ToolParam("string", "System property name (e.g. ro.build.version.release)")
            )
        ),
        ToolDefinition(
            name = "adb_list_devices",
            description = "List connected ADB devices",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "check_permission",
            description = "Check if a specific permission is granted. Use this before operations that might need permissions.",
            parameters = mapOf(
                "permission" to ToolParam("string", "Permission to check: accessibility, overlay, battery, app_list, notification, location, camera, microphone, contacts, phone, sms, storage")
            )
        ),
        ToolDefinition(
            name = "auto_grant_permission",
            description = "Automatically navigate to settings and grant a permission by simulating screen clicks. Uses accessibility service to read screen and click toggles. Supports: accessibility, overlay, battery, app_list.",
            parameters = mapOf(
                "permission" to ToolParam("string", "Permission to auto-grant: accessibility, overlay, battery, app_list")
            )
        ),
        ToolDefinition(
            name = "cron_create",
            description = "Create a scheduled task (cron job) that runs automatically. The agent will execute the prompt on schedule. Supports natural language scheduling.",
            parameters = mapOf(
                "name" to ToolParam("string", "Name for this scheduled task"),
                "prompt" to ToolParam("string", "What the agent should do when the task runs"),
                "schedule" to ToolParam("string", "Schedule in natural language: '每天8�?, '每小�?, '�?0分钟', '每周一9�?, '工作�?�?, 'daily at 9am'")
            )
        ),
        ToolDefinition(
            name = "cron_list",
            description = "List all scheduled tasks with their status and next run time",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "cron_delete",
            description = "Delete a scheduled task by its ID",
            parameters = mapOf(
                "job_id" to ToolParam("string", "The ID of the cron job to delete")
            )
        ),
        ToolDefinition(
            name = "cron_toggle",
            description = "Enable or disable a scheduled task",
            parameters = mapOf(
                "job_id" to ToolParam("string", "The ID of the cron job"),
                "enabled" to ToolParam("boolean", "true to enable, false to disable")
            )
        ),
        ToolDefinition(
            name = "cron_results",
            description = "Show the results of recent cron job executions",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "todo_create",
            description = "Create a multi-step task list to track progress. Use for any task that requires multiple steps. Helps you remember what's done and what's left.",
            parameters = mapOf(
                "name" to ToolParam("string", "Task name"),
                "steps" to ToolParam("array", "List of step descriptions as JSON array, e.g. [\"step1\", \"step2\"]"),
                "context" to ToolParam("string", "Background context for the task", required = false)
            )
        ),
        ToolDefinition(
            name = "todo_update",
            description = "Update a task step's status (completed/failed/in_progress)",
            parameters = mapOf(
                "task_id" to ToolParam("string", "The task ID from todo_create"),
                "step_index" to ToolParam("integer", "Step index (0-based)"),
                "status" to ToolParam("string", "Status: completed, failed, in_progress"),
                "result" to ToolParam("string", "Step execution result", required = false)
            )
        ),
        ToolDefinition(
            name = "todo_list",
            description = "List all active tasks and their progress",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "todo_complete",
            description = "Mark an entire task as completed",
            parameters = mapOf(
                "task_id" to ToolParam("string", "The task ID from todo_create"),
                "summary" to ToolParam("string", "Task completion summary", required = false)
            )
        ),
        ToolDefinition(
            name = "execute_code",
            description = "Write and execute scripts (shell/kotlin/python) for complex automation. Use when you need loops, conditions, or batch processing.",
            parameters = mapOf(
                "language" to ToolParam("string", "Script language: shell, kotlin, python"),
                "code" to ToolParam("string", "The code to execute"),
                "timeout" to ToolParam("integer", "Timeout in seconds (default 30)", required = false),
                "description" to ToolParam("string", "What this script does", required = false)
            )
        ),
        ToolDefinition(
            name = "delegate_task",
            description = "Create a sub-agent to execute an independent task in parallel. Use when tasks can run simultaneously.",
            parameters = mapOf(
                "task" to ToolParam("string", "Task description for the sub-agent"),
                "context" to ToolParam("string", "Background context", required = false),
                "tools_allowed" to ToolParam("array", "List of tools the sub-agent can use, e.g. [\"list_installed_apps\",\"shell_exec\"]", required = false),
                "return_format" to ToolParam("string", "Expected return format", required = false)
            )
        ),
        ToolDefinition(
            name = "context_add",
            description = "Add a context file with rules, conventions, or knowledge that the agent should always remember. Like project rules or user preferences.",
            parameters = mapOf(
                "name" to ToolParam("string", "Name for this context file"),
                "content" to ToolParam("string", "The content/rules to remember"),
                "category" to ToolParam("string", "Category: rules, conventions, safety, custom", required = false),
                "auto_inject" to ToolParam("boolean", "Whether to auto-inject into system prompt (default true)", required = false),
                "priority" to ToolParam("integer", "Priority level 1-10 (higher = more important)", required = false)
            )
        ),
        ToolDefinition(
            name = "context_list",
            description = "List all context files with their categories and injection status",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "context_remove",
            description = "Remove a context file by its ID",
            parameters = mapOf(
                "id" to ToolParam("string", "The ID of the context file to remove")
            )
        ),
        ToolDefinition(
            name = "tool_permission_set",
            description = "Set the permission level for a tool. Three levels: auto_allow (no confirmation needed), require_confirm (user must approve), deny (tool is blocked).",
            parameters = mapOf(
                "tool" to ToolParam("string", "The tool name to set permission for"),
                "level" to ToolParam("string", "Permission level: auto_allow, require_confirm, deny"),
                "reason" to ToolParam("string", "Reason for this permission setting", required = false)
            )
        ),
        ToolDefinition(
            name = "tool_permission_list",
            description = "List all tool permission rules and their levels",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "web_search",
            description = "Search the web using Google (with Bing fallback). Returns a list of search results with titles, URLs, and snippets. Use this when you need to find information online.",
            parameters = mapOf(
                "query" to ToolParam("string", "Search query text"),
                "num_results" to ToolParam("integer", "Number of results to return (1-10, default 8)", required = false)
            )
        ),
        ToolDefinition(
            name = "web_fetch",
            description = "Fetch and extract text content from a web page URL. Returns the page title and cleaned text content. Useful for reading articles, documentation, or any web page.",
            parameters = mapOf(
                "url" to ToolParam("string", "The URL to fetch"),
                "max_length" to ToolParam("integer", "Maximum content length in characters (default 8000)", required = false)
            )
        ),
        ToolDefinition(
            name = "web_search_and_fetch",
            description = "Search the web AND fetch the top results' content in one call. Combines web_search + web_fetch for comprehensive answers. Best for questions that need detailed information.",
            parameters = mapOf(
                "query" to ToolParam("string", "Search query text"),
                "num_results" to ToolParam("integer", "Number of search results (1-5, default 3)", required = false),
                "fetch_length" to ToolParam("integer", "Max chars to fetch per page (default 3000)", required = false)
            )
        ),
        ToolDefinition(
            name = "channel_send_message",
            description = "Send a message to a user or group on a connected platform. Supports: telegram, discord, slack, whatsapp, signal, dingtalk, feishu, wecom, matrix, mattermost, bluebubbles, qqbot, email, sms, weixin.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name: telegram, discord, slack, whatsapp, signal, dingtalk, feishu, wecom, matrix, mattermost, bluebubbles, qqbot, email, sms, weixin"),
                "chat_id" to ToolParam("string", "The chat/user ID to send the message to"),
                "message" to ToolParam("string", "The message content to send"),
                "reply_to" to ToolParam("string", "Message ID to reply to (optional)", required = false)
            )
        ),
        ToolDefinition(
            name = "channel_list",
            description = "List all connected communication channels and their status. Shows which platforms are connected, authenticated, and available for messaging.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "channel_generate_pairing",
            description = "Generate a pairing code for an unknown user who wants to access frankenAI. The user will receive an 8-character code that expires in 1 hour. Use this when an unauthorized user messages frankenAI on a platform with pairing mode enabled.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name: telegram, discord, slack, whatsapp, signal, dingtalk, feishu, wecom, matrix, mattermost, bluebubbles, qqbot, email, sms, weixin"),
                "user_id" to ToolParam("string", "The user ID requesting access"),
                "user_name" to ToolParam("string", "The user's display name (optional)", required = false)
            )
        ),
        ToolDefinition(
            name = "channel_approve_pairing",
            description = "Approve a pairing code. Adds the user to the approved list so they can interact with frankenAI. Use this when a user provides their pairing code.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name: telegram, discord, slack, whatsapp, signal, dingtalk, feishu, wecom, matrix, mattermost, bluebubbles, qqbot, email, sms, weixin"),
                "code" to ToolParam("string", "The 8-character pairing code to approve (e.g. ABC12DEF)")
            )
        ),
        ToolDefinition(
            name = "channel_pending_requests",
            description = "List all pending pairing requests across platforms. Shows users who are waiting for approval to chat with frankenAI, including their codes and how long ago they requested.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name to filter (optional)", required = false)
            )
        ),
        ToolDefinition(
            name = "channel_revoke_user",
            description = "Revoke access for a previously approved user. Removes them from the approved list.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name"),
                "user_id" to ToolParam("string", "The user ID to revoke")
            )
        ),
        ToolDefinition(
            name = "channel_check_status",
            description = "Check the connection status and configuration of a specific platform channel.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name: telegram, discord, slack, whatsapp, signal, dingtalk, feishu, wecom, matrix, mattermost, bluebubbles, qqbot, email, sms, weixin")
            )
        ),
        ToolDefinition(
            name = "channel_set_policy",
            description = "Set the access policy for a platform channel. DM policies: open (anyone), pairing (code approval), allowlist (whitelisted users only), owner (bot owner only). Group policies: open, mention, allowlist, disabled.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name"),
                "policy_type" to ToolParam("string", "Policy type: dm (direct message) or group", enum = listOf("dm", "group")),
                "policy" to ToolParam("string", "Policy value for DM: open, pairing, allowlist, owner. For group: open, mention, allowlist, disabled", enum = listOf("open", "pairing", "allowlist", "owner", "mention", "disabled"))
            )
        ),
        ToolDefinition(
            name = "channel_set_allowlist",
            description = "Set the allowlist for a platform channel. Only users in the allowlist can interact with frankenAI when policy is 'allowlist'.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name"),
                "user_ids" to ToolParam("string", "Comma-separated list of user IDs to allow")
            )
        ),
        ToolDefinition(
            name = "channel_clear_pending",
            description = "Clear all pending pairing requests for a platform or all platforms.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name to clear (optional, clears all if not specified)", required = false)
            )
        ),
        ToolDefinition(
            name = "channel_list_pending",
            description = "List all pending pairing requests across platforms. Shows users waiting for approval with their codes and request age.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name to filter (optional)", required = false)
            )
        ),
        ToolDefinition(
            name = "channel_list_approved",
            description = "List all approved users for a platform or all platforms. Shows user IDs and approval timestamps.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name to filter (optional)", required = false)
            )
        ),
        ToolDefinition(
            name = "channel_platform_status",
            description = "Check the connection status, configuration, and access policy of a specific platform channel.",
            parameters = mapOf(
                "platform" to ToolParam("string", "Platform name: telegram, discord, slack, whatsapp, signal, dingtalk, feishu, wecom, matrix, mattermost, bluebubbles, qqbot, email, sms, weixin")
            )
        ),
        ToolDefinition(
            name = "channel_list_platforms",
            description = "List all supported messaging platforms with their configuration status, pairing support, and QR requirements.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "self_backup_source",
            description = "Backup frankenAI's own source code before making modifications. Always call this before editing source files. Creates a timestamped backup in agi_backups directory.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "self_edit_source",
            description = "Edit frankenAI's own source code files. Automatically creates a backup before editing. Use search/replace pattern to modify files.",
            parameters = mapOf(
                "file_path" to ToolParam("string", "Relative path to the file (e.g. 'java/ai/frankenAI/nativeapp/ui/screen/SettingsScreen.kt')"),
                "search_str" to ToolParam("string", "The exact text to search for in the file"),
                "replace_str" to ToolParam("string", "The text to replace the search string with")
            )
        ),
        ToolDefinition(
            name = "self_build_apk",
            description = "Build frankenAI's APK from source code. Compiles the current source code into a release APK. Call this after making source code changes.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "self_update",
            description = "Install a new version of frankenAI APK. Use this to update frankenAI after building a new APK.",
            parameters = mapOf(
                "apk_path" to ToolParam("string", "Absolute path to the APK file to install")
            )
        ),
        ToolDefinition(
            name = "self_restart",
            description = "Restart frankenAI application. Use this after self-update or when frankenAI needs to restart itself.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "heartbeat_start",
            description = "Start the heartbeat monitoring service. frankenAI will monitor itself and auto-restart if it crashes or becomes unresponsive.",
            parameters = mapOf(
                "interval_ms" to ToolParam("integer", "Heartbeat interval in milliseconds (default 30000)", required = false)
            )
        ),
        ToolDefinition(
            name = "heartbeat_check",
            description = "Check the heartbeat status and see if frankenAI is healthy. Returns last heartbeat time and status.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "task_create",
            description = "Create a new task with steps for frankenAI to track progress. Use this for complex multi-step operations.",
            parameters = mapOf(
                "task_id" to ToolParam("string", "Unique identifier for this task"),
                "description" to ToolParam("string", "Description of what needs to be done"),
                "steps" to ToolParam("string", "Comma-separated list of step descriptions")
            )
        ),
        ToolDefinition(
            name = "task_update_step",
            description = "Update the status of a step in a task.",
            parameters = mapOf(
                "task_id" to ToolParam("string", "The task ID"),
                "step_index" to ToolParam("integer", "Index of the step to update (0-based)"),
                "status" to ToolParam("string", "Step status: PENDING, IN_PROGRESS, COMPLETED, FAILED"),
                "result" to ToolParam("string", "Result or notes for this step", required = false)
            )
        ),
        ToolDefinition(
            name = "task_complete",
            description = "Mark a task as completed with a result and optional self-evaluation.",
            parameters = mapOf(
                "task_id" to ToolParam("string", "The task ID"),
                "result" to ToolParam("string", "Final result of the task"),
                "evaluation" to ToolParam("string", "Self-evaluation of how well the task was done", required = false)
            )
        ),
        ToolDefinition(
            name = "task_review",
            description = "Review a task's progress and generate a detailed report with completion rate, issues, and suggestions.",
            parameters = mapOf(
                "task_id" to ToolParam("string", "The task ID to review")
            )
        ),
        ToolDefinition(
            name = "task_list_active",
            description = "List all active (in-progress) tasks with their current status.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "task_self_review",
            description = "Generate a comprehensive self-review report of all tasks. Shows completion stats, active tasks, failed tasks, and suggestions for improvement.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "web_search_enhanced",
            description = "Enhanced web search across multiple engines (Google, Baidu, Bing). Returns comprehensive results with titles, URLs, and snippets.",
            parameters = mapOf(
                "query" to ToolParam("string", "Search query text"),
                "max_results" to ToolParam("integer", "Maximum number of results (default 10)", required = false),
                "language" to ToolParam("string", "Language code for results (default zh-CN)", required = false)
            )
        ),
        ToolDefinition(
            name = "web_fetch_page",
            description = "Fetch and extract text content from a web page. Returns cleaned text without HTML.",
            parameters = mapOf(
                "url" to ToolParam("string", "The URL to fetch")
            )
        ),
        ToolDefinition(
            name = "list_cloud_models",
            description = "List all configured cloud AI models. Shows model name, provider, capabilities, and which one is currently active. Use this before switch_cloud_model.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "switch_cloud_model",
            description = "Switch the active cloud AI model. You can switch by model name or provider. Use list_cloud_models first to see available options. Example: switch_cloud_model(model=\"deepseek-chat\") or switch_cloud_model(provider=\"openai\")",
            parameters = mapOf(
                "model" to ToolParam("string", "Model name or config ID to switch to (e.g. 'deepseek-chat', 'glm-4-flash')", required = false),
                "provider" to ToolParam("string", "Provider name to switch to (e.g. 'openai', 'deepseek', 'zhipu'). Cycles through available models from this provider.", required = false)
            )
        ),
        ToolDefinition(
            name = "show_notification",
            description = "Show a system notification on the device. Use this to alert the user or display important information.",
            parameters = mapOf(
                "title" to ToolParam("string", "Notification title"),
                "message" to ToolParam("string", "Notification message content")
            )
        ),
        ToolDefinition(
            name = "get_reminders",
            description = "Get upcoming reminders and calendar events. Returns a list of future events with titles and times.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "add_reminder",
            description = "Add a reminder/calendar event. Creates an event in the device calendar.",
            parameters = mapOf(
                "title" to ToolParam("string", "Reminder title"),
                "datetime_ms" to ToolParam("integer", "Start time as Unix timestamp in milliseconds", required = false),
                "description" to ToolParam("string", "Description or notes", required = false)
            )
        ),
        ToolDefinition(
            name = "get_calendar_events",
            description = "Get calendar events for the next N days. Returns event titles, times, locations, and descriptions.",
            parameters = mapOf(
                "days_ahead" to ToolParam("integer", "Number of days to look ahead (default 7)", required = false)
            )
        ),
        ToolDefinition(
            name = "add_calendar_event",
            description = "Add a new event to the device calendar.",
            parameters = mapOf(
                "title" to ToolParam("string", "Event title"),
                "start_ms" to ToolParam("integer", "Start time as Unix timestamp in milliseconds", required = false),
                "end_ms" to ToolParam("integer", "End time as Unix timestamp in milliseconds", required = false),
                "location" to ToolParam("string", "Event location", required = false),
                "description" to ToolParam("string", "Event description", required = false)
            )
        ),
        ToolDefinition(
            name = "get_latest_photos",
            description = "Get a list of the latest photos on the device. Returns photo names, dimensions, and dates taken.",
            parameters = mapOf(
                "limit" to ToolParam("integer", "Number of photos to return (default 5)", required = false)
            )
        ),
        ToolDefinition(
            name = "get_call_log",
            description = "Get the recent call log. Returns call type (incoming/outgoing/missed), number, name, time, and duration. Requires READ_CALL_LOG permission.",
            parameters = mapOf(
                "limit" to ToolParam("integer", "Number of entries to return (default 20)", required = false)
            )
        ),
        ToolDefinition(
            name = "read_sms",
            description = "Read recent SMS messages. Returns sender, body, date, and type (sent/received). Requires READ_SMS permission.",
            parameters = mapOf(
                "limit" to ToolParam("integer", "Number of messages to return (default 20)", required = false)
            )
        ),
        ToolDefinition(
            name = "get_notifications",
            description = "Get current active notifications. Uses accessibility service to read notification content. Call open_notifications first to expand the notification shade.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "open_file",
            description = "Open a file with the appropriate application based on file type. Supports PDF, images, text, video, audio, documents, etc.",
            parameters = mapOf(
                "file_path" to ToolParam("string", "Absolute path to the file to open")
            )
        ),
        ToolDefinition(
            name = "set_clipboard",
            description = "Set the system clipboard content. Use this to copy text for pasting elsewhere.",
            parameters = mapOf(
                "text" to ToolParam("string", "Text to copy to clipboard")
            )
        ),
        ToolDefinition(
            name = "get_clipboard",
            description = "Get the current content of the system clipboard.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "get_network_info",
            description = "Get current network connection information including type (WiFi/Mobile/Ethernet), connection status, and details.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "get_storage_info",
            description = "Get device storage information including total, used, and available space.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "get_running_apps",
            description = "Get a list of currently running applications with their package names and activities.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "get_wifi_info",
            description = "Get current WiFi connection information including SSID, BSSID, IP address, link speed, and signal strength.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "get_bluetooth_info",
            description = "Get Bluetooth adapter information including enabled status, name, and paired devices.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "scan_wifi_networks",
            description = "Scan for available WiFi networks. Returns SSID, signal strength, frequency, and quality rating. Requires location permission.",
            parameters = emptyMap()
        ),
        ToolDefinition(
            name = "canvas_navigate",
            description = "Navigate the Canvas WebView to a URL. Opens the URL in the built-in Canvas browser for web content interaction.",
            parameters = mapOf(
                "url" to ToolParam(type = "string", description = "The URL to navigate to")
            )
        ),
        ToolDefinition(
            name = "canvas_eval",
            description = "Evaluate JavaScript in the Canvas WebView. Requires an active Canvas WebView session.",
            parameters = mapOf(
                "javaScript" to ToolParam(type = "string", description = "JavaScript code to evaluate in the Canvas WebView")
            )
        ),
        ToolDefinition(
            name = "canvas_snapshot",
            description = "Take a snapshot of the current Canvas WebView content. Returns base64-encoded image data. Requires an active Canvas session.",
            parameters = emptyMap()
        )
    )
}
