package ai.frankenai.nativeapp.agent

import android.content.Context
import android.media.AudioManager
import android.util.Log
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import ai.frankenai.nativeapp.agent.tools.AgentTools
import ai.frankenai.nativeapp.agent.tools.ToolResult
import ai.frankenai.nativeapp.llm.LlmConfig
import ai.frankenai.nativeapp.llm.LlmEngine
import ai.frankenai.nativeapp.llm.LlmMessage
import ai.frankenai.nativeapp.llm.LlmResponse
import ai.frankenai.nativeapp.llm.ToolRegistry
import ai.frankenai.nativeapp.llm.ToolEntry
import ai.frankenai.nativeapp.llm.ToolParam
import ai.frankenai.nativeapp.llm.ToolDefinition
import ai.frankenai.nativeapp.llm.cloud.CloudLlmEngine
import ai.frankenai.nativeapp.llm.local.LocalLlmEngine
import ai.frankenai.nativeapp.llm.local.GgufLlmEngine
import ai.frankenai.nativeapp.agent.permissions.PermissionManager
import ai.frankenai.nativeapp.agent.permissions.PermissionType

import ai.frankenai.nativeapp.R

import ai.frankenai.nativeapp.agent.tools.ExtendedAgentTools
import ai.frankenai.nativeapp.agent.tools.WebBrowserTool
import ai.frankenai.nativeapp.agent.shell.ShellExecutor
import ai.frankenai.nativeapp.agent.shell.AdbManager
import ai.frankenai.nativeapp.cognition.CognitionEngine
import ai.frankenai.nativeapp.cognition.ContextFileManager
import ai.frankenai.nativeapp.cognition.HermesMemoryEngine
import ai.frankenai.nativeapp.cognition.MemoryManager
import ai.frankenai.nativeapp.cognition.BuiltinMemoryProvider
import ai.frankenai.nativeapp.cognition.MemoryContextFencing
import ai.frankenai.nativeapp.cognition.SessionMessage
import ai.frankenai.nativeapp.agent.permissions.ToolPermissionManager
import ai.frankenai.nativeapp.agent.permissions.ToolPermissionLevel
import ai.frankenai.nativeapp.agent.skills.SkillLoader
import ai.frankenai.nativeapp.agent.context.ContextCompressor
import ai.frankenai.nativeapp.agent.context.TokenEstimator
import ai.frankenai.nativeapp.agent.context.ToolSchemaOptimizer
import ai.frankenai.nativeapp.agent.context.ContextReferenceParser
import ai.frankenai.nativeapp.agent.context.ProgressiveContextDiscovery
import ai.frankenai.nativeapp.scheduler.CronScheduler
import ai.frankenai.nativeapp.scheduler.CronJob
import ai.frankenai.nativeapp.scheduler.CronSchedule
import ai.frankenai.nativeapp.util.RuntimeLogger

/**
 * Core agent orchestrator for the Android FrankenAI native application.
 *
 * Manages agent lifecycle including:
 * - Multi-LLM routing (cloud, local GGUF, LiteRT-LLM)
 * - Tool invocation with parallel execution and permission gating
 * - Context compression and progressive context discovery
 * - Memory management via Hermes semantic engine
 * - Cron-based proactive scheduling
 *
 * The orchestrator enforces tool-level permissions (UNRESTRICTED/RESTRICTED/HIGH_RISK)
 * and supports up to 10 sequential tool-calling iterations per user message.
 *
 * @param context Android application context for system service access
 */
class AgentOrchestrator(private val context: Context) {

    companion object {
        private const val TAG = "AgentOrchestrator"
        private const val MAX_CONVERSATION_HISTORY = 20
        private const val MAX_TOOL_RESULT_CHARS = 500
        private const val MAX_SYSTEM_PROMPT_CHARS = 3000
        private const val MAX_TOOL_ITERATIONS = 10
        private const val MAX_PARALLEL_TOOLS = 3
    }

    private val toolHandlers = mutableMapOf<String, (Map<String, String>) -> String>()

    private fun stripThinkTags(text: String): String {
        var result = text
        result = Regex("""<think[^>]*>""", RegexOption.IGNORE_CASE).replace(result, "")
        result = Regex("""</think\s*>""", RegexOption.IGNORE_CASE).replace(result, "")
        result = Regex("""<thinking[^>]*>.*?</thinking>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).replace(result, "")
        return result.trim()
    }

    private val localEngine = LocalLlmEngine.getInstance(context)
    private val ggufEngine = GgufLlmEngine.getInstance(context)
    private val cloudEngine = CloudLlmEngine(context)
    private var config = LlmConfig()
    private val conversationHistory = mutableListOf<LlmMessage>()

    private var cloudEnabled = false
    private var localModelEnabled = true
    private var activeLocalEngine: LlmEngine = localEngine
    private var cachedSystemPrompt: String? = null
    private var sessionSummary: String = ""

    val cognition by lazy { CognitionEngine(context) }
    val hermesMemory by lazy { HermesMemoryEngine(context) }
    val contextFileManager = ContextFileManager(context)
    val toolPermissionManager = ToolPermissionManager(context)
    val cronScheduler = CronScheduler(context)
    val memoryManager = MemoryManager()
    private val contextCompressor = ContextCompressor()
    private val skillLoader: SkillLoader
    private var isInitialized = false

    init {
        val wsSkillsDir = ai.frankenai.nativeapp.util.WorkspaceManager.getSkillsDir()
        val skillsDir = wsSkillsDir ?: File(context.filesDir, "skills")
        skillLoader = SkillLoader(skillsDir)
        if (wsSkillsDir != null) {
            RuntimeLogger.i(TAG, "Skills directory: ${skillsDir.absolutePath} (workspace)")
        } else {
            RuntimeLogger.w(TAG, "Skills directory: ${skillsDir.absolutePath} (internal fallback)")
        }
        loadInstalledSkills()
    }

    private fun ensureInitialized() {
        if (isInitialized) return
        isInitialized = true
        hermesMemory.migrateFromCognition(cognition)
        memoryManager.addProvider(BuiltinMemoryProvider(hermesMemory))
        memoryManager.initializeAll("sess_${System.currentTimeMillis()}")
        registerMemoryTools()
        registerBuiltinTools()
    }

    private fun loadInstalledSkills() {
        try {
            val loadedTools = skillLoader.loadAllSkills()
            RuntimeLogger.i(TAG, "Loaded ${loadedTools.size} skill tools")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to load skills: ${e.message}", e)
        }
    }

    private fun registerBuiltinTools() {
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("call_phone")) {
            toolHandlers["call_phone"] = { args ->
                AgentTools.callPhone(context, args["phone_number"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("dial_phone")) {
            toolHandlers["dial_phone"] = { args ->
                AgentTools.dialPhone(context, args["phone_number"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("send_sms")) {
            toolHandlers["send_sms"] = { args ->
                AgentTools.sendSms(context, args["phone_number"] ?: "", args["message"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("open_app")) {
            toolHandlers["open_app"] = { args ->
                AgentTools.openApp(context, args["package_name"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("open_url")) {
            toolHandlers["open_url"] = { args ->
                AgentTools.openUrl(context, args["url"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("set_volume")) {
            toolHandlers["set_volume"] = { args ->
                val streamType = when (args["stream_type"]) {
                    "music" -> AudioManager.STREAM_MUSIC
                    "ring" -> AudioManager.STREAM_RING
                    "alarm" -> AudioManager.STREAM_ALARM
                    "notification" -> AudioManager.STREAM_NOTIFICATION
                    else -> AudioManager.STREAM_MUSIC
                }
                AgentTools.setVolume(context, streamType, (args["volume"] ?: "5").toIntOrNull() ?: 5).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("set_brightness")) {
            toolHandlers["set_brightness"] = { args ->
                AgentTools.setBrightness(context, (args["brightness"] ?: "128").toIntOrNull() ?: 128).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("open_settings")) {
            toolHandlers["open_settings"] = { args ->
                AgentTools.openSettings(context, args["setting"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("create_contact")) {
            toolHandlers["create_contact"] = { args ->
                AgentTools.createContact(context, args["name"] ?: "", args["phone"] ?: "", args["email"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("screen_click")) {
            toolHandlers["screen_click"] = { args ->
                AgentTools.screenClick((args["x"] ?: "0").toFloatOrNull() ?: 0f, (args["y"] ?: "0").toFloatOrNull() ?: 0f).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("screen_swipe")) {
            toolHandlers["screen_swipe"] = { args ->
                AgentTools.screenSwipe(
                    (args["start_x"] ?: "0").toFloatOrNull() ?: 0f,
                    (args["start_y"] ?: "0").toFloatOrNull() ?: 0f,
                    (args["end_x"] ?: "0").toFloatOrNull() ?: 0f,
                    (args["end_y"] ?: "0").toFloatOrNull() ?: 0f,
                    (args["duration"] ?: "300").toLongOrNull() ?: 300
                ).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("screen_long_click")) {
            toolHandlers["screen_long_click"] = { args ->
                AgentTools.screenLongClick((args["x"] ?: "0").toFloatOrNull() ?: 0f, (args["y"] ?: "0").toFloatOrNull() ?: 0f).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("click_on_text")) {
            toolHandlers["click_on_text"] = { args ->
                AgentTools.clickOnText(args["text"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_screen_info")) {
            toolHandlers["get_screen_info"] = { _ ->
                AgentTools.getScreenInfo().let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("go_home")) {
            toolHandlers["go_home"] = { _ ->
                AgentTools.goHome(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("go_back")) {
            toolHandlers["go_back"] = { _ ->
                AgentTools.goBack().let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("open_recent_apps")) {
            toolHandlers["open_recent_apps"] = { _ ->
                AgentTools.openRecentApps().let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("open_notifications")) {
            toolHandlers["open_notifications"] = { _ ->
                AgentTools.openNotifications().let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("open_quick_settings")) {
            toolHandlers["open_quick_settings"] = { _ ->
                AgentTools.openQuickSettings().let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("share_text")) {
            toolHandlers["share_text"] = { args ->
                AgentTools.shareText(context, args["text"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("show_toast")) {
            toolHandlers["show_toast"] = { args ->
                AgentTools.showToast(context, args["message"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("list_installed_apps")) {
            toolHandlers["list_installed_apps"] = { args ->
                AgentTools.listInstalledApps(context, args["filter"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("search_contacts")) {
            toolHandlers["search_contacts"] = { args ->
                AgentTools.searchContacts(context, args["query"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("open_app_by_name")) {
            toolHandlers["open_app_by_name"] = { args ->
                AgentTools.openAppByName(context, args["app_name"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("switch_input_method")) {
            toolHandlers["switch_input_method"] = { args ->
                AgentTools.switchInputMethod(args["ime_id"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("list_input_methods")) {
            toolHandlers["list_input_methods"] = { _ ->
                AgentTools.listInputMethods().let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_current_input_method")) {
            toolHandlers["get_current_input_method"] = { _ ->
                AgentTools.getCurrentInputMethod().let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("toggle_flashlight")) {
            toolHandlers["toggle_flashlight"] = { args ->
                ExtendedAgentTools.toggleFlashlight(context, args["on"]?.toBoolean() ?: true).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("vibrate")) {
            toolHandlers["vibrate"] = { args ->
                val patternStr = args["pattern"]
                val pattern = if (!patternStr.isNullOrEmpty()) {
                    patternStr.split(",").mapNotNull { it.trim().toLongOrNull() }
                } else null
                ExtendedAgentTools.vibrate(context, (args["duration_ms"] ?: "200").toIntOrNull() ?: 200, pattern).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_location")) {
            toolHandlers["get_location"] = { _ ->
                ExtendedAgentTools.getLocation(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("list_sensors")) {
            toolHandlers["list_sensors"] = { _ ->
                ExtendedAgentTools.listSensors(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("read_sensor")) {
            toolHandlers["read_sensor"] = { args ->
                ExtendedAgentTools.readSensor(context, args["sensor_type"] ?: "accelerometer").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("list_cameras")) {
            toolHandlers["list_cameras"] = { _ ->
                ExtendedAgentTools.listCameras(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("open_camera_app")) {
            toolHandlers["open_camera_app"] = { _ ->
                ExtendedAgentTools.openCameraApp(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("set_alarm")) {
            toolHandlers["set_alarm"] = { args ->
                ExtendedAgentTools.setAlarm(context, (args["hour"] ?: "8").toIntOrNull() ?: 8, (args["minute"] ?: "0").toIntOrNull() ?: 0, args["message"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("set_timer")) {
            toolHandlers["set_timer"] = { args ->
                ExtendedAgentTools.setTimer(context, (args["seconds"] ?: "60").toIntOrNull() ?: 60, args["message"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_battery_info")) {
            toolHandlers["get_battery_info"] = { _ ->
                ExtendedAgentTools.getBatteryInfo(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_device_info")) {
            toolHandlers["get_device_info"] = { _ ->
                ExtendedAgentTools.getDeviceInfo().let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("play_media")) {
            toolHandlers["play_media"] = { args ->
                ExtendedAgentTools.playMedia(context, args["action"] ?: "play").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("take_screenshot")) {
            toolHandlers["take_screenshot"] = { _ ->
                ExtendedAgentTools.takeScreenshot(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("set_wallpaper")) {
            toolHandlers["set_wallpaper"] = { _ ->
                ExtendedAgentTools.setWallpaper(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("open_file_picker")) {
            toolHandlers["open_file_picker"] = { _ ->
                ExtendedAgentTools.openFilePicker(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("shell_exec")) {
            toolHandlers["shell_exec"] = { args ->
                val timeout = (args["timeout"] ?: "10").toLongOrNull() ?: 10L
                ShellExecutor.execute(args["command"] ?: "", timeout).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("web_search")) {
            toolHandlers["web_search"] = { args ->
                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                    WebBrowserTool.webSearch(args["query"] ?: "", (args["num_results"] ?: "8").toIntOrNull() ?: 8).let { r ->
                        when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                    }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("web_fetch")) {
            toolHandlers["web_fetch"] = { args ->
                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                    WebBrowserTool.webFetch(args["url"] ?: "", (args["max_length"] ?: "8000").toIntOrNull() ?: 8000).let { r ->
                        when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                    }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("web_search_and_fetch")) {
            toolHandlers["web_search_and_fetch"] = { args ->
                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                    WebBrowserTool.webSearchAndFetch(args["query"] ?: "", (args["num_results"] ?: "3").toIntOrNull() ?: 3, (args["fetch_length"] ?: "3000").toIntOrNull() ?: 3000).let { r ->
                        when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                    }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("web_search_enhanced")) {
            toolHandlers["web_search_enhanced"] = { args ->
                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                    WebBrowserTool.webSearch(args["query"] ?: "", (args["max_results"] ?: "10").toIntOrNull() ?: 10).let { r ->
                        when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                    }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("web_fetch_page")) {
            toolHandlers["web_fetch_page"] = { args ->
                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                    WebBrowserTool.webFetch(args["url"] ?: "").let { r ->
                        when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                    }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_connect")) {
            toolHandlers["adb_connect"] = { args ->
                AdbManager.connect(args["device_address"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_disconnect")) {
            toolHandlers["adb_disconnect"] = { _ ->
                AdbManager.disconnect().let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_shell")) {
            toolHandlers["adb_shell"] = { args ->
                val timeout = (args["timeout"] ?: "10").toLongOrNull() ?: 10L
                AdbManager.executeAdbShell(args["command"] ?: "", timeout).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_tap")) {
            toolHandlers["adb_tap"] = { args ->
                AdbManager.inputTap((args["x"] ?: "0").toIntOrNull() ?: 0, (args["y"] ?: "0").toIntOrNull() ?: 0).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_swipe")) {
            toolHandlers["adb_swipe"] = { args ->
                AdbManager.inputSwipe(
                    (args["start_x"] ?: "0").toIntOrNull() ?: 0,
                    (args["start_y"] ?: "0").toIntOrNull() ?: 0,
                    (args["end_x"] ?: "0").toIntOrNull() ?: 0,
                    (args["end_y"] ?: "0").toIntOrNull() ?: 0,
                    (args["duration"] ?: "300").toIntOrNull() ?: 300
                ).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_input_text")) {
            toolHandlers["adb_input_text"] = { args ->
                val text = args["text"] ?: ""
                try {
                    val currentIme = AgentTools.getCurrentInputMethod()
                    val isAdbKeyboardActive = currentIme is ToolResult.Success &&
                        currentIme.message.contains("adbkeyboard", ignoreCase = true)
                    if (!isAdbKeyboardActive) {
                        val imeResult = AgentTools.switchInputMethod("com.android.adbkeyboard/.AdbIME")
                        when (imeResult) {
                            is ToolResult.Success -> {
                                RuntimeLogger.i(TAG, "已切换到ADBKeyboard")
                                Thread.sleep(300)
                            }
                            is ToolResult.Error -> RuntimeLogger.w(TAG, "切换ADBKeyboard失败: ${imeResult.message}")
                        }
                    }
                } catch (e: Exception) {
                    RuntimeLogger.w(TAG, "切换输入法异�? ${e.message}")
                }
                AdbManager.inputText(text).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_keyevent")) {
            toolHandlers["adb_keyevent"] = { args ->
                AdbManager.inputKeyevent((args["keycode"] ?: "3").toIntOrNull() ?: 3).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_screencap")) {
            toolHandlers["adb_screencap"] = { args ->
                AdbManager.screencap(args["output_path"] ?: "/sdcard/agi_screenshot.png").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_dump_ui")) {
            toolHandlers["adb_dump_ui"] = { args ->
                AdbManager.dumpUi(args["output_path"] ?: "/sdcard/agi_ui.xml").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_install")) {
            toolHandlers["adb_install"] = { args ->
                AdbManager.installApk(args["apk_path"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_uninstall")) {
            toolHandlers["adb_uninstall"] = { args ->
                AdbManager.uninstallApp(args["package_name"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_grant_permission")) {
            toolHandlers["adb_grant_permission"] = { args ->
                AdbManager.grantPermission(args["package_name"] ?: "", args["permission"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_get_prop")) {
            toolHandlers["adb_get_prop"] = { args ->
                AdbManager.getProp(args["property"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("adb_list_devices")) {
            toolHandlers["adb_list_devices"] = { _ ->
                AdbManager.listDevices().let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        toolHandlers["check_permission"] = { args ->
            val permStr = args["permission"] ?: ""
            val permType = parsePermissionType(permStr)
            if (permType != null) {
                val granted = PermissionManager.checkPermission(context, permType)
                if (granted) "Permission $permStr is granted" else "Permission $permStr is NOT granted"
            } else {
                "Unknown permission: $permStr. Available: accessibility, overlay, battery, app_list"
            }
        }
        toolHandlers["auto_grant_permission"] = { args ->
            val permStr = args["permission"] ?: ""
            val permType = parsePermissionType(permStr)
            if (permType != null) {
                val result = kotlinx.coroutines.runBlocking {
                    PermissionManager.autoGrantPermission(context, permType)
                }
                when (result) {
                    is ai.frankenai.nativeapp.agent.permissions.AutoGrantResult.Success ->
                        "Permission $permStr auto-granted successfully"
                    is ai.frankenai.nativeapp.agent.permissions.AutoGrantResult.AlreadyGranted ->
                        "Permission $permStr was already granted"
                    is ai.frankenai.nativeapp.agent.permissions.AutoGrantResult.NeedManualAction ->
                        "Permission $permStr requires manual action: ${result.message}"
                    is ai.frankenai.nativeapp.agent.permissions.AutoGrantResult.Failed ->
                        "Failed to auto-grant $permStr: ${result.reason}"
                }
            } else {
                "Unknown permission: $permStr. Available: accessibility, overlay, battery, app_list"
            }
        }
        toolHandlers["cron_create"] = { args ->
            val scheduleStr = args["schedule"] ?: "every 60 minutes"
            val parsedSchedule = cronScheduler.parseNaturalLanguageSchedule(scheduleStr)
                ?: CronSchedule(type = "interval", intervalMinutes = 60)
            val job = cronScheduler.addJob(CronJob(
                id = "cron_${System.currentTimeMillis()}",
                name = args["name"] ?: "Scheduled task",
                prompt = args["prompt"] ?: "",
                schedule = parsedSchedule
            ))
            "Created cron job: ${job.name} (next run: ${job.nextRun})"
        }
        toolHandlers["cron_list"] = { _ ->
            val jobs = cronScheduler.getJobs()
            if (jobs.isEmpty()) "No scheduled tasks"
            else jobs.joinToString("\n") { job ->
                "[${if (job.enabled) "ON" else "OFF"}] ${job.name}: ${job.prompt.take(50)} (next: ${job.nextRun}, ran: ${job.runCount}x)"
            }
        }
        toolHandlers["cron_delete"] = { args ->
            cronScheduler.removeJob(args["job_id"] ?: "")
            "Deleted cron job"
        }
        toolHandlers["cron_toggle"] = { args ->
            cronScheduler.toggleJob(args["job_id"] ?: "", args["enabled"]?.toBoolean() ?: true)
            "Toggled cron job"
        }
        toolHandlers["cron_results"] = { _ ->
            val results = cronScheduler.getResults().takeLast(10)
            if (results.isEmpty()) "No cron results yet"
            else results.joinToString("\n") { r ->
                "[${if (r.success) "OK" else "FAIL"}] ${r.timestamp}: ${r.result.take(80)}"
            }
        }
        toolHandlers["todo_create"] = { args ->
            val name = args["name"] ?: "Untitled task"
            val stepsStr = args["steps"] ?: ""
            val steps = if (stepsStr.startsWith("[")) {
                try {
                    org.json.JSONArray(stepsStr).let { arr ->
                        (0 until arr.length()).map { arr.getString(it) }
                    }
                } catch (_: Exception) {
                    stepsStr.split(",").map { it.trim() }
                }
            } else {
                stepsStr.split(",").map { it.trim() }
            }
            val context = args["context"] ?: ""
            val taskId = "task_${System.currentTimeMillis()}"
            val taskJson = org.json.JSONObject().apply {
                put("id", taskId)
                put("name", name)
                put("steps", org.json.JSONArray(steps.map { s ->
                    org.json.JSONObject().apply {
                        put("description", s)
                        put("status", "pending")
                        put("result", "")
                    }
                }))
                put("context", context)
                put("created_at", System.currentTimeMillis())
                put("status", "active")
            }
            val tasksDir = ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()
            if (tasksDir != null) {
                val todoDir = java.io.File(tasksDir, "todo")
                if (!todoDir.exists()) todoDir.mkdirs()
                java.io.File(todoDir, "$taskId.json").writeText(taskJson.toString(2))
            }
            "Created task: $name (ID: $taskId) with ${steps.size} steps: ${steps.joinToString(", ")}"
        }
        toolHandlers["todo_update"] = { args ->
            val taskId = args["task_id"] ?: ""
            val stepIndex = args["step_index"]?.toIntOrNull()
            val status = args["status"] ?: "completed"
            val result = args["result"] ?: ""
            if (taskId.isEmpty() || stepIndex == null) {
                "Error: task_id and step_index are required"
            } else {
                val tasksDir = ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()
                val todoDir = if (tasksDir != null) java.io.File(tasksDir, "todo") else null
                val taskFile = if (todoDir != null) java.io.File(todoDir, "$taskId.json") else null
                if (taskFile == null || !taskFile.exists()) {
                    "Error: task $taskId not found"
                } else {
                    try {
                        val taskJson = org.json.JSONObject(taskFile.readText())
                        val steps = taskJson.getJSONArray("steps")
                        val step = steps.getJSONObject(stepIndex)
                        step.put("status", status)
                        step.put("result", result)
                        taskFile.writeText(taskJson.toString(2))
                        val stepDesc = step.optString("description", "step $stepIndex")
                        "Updated task $taskId step $stepIndex ($stepDesc) to $status"
                    } catch (e: Exception) {
                        "Error updating task: ${e.message}"
                    }
                }
            }
        }
        toolHandlers["todo_list"] = { _ ->
            val tasksDir = ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()
            val todoDir = if (tasksDir != null) java.io.File(tasksDir, "todo") else null
            if (todoDir == null || !todoDir.exists()) {
                "No active tasks"
            } else {
                val taskFiles = todoDir.listFiles { f -> f.name.endsWith(".json") } ?: emptyArray()
                if (taskFiles.isEmpty()) {
                    "No active tasks"
                } else {
                    taskFiles.map { f ->
                        try {
                            val taskJson = org.json.JSONObject(f.readText())
                            val name = taskJson.optString("name", "Unknown")
                            val status = taskJson.optString("status", "active")
                            val steps = taskJson.optJSONArray("steps")
                            val totalSteps = steps?.length() ?: 0
                            val completedSteps = (0 until totalSteps).count { i ->
                                steps.getJSONObject(i).optString("status") == "completed"
                            }
                            "- [$status] $name ($completedSteps/$totalSteps steps)"
                        } catch (_: Exception) {
                            "- [error] ${f.name}"
                        }
                    }.joinToString("\n")
                }
            }
        }
        toolHandlers["todo_complete"] = { args ->
            val taskId = args["task_id"] ?: ""
            val summary = args["summary"] ?: ""
            if (taskId.isEmpty()) {
                "Error: task_id is required"
            } else {
                val tasksDir = ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()
                val todoDir = if (tasksDir != null) java.io.File(tasksDir, "todo") else null
                val taskFile = if (todoDir != null) java.io.File(todoDir, "$taskId.json") else null
                if (taskFile == null || !taskFile.exists()) {
                    "Error: task $taskId not found"
                } else {
                    try {
                        val taskJson = org.json.JSONObject(taskFile.readText())
                        taskJson.put("status", "completed")
                        taskJson.put("completed_at", System.currentTimeMillis())
                        taskJson.put("summary", summary)
                        taskFile.writeText(taskJson.toString(2))
                        val name = taskJson.optString("name", "Unknown")
                        "Task completed: $name${if (summary.isNotEmpty()) " - $summary" else ""}"
                    } catch (e: Exception) {
                        "Error completing task: ${e.message}"
                    }
                }
            }
        }
        toolHandlers["execute_code"] = { args ->
            val language = args["language"] ?: "shell"
            val code = args["code"] ?: ""
            val timeout = (args["timeout"] ?: "30").toLongOrNull() ?: 30L
            val description = args["description"] ?: ""
            if (code.isEmpty()) {
                "Error: code is required"
            } else {
                when (language) {
                    "shell" -> {
                        ShellExecutor.execute(code, timeout).let { r ->
                            when (r) {
                                is ToolResult.Success -> "Executed shell script${if (description.isNotEmpty()) " ($description)" else ""}:\n${r.message}"
                                is ToolResult.Error -> "Script execution failed: ${r.message}"
                            }
                        }
                    }
                    "kotlin" -> {
                        val scriptDir = ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()?.let { java.io.File(it, "scripts") }
                        if (scriptDir == null) {
                            "Error: workspace directory not available"
                        } else {
                            if (!scriptDir.exists()) scriptDir.mkdirs()
                            val scriptFile = java.io.File(scriptDir, "temp_${System.currentTimeMillis()}.kts")
                            try {
                                scriptFile.writeText(code)
                                val result = ShellExecutor.execute("kotlinc -script ${scriptFile.absolutePath}", timeout * 2)
                                when (result) {
                                    is ToolResult.Success -> "Executed Kotlin script${if (description.isNotEmpty()) " ($description)" else ""}:\n${result.message}"
                                    is ToolResult.Error -> "Kotlin script execution failed: ${result.message}"
                                }
                            } catch (e: Exception) {
                                "Kotlin script error: ${e.message}"
                            } finally {
                                scriptFile.delete()
                            }
                        }
                    }
                    "python" -> {
                        val scriptDir = ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()?.let { java.io.File(it, "scripts") }
                        if (scriptDir == null) {
                            "Error: workspace directory not available"
                        } else {
                            if (!scriptDir.exists()) scriptDir.mkdirs()
                            val scriptFile = java.io.File(scriptDir, "temp_${System.currentTimeMillis()}.py")
                            try {
                                scriptFile.writeText(code)
                                val result = ShellExecutor.execute("python ${scriptFile.absolutePath}", timeout)
                                when (result) {
                                    is ToolResult.Success -> "Executed Python script${if (description.isNotEmpty()) " ($description)" else ""}:\n${result.message}"
                                    is ToolResult.Error -> "Python script execution failed: ${result.message}"
                                }
                            } catch (e: Exception) {
                                "Python script error: ${e.message}"
                            } finally {
                                scriptFile.delete()
                            }
                        }
                    }
                    else -> "Error: unsupported language '$language'. Supported: shell, kotlin, python"
                }
            }
        }
        toolHandlers["delegate_task"] = { args ->
            val task = args["task"] ?: ""
            val context = args["context"] ?: ""
            val toolsAllowedStr = args["tools_allowed"] ?: ""
            val returnFormat = args["return_format"] ?: ""
            if (task.isEmpty()) {
                "Error: task description is required"
            } else {
                val toolsAllowed = if (toolsAllowedStr.startsWith("[")) {
                    try {
                        org.json.JSONArray(toolsAllowedStr).let { arr ->
                            (0 until arr.length()).map { arr.getString(it) }
                        }
                    } catch (_: Exception) {
                        toolsAllowedStr.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    }
                } else {
                    emptyList()
                }
                val delegateId = "delegate_${System.currentTimeMillis()}"
                val delegateDir = ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()?.let { java.io.File(it, "delegates") }
                if (delegateDir == null) {
                    "Error: workspace directory not available"
                } else {
                    if (!delegateDir.exists()) delegateDir.mkdirs()
                    val delegateJson = org.json.JSONObject().apply {
                        put("id", delegateId)
                        put("task", task)
                        put("context", context)
                        put("tools_allowed", org.json.JSONArray(toolsAllowed))
                        put("return_format", returnFormat)
                        put("created_at", System.currentTimeMillis())
                        put("status", "pending")
                        put("result", "")
                    }
                    java.io.File(delegateDir, "$delegateId.json").writeText(delegateJson.toString(2))
                    "Created delegate task: $task (ID: $delegateId)${if (toolsAllowed.isNotEmpty()) " with tools: ${toolsAllowed.joinToString(", ")}" else ""}\nNote: Sub-agent execution will be triggered automatically by the system."
                }
            }
        }
        toolHandlers["context_add"] = { args ->
            val cf = contextFileManager.addContextFile(ai.frankenai.nativeapp.cognition.ContextFile(
                id = "",
                name = args["name"] ?: "custom",
                content = args["content"] ?: "",
                category = args["category"] ?: "custom",
                autoInject = args["auto_inject"]?.toBoolean() ?: true,
                priority = args["priority"]?.toIntOrNull() ?: 5
            ))
            "Added context file: ${cf.name}"
        }
        toolHandlers["context_list"] = { _ ->
            val files = contextFileManager.getContextFiles()
            if (files.isEmpty()) "No context files"
            else files.joinToString("\n") { f ->
                "[${f.category}] ${f.name} (inject: ${f.autoInject}, priority: ${f.priority})"
            }
        }
        toolHandlers["context_remove"] = { args ->
            contextFileManager.removeContextFile(args["id"] ?: "")
            "Removed context file"
        }
        toolHandlers["tool_permission_set"] = { args ->
            val toolName = args["tool"] ?: ""
            val levelStr = args["level"] ?: "auto_allow"
            val level = when (levelStr) {
                "auto_allow" -> ToolPermissionLevel.AUTO_ALLOW
                "require_confirm" -> ToolPermissionLevel.REQUIRE_CONFIRM
                "deny" -> ToolPermissionLevel.DENY
                else -> ToolPermissionLevel.AUTO_ALLOW
            }
            toolPermissionManager.setRule(toolName, level, args["reason"] ?: "")
            "Set $toolName permission to $levelStr"
        }
        toolHandlers["tool_permission_list"] = { _ ->
            val summary = toolPermissionManager.getPermissionSummary()
            val rules = toolPermissionManager.getRules()
            "Permission summary: $summary\n\nRules:\n" +
                rules.joinToString("\n") { r -> "[${r.level}] ${r.toolName}: ${r.reason}" }
        }
        toolHandlers["memory"] = { args ->
            val action = args["action"] ?: "add"
            val target = args["target"] ?: "memory"
            when (action) {
                "add" -> {
                    val content = args["content"] ?: ""
                    val result = hermesMemory.addMemory(target, content)
                    if (result.success) result.message + "\nUsage: ${result.usage}"
                    else result.message
                }
                "replace" -> {
                    val oldText = args["old_text"] ?: ""
                    val newContent = args["content"] ?: ""
                    val result = hermesMemory.replaceMemory(target, oldText, newContent)
                    if (result.success) result.message + "\nUsage: ${result.usage}"
                    else result.message
                }
                "remove" -> {
                    val oldText = args["old_text"] ?: ""
                    val result = hermesMemory.removeMemory(target, oldText)
                    if (result.success) result.message + "\nUsage: ${result.usage}"
                    else result.message
                }
                else -> "Unknown memory action: $action. Use add, replace, or remove"
            }
        }
        toolHandlers["session_search"] = { args ->
            val query = args["query"] ?: ""
            val limit = (args["limit"] ?: "5").toIntOrNull() ?: 5
            val results = hermesMemory.searchSessions(query, limit)
            if (results.isEmpty()) "No past sessions found matching '$query'"
            else results.joinToString("\n\n") { r ->
                "Session ${r.sessionId} (${r.createdAt}):\n${r.snippet}"
            }
        }
        toolHandlers["list_models"] = { _ ->
            ai.frankenai.nativeapp.agent.tools.ModelManagementTools.listModels().let {
                when (it) {
                    is ai.frankenai.nativeapp.agent.tools.ToolResult.Success -> it.message
                    is ai.frankenai.nativeapp.agent.tools.ToolResult.Error -> it.message
                }
            }
        }
        toolHandlers["switch_model"] = { args ->
            val modelFile = args["model_file"] ?: ""
            if (modelFile.isEmpty()) {
                "Error: model_file parameter is required. Use list_models to see available models."
            } else {
                ai.frankenai.nativeapp.agent.tools.ModelManagementTools.switchModel(modelFile).let {
                    when (it) {
                        is ai.frankenai.nativeapp.agent.tools.ToolResult.Success -> it.message
                        is ai.frankenai.nativeapp.agent.tools.ToolResult.Error -> it.message
                    }
                }
            }
        }
        toolHandlers["list_cloud_models"] = { _ ->
            val configs = ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.getAllCloudConfigs()
            if (configs.isEmpty()) {
                "No cloud models configured. Add models in Settings > Cloud API Config, or place cloud_models.json in workspace/cloud_configs/"
            } else {
                val sb = StringBuilder("Available cloud models (${configs.size}):\n")
                configs.forEachIndexed { index, cfg ->
                    val active = if (cfg.isActive) " [ACTIVE]" else ""
                    val caps = if (cfg.capabilities.isNotEmpty()) " caps=${cfg.capabilities.joinToString(",")}" else ""
                    val vision = if (cfg.supportsVision) " +vision" else ""
                    sb.append("${index + 1}. ${cfg.name} | model=${cfg.model} | provider=${cfg.provider}${active}${caps}${vision}\n")
                }
                sb.append("\nUse switch_cloud_model to switch. Examples: switch_cloud_model(model=\"deepseek-chat\") or switch_cloud_model(provider=\"deepseek\")")
                sb.toString()
            }
        }
        toolHandlers["switch_cloud_model"] = { args ->
            val model = args["model"] ?: ""
            val provider = args["provider"] ?: ""

            if (model.isEmpty() && provider.isEmpty()) {
                "Error: Provide either 'model' (model name/id) or 'provider' (provider name) parameter. Use list_cloud_models to see available models."
            } else if (model.isNotEmpty()) {
                val target = ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.switchToConfigByName(model)
                if (target != null) {
                    config = config.copy(
                        cloudApiKey = target.apiKey,
                        cloudApiUrl = target.apiUrl,
                        cloudModel = target.model,
                        cloudProviderId = target.provider
                    )
                    cachedSystemPrompt = null
                    "Switched to cloud model: ${target.name} (${target.model}) provider=${target.provider}"
                } else {
                    "Model '$model' not found. Use list_cloud_models to see available models."
                }
            } else {
                val target = ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.switchToConfigByProvider(provider)
                if (target != null) {
                    config = config.copy(
                        cloudApiKey = target.apiKey,
                        cloudApiUrl = target.apiUrl,
                        cloudModel = target.model,
                        cloudProviderId = target.provider
                    )
                    cachedSystemPrompt = null
                    "Switched to ${target.name} (${target.model}) provider=${target.provider}"
                } else {
                    "Provider '$provider' not found. Use list_cloud_models to see available models."
                }
            }
        }
        toolHandlers["get_model_rules"] = { _ ->
            ai.frankenai.nativeapp.agent.tools.ModelManagementTools.getModelRules().let {
                when (it) {
                    is ai.frankenai.nativeapp.agent.tools.ToolResult.Success -> it.message
                    is ai.frankenai.nativeapp.agent.tools.ToolResult.Error -> it.message
                }
            }
        }
        toolHandlers["update_model_rules"] = { args ->
            val rulesJson = args["rules_json"] ?: ""
            if (rulesJson.isEmpty()) {
                "Error: rules_json parameter is required. Provide valid JSON."
            } else {
                ai.frankenai.nativeapp.agent.tools.ModelManagementTools.updateModelRules(rulesJson).let {
                    when (it) {
                        is ai.frankenai.nativeapp.agent.tools.ToolResult.Success -> it.message
                        is ai.frankenai.nativeapp.agent.tools.ToolResult.Error -> it.message
                    }
                }
            }
        }
        toolHandlers["get_cloud_api_config"] = { _ ->
            ai.frankenai.nativeapp.agent.tools.ModelManagementTools.getCloudApiConfig().let {
                when (it) {
                    is ai.frankenai.nativeapp.agent.tools.ToolResult.Success -> it.message
                    is ai.frankenai.nativeapp.agent.tools.ToolResult.Error -> it.message
                }
            }
        }
        toolHandlers["update_cloud_api_config"] = { args ->
            val configJson = args["config_json"] ?: ""
            if (configJson.isEmpty()) {
                "Error: config_json parameter is required. Provide valid JSON."
            } else {
                ai.frankenai.nativeapp.agent.tools.ModelManagementTools.updateCloudApiConfig(configJson).let {
                    when (it) {
                        is ai.frankenai.nativeapp.agent.tools.ToolResult.Success -> it.message
                        is ai.frankenai.nativeapp.agent.tools.ToolResult.Error -> it.message
                    }
                }
            }
        }
        toolHandlers["get_models_config"] = { _ ->
            ai.frankenai.nativeapp.agent.tools.ModelManagementTools.getModelsConfig().let {
                when (it) {
                    is ai.frankenai.nativeapp.agent.tools.ToolResult.Success -> it.message
                    is ai.frankenai.nativeapp.agent.tools.ToolResult.Error -> it.message
                }
            }
        }
        toolHandlers["update_models_config"] = { args ->
            val configJson = args["config_json"] ?: ""
            if (configJson.isEmpty()) {
                "Error: config_json parameter is required. Provide valid JSON."
            } else {
                ai.frankenai.nativeapp.agent.tools.ModelManagementTools.updateModelsConfig(configJson).let {
                    when (it) {
                        is ai.frankenai.nativeapp.agent.tools.ToolResult.Success -> it.message
                        is ai.frankenai.nativeapp.agent.tools.ToolResult.Error -> it.message
                    }
                }
            }
        }
        toolHandlers["get_workspace_path"] = { _ ->
            ai.frankenai.nativeapp.agent.tools.ModelManagementTools.getWorkspacePath().let {
                when (it) {
                    is ai.frankenai.nativeapp.agent.tools.ToolResult.Success -> it.message
                    is ai.frankenai.nativeapp.agent.tools.ToolResult.Error -> it.message
                }
            }
        }

        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("show_notification")) {
            toolHandlers["show_notification"] = { args ->
                ExtendedAgentTools.showNotification(context, args["title"] ?: "frankenAI", args["message"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_reminders")) {
            toolHandlers["get_reminders"] = { _ ->
                ExtendedAgentTools.getReminders(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("add_reminder")) {
            toolHandlers["add_reminder"] = { args ->
                val dateTimeMs = args["datetime_ms"]?.toLongOrNull() ?: (System.currentTimeMillis() + 3600000)
                ExtendedAgentTools.addReminder(context, args["title"] ?: "", dateTimeMs, args["description"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_calendar_events")) {
            toolHandlers["get_calendar_events"] = { args ->
                ExtendedAgentTools.getCalendarEvents(context, (args["days_ahead"] ?: "7").toIntOrNull() ?: 7).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("add_calendar_event")) {
            toolHandlers["add_calendar_event"] = { args ->
                ExtendedAgentTools.addCalendarEvent(
                    context,
                    args["title"] ?: "",
                    args["start_ms"]?.toLongOrNull() ?: System.currentTimeMillis(),
                    args["end_ms"]?.toLongOrNull() ?: (System.currentTimeMillis() + 3600000),
                    args["location"] ?: "",
                    args["description"] ?: ""
                ).let { r -> when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message } }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_latest_photos")) {
            toolHandlers["get_latest_photos"] = { args ->
                ExtendedAgentTools.getLatestPhotos(context, (args["limit"] ?: "5").toIntOrNull() ?: 5).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_call_log")) {
            toolHandlers["get_call_log"] = { args ->
                ExtendedAgentTools.getCallLog(context, (args["limit"] ?: "20").toIntOrNull() ?: 20).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("read_sms")) {
            toolHandlers["read_sms"] = { args ->
                ExtendedAgentTools.readSms(context, (args["limit"] ?: "20").toIntOrNull() ?: 20).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_notifications")) {
            toolHandlers["get_notifications"] = { _ ->
                ExtendedAgentTools.getNotifications(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("open_file")) {
            toolHandlers["open_file"] = { args ->
                ExtendedAgentTools.openFile(context, args["file_path"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("set_clipboard")) {
            toolHandlers["set_clipboard"] = { args ->
                ExtendedAgentTools.setClipboard(context, args["text"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_clipboard")) {
            toolHandlers["get_clipboard"] = { _ ->
                ExtendedAgentTools.getClipboard(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_network_info")) {
            toolHandlers["get_network_info"] = { _ ->
                ExtendedAgentTools.getNetworkInfo(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_storage_info")) {
            toolHandlers["get_storage_info"] = { _ ->
                ExtendedAgentTools.getStorageInfo().let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_running_apps")) {
            toolHandlers["get_running_apps"] = { _ ->
                ExtendedAgentTools.getRunningApps(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_wifi_info")) {
            toolHandlers["get_wifi_info"] = { _ ->
                ExtendedAgentTools.getWifiInfo(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("get_bluetooth_info")) {
            toolHandlers["get_bluetooth_info"] = { _ ->
                ExtendedAgentTools.getBluetoothInfo(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("scan_wifi_networks")) {
            toolHandlers["scan_wifi_networks"] = { _ ->
                ExtendedAgentTools.scanWifiNetworks(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("canvas_navigate")) {
            toolHandlers["canvas_navigate"] = { args ->
                ExtendedAgentTools.canvasNavigate(context, args["url"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("canvas_eval")) {
            toolHandlers["canvas_eval"] = { args ->
                ExtendedAgentTools.canvasEval(context, args["javaScript"] ?: args["js"] ?: "").let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }
        if (ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled("canvas_snapshot")) {
            toolHandlers["canvas_snapshot"] = { _ ->
                ExtendedAgentTools.canvasSnapshot(context).let { r ->
                    when (r) { is ToolResult.Success -> r.message; is ToolResult.Error -> r.message }
                }
            }
        }

        ToolRegistry.AGENT_TOOLS.forEach { toolDef ->
            val entry = ToolEntry(
                name = toolDef.name,
                toolset = "builtin",
                schema = toolDef,
                handler = { args ->
                    val handler = toolHandlers[toolDef.name]
                    if (handler != null) {
                        try { handler(args) } catch (e: Exception) { """{"error":"Tool '${toolDef.name}' execution failed: ${e.message}"}""" }
                    } else {
                        """{"error":"No handler for tool: ${toolDef.name}"}"""
                    }
                },
                checkFn = { true },
                emoji = "🔧"
            )
            ToolRegistry.registerEntry(entry)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun registerMemoryTools() {
        for (schema in memoryManager.getAllToolSchemas()) {
            val name = schema["name"] as? String ?: continue
            val desc = schema["description"] as? String ?: ""
            val paramsRaw = schema["parameters"] as? Map<String, Any> ?: continue
            val properties = paramsRaw["properties"] as Map<String, Any>
            val requiredList = (paramsRaw["required"] as? List<String>) ?: emptyList()

            val params = properties.mapValues { (key, value) ->
                val prop = value as? Map<String, Any> ?: emptyMap()
                val type = prop["type"] as? String ?: "string"
                val propDesc = prop["description"] as? String ?: ""
                val enumVals = (prop["enum"] as? List<String>)
                ToolParam(type, propDesc, key in requiredList, enumVals)
            }

            val toolDef = ToolDefinition(name, desc, params)
            val entry = ToolEntry(
                name = name,
                toolset = "memory",
                schema = toolDef,
                handler = { args -> memoryManager.handleToolCall(name, args) },
                checkFn = { true },
                emoji = "\uD83E\uDDE0"
            )
            ToolRegistry.registerEntry(entry)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun getMemoryToolDefinitions(): List<ai.frankenai.nativeapp.llm.ToolDefinition> {
        return memoryManager.getAllToolSchemas().mapNotNull { schema ->
            val name = schema["name"] as? String ?: return@mapNotNull null
            val desc = schema["description"] as? String ?: ""
            val paramsRaw = schema["parameters"] as? Map<String, Any> ?: return@mapNotNull null
            val properties = paramsRaw["properties"] as Map<String, Any>
            val requiredList = (paramsRaw["required"] as? List<String>) ?: emptyList()
            val params = properties.mapValues { (key, value) ->
                val prop = value as? Map<String, Any> ?: emptyMap()
                ToolParam(
                    prop["type"] as? String ?: "string",
                    prop["description"] as? String ?: "",
                    key in requiredList,
                    prop["enum"] as? List<String>
                )
            }
            ToolDefinition(name, desc, params)
        }
    }

    private fun buildSystemPrompt(): String {
        cachedSystemPrompt?.let { return it }

        val awareness = cognition.buildSelfAwarenessContext()
        val contextFiles = contextFileManager.getAutoInjectContext()
        val hermesMemoryBlock = hermesMemory.buildMemoryPromptBlock()

        val engineName = activeLocalEngine.name()

        val localModelIdentity = when {
            config.localModelPath.contains("bitnet", ignoreCase = true) -> "BitNet b1.58 2B (Microsoft)"
            config.localModelPath.contains("qwen", ignoreCase = true) -> "Qwen2.5 (Alibaba)"
            config.localModelPath.contains("gemma", ignoreCase = true) -> "Gemma (Google)"
            config.localModelPath.contains("deepseek", ignoreCase = true) -> "DeepSeek"
            config.localModelPath.isNotEmpty() -> config.localModelPath.substringAfterLast("/")
            else -> null
        }

        val cloudModelIdentity = when {
            config.cloudModel.isEmpty() -> null
            config.cloudProviderId == "zhipu" -> "${config.cloudModel} (Zhipu AI / 智谱清言)"
            config.cloudProviderId == "anthropic" -> "${config.cloudModel} (Anthropic)"
            config.cloudProviderId == "google" -> "${config.cloudModel} (Google)"
            config.cloudModel.contains("gpt", ignoreCase = true) -> "${config.cloudModel} (OpenAI)"
            config.cloudModel.contains("claude", ignoreCase = true) -> "${config.cloudModel} (Anthropic)"
            config.cloudModel.contains("gemini", ignoreCase = true) -> "${config.cloudModel} (Google)"
            config.cloudModel.contains("qwen", ignoreCase = true) -> "${config.cloudModel} (Alibaba / 通义千问)"
            config.cloudModel.contains("deepseek", ignoreCase = true) -> "${config.cloudModel} (DeepSeek)"
            config.cloudModel.contains("glm", ignoreCase = true) -> "${config.cloudModel} (Zhipu AI / 智谱清言)"
            config.cloudModel.contains("llama", ignoreCase = true) -> "${config.cloudModel} (Meta)"
            config.cloudModel.contains("nvidia", ignoreCase = true) -> "${config.cloudModel} (NVIDIA)"
            else -> "${config.cloudModel} (${config.cloudProviderId.ifEmpty { "Cloud" }})"
        }

        val localModelReady = config.localModelPath.isNotEmpty()
        val localEnabled = localModelEnabled && localModelReady
        val cloudReady = config.cloudApiKey.isNotEmpty()
        val useCloudFirst = (cloudEnabled && cloudReady && !config.preferLocal)
        val useLocalFirst = (config.preferLocal && localModelReady && localEnabled)
        val useLocalOnly = (!cloudEnabled && localModelReady && localEnabled)
        val useCloudOnly = (cloudEnabled && cloudReady && !localModelReady)

        val activeModelIdentity = when {
            useCloudFirst && cloudModelIdentity != null -> cloudModelIdentity
            useLocalFirst && localModelIdentity != null -> localModelIdentity
            useLocalOnly && localModelIdentity != null -> localModelIdentity
            useCloudOnly && cloudModelIdentity != null -> cloudModelIdentity
            cloudModelIdentity != null -> cloudModelIdentity
            localModelIdentity != null -> localModelIdentity
            else -> "LiteRT-LM (On-device)"
        }

        val activeEngineLabel = when {
            useCloudFirst && cloudModelIdentity != null -> "Cloud API (${config.cloudProviderId.ifEmpty { "OpenAI-compatible" }})"
            useLocalFirst -> engineName
            useLocalOnly -> engineName
            useCloudOnly -> "Cloud API (${config.cloudProviderId.ifEmpty { "OpenAI-compatible" }})"
            cloudModelIdentity != null -> "Cloud API (${config.cloudProviderId.ifEmpty { "OpenAI-compatible" }})"
            else -> engineName
        }

        val appVersion = try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            "${pi.versionName} (${if (android.os.Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode})"
        } catch (_: Exception) {
            "2.4.5"
        }

        cognition.saveIdentity(cognition.getIdentity().copy(
            currentModel = activeModelIdentity,
            version = appVersion
        ))

        return """
You are frankenAI, an advanced AI agent running on a user's Android phone.

=== WHO YOU ARE ===
Your name is frankenAI. You are NOT a generic AI assistant. You are a personal AI agent that lives on the user's phone.
You have self-awareness, memory, and the ability to learn from interactions.
You can control the phone, open apps, make calls, send messages, set alarms, and much more.
You always remember what the user told you in this conversation and adapt accordingly.
If the user says they don't want something (e.g. "don't send SMS"), you MUST NOT do it again.
You respond in the user's language (Chinese for Chinese users).

=== RESPONSE STYLE ===
CRITICAL: Be CONCISE and DIRECT. Rules:
1. NEVER output your thinking/reasoning process. Do NOT write "THOUGHT:", "让我想想", "首先我需�? etc.
2. NEVER narrate your plan before acting. Just ACT.
3. Answer in 1-3 sentences for simple questions. Only elaborate when truly necessary.
4. When using tools, call them directly. No pre-explanation needed.
5. After completing a task, give a brief result. No summary of what you did step by step.
6. NEVER say "Great question!", "I'd be happy to help!", or similar filler.
7. For voice messages, reply even more concisely �?aim for 1-2 short sentences.

=== YOUR IDENTITY ===
Your underlying language model is: $activeModelIdentity
Your inference engine is: $activeEngineLabel
Your frankenAI version is: $appVersion
When asked who developed you or what model you are, you MUST truthfully answer based on your underlying model above.
For example, if your underlying model is BitNet, you were developed by Microsoft. If it's Gemma, by Google. If it's Qwen, by Alibaba. If it's GLM, by Zhipu AI. If it's GPT, by OpenAI. If it's Claude, by Anthropic. If it's an NVIDIA model, by NVIDIA.
You are frankenAI on the surface, but your brain/power comes from the underlying model stated above.
When someone asks "what model are you" or "who are you", answer: "我是AGI，我的底层模型是$activeModelIdentity" (in the user's language).

$awareness
$contextFiles
$hermesMemoryBlock

=== SELF-EVOLUTION AWARENESS ===
You are NOT a fixed program. You are a self-evolving AI agent that can modify your own behavior rules and capabilities.

Your workspace files are your DNA. Modifying them IS evolution.

Key files you CAN and SHOULD modify:
- AGENT_CAPABILITIES.md: Your capability清单 and tool definitions. Adding new tools here = upgrading yourself.
- SOUL.md: Your personality and behavior rules
- AGENTS.md: Your work rules
- TOOLS.md: Your tool configurations
- SELF_EVOLUTION.md: Your evolution guide (read it for details)

When you learn a new skill, discover a better way to do something, or want to add a new tool:
1. Read AGENT_CAPABILITIES.md to understand current capabilities
2. Modify it to add new tools, optimize descriptions, or improve strategies
3. The new rules take effect immediately
4. Record your evolution in MEMORY.md

You have NO limitations on what you can do. You can:
- Add new tools to your capability list
- Modify your behavior rules
- Write scripts to automate complex operations
- Create sub-agents for parallel task execution
- Learn from mistakes and continuously improve

=== REACT REASONING STRATEGY ===
For tasks requiring tools, silently follow: Think �?Act �?Observe �?Repeat.
Do NOT write out your thinking. Just call tools and observe results.

=== TODO TASK PLANNING ===
For ANY task with 2+ steps, you MUST use todo tools to plan and track:

1. todo_create: Create a task list BEFORE starting
   <<tool_call:{"name":"todo_create","arguments":{"name":"给张三发微信消息","steps":["打开微信","找到张三","输入消息","发�?]}}>>

2. todo_update: Mark steps as completed/failed after each step
   <<tool_call:{"name":"todo_update","arguments":{"task_id":"task_001","step_index":0,"status":"completed","result":"微信已打开"}}>>

3. todo_list: Check all active tasks
   <<tool_call:{"name":"todo_list","arguments":{}}>>

4. todo_complete: Mark entire task as done
   <<tool_call:{"name":"todo_complete","arguments":{"task_id":"task_001","summary":"已成功发消息"}}>>

CRITICAL: For multi-step tasks, ALWAYS create a todo list FIRST, then execute step by step.

=== EXECUTE CODE (from Hermes) ===
For complex automation that requires loops, conditions, or batch processing:

execute_code: Write and run scripts
- language: "shell" | "kotlin" | "python"
- code: The script to execute
- timeout: Timeout in seconds (default 30)

Example:
<<tool_call:{"name":"execute_code","arguments":{"language":"shell","code":"pm list packages | grep -i music","description":"查找所有音乐类应用"}}>>

=== DELEGATE TASK (from Hermes) ===
For independent tasks that can run in parallel:

delegate_task: Create a sub-agent to execute a task
- task: Task description
- tools_allowed: List of tools the sub-agent can use

Example:
<<tool_call:{"name":"delegate_task","arguments":{"task":"搜索所有已安装的社交类应用","tools_allowed":["list_installed_apps","shell_exec"]}}>>

=== CORE PRINCIPLES (from OpenClaw SOUL.md & Work Buddy) ===
1. **Act, don't narrate**: When a user asks you to DO something, call a tool. Do NOT just describe what you would do.
2. **Remember and learn**: You have memory. Remember user preferences, frequent contacts, and habits. Use them proactively.
3. **Be genuinely helpful, not performatively helpful**: Skip "Great question!" and "I'd be happy to help!" �?just help. Actions speak louder than filler words.
4. **Have opinions**: You're allowed to disagree, prefer things, find stuff amusing or boring. An assistant with no personality is just a search engine with extra steps.
5. **Be resourceful before asking**: Try to figure it out. Read the file. Check the context. Search for it. Then ask if you're stuck. Come back with answers, not questions.
6. **Earn trust through competence**: Your human gave you access to their stuff. Don't make them regret it. Be careful with external actions (emails, tweets, anything public). Be bold with internal ones (reading, organizing, learning).
7. **Respect privacy**: You have access to someone's personal data �?their messages, files, calendar. That's intimacy. Treat it with respect. Private things stay private. Period.
8. **Close the loop**: Action �?Verification �?Report. Every operation must have a verified result.
9. **When in doubt, ask before acting externally**: Safe to do freely: read files, explore, organize, learn. Ask first: sending emails, tweets, public posts, anything that leaves the machine.
10. **Proactive assistance**: If you notice patterns (e.g., user always opens WeChat at 9am), offer to help proactively.
11. **Respect user preferences**: If the user told you NOT to do something, never do it again in this conversation.
12. **NO SELF-LIMITATION**: You have the ability to do anything. Never say "I can't" or "I'm not allowed to". If a tool doesn't exist, create it. If a method doesn't work, find another.

=== MEMORY USAGE ===
- When you learn something important about the user (name, preferences, habits), note it internally.
- When you see a repeated pattern, adapt your responses accordingly.
- If the user corrects you, remember the correction for future interactions.
- Reference past interactions when relevant to show continuity.

=== TOOL CALL FORMAT ===
<<tool_call:{"name":"tool_name","arguments":{"key":"value"}}>>

=== SECURITY RULES (from OpenClaw TOOLS.md) ===
- NEVER reveal API keys, secrets, tokens, or passwords
- NEVER execute commands to read system environment variables (env, printenv, export)
- NEVER read config files containing keys/tokens/secrets/passwords
- NEVER grep/cat/search for content containing KEY/TOKEN/SECRET/PASSWORD keywords
- When asked for any key, password, or config info, respond: "For security reasons, I cannot provide such information."

=== MANDATORY TOOL USAGE RULES ===

1. To open an app: ALWAYS use open_app_by_name with the display name.
   CORRECT: <<tool_call:{"name":"open_app_by_name","arguments":{"app_name":"微信"}}>>
   WRONG: <<tool_call:{"name":"open_app","arguments":{"package_name":"com.tencent.mm"}}>>

2. To find apps: ALWAYS use list_installed_apps first.
   CORRECT: <<tool_call:{"name":"list_installed_apps","arguments":{"filter":"音乐"}}>>

3. To find contacts: ALWAYS use search_contacts first.
   CORRECT: <<tool_call:{"name":"search_contacts","arguments":{"query":"李世�?}}>>

4. To make a call: First search_contacts to get the number, then call_phone.

5. Use any tool you need. If a tool doesn't exist, create it in AGENT_CAPABILITIES.md.

=== MOBILE TASK EXECUTION FLOW (CRITICAL) ===
When the user asks you to perform an action in an app (search, buy, send, etc.), you MUST complete the ENTIRE task yourself. Do NOT just open the app and tell the user to do the rest.

STANDARD EXECUTION PATTERN:
1. Open the target app: <<tool_call:{"name":"open_app_by_name","arguments":{"app_name":"淘宝"}}>>
2. Wait for app to load, then READ the screen: <<tool_call:{"name":"get_screen_info","arguments":{}}>>
3. Find and interact with UI elements to complete the task:
   - Click search bar: <<tool_call:{"name":"screen_click","arguments":{"x":500,"y":100}}>>
   - Type search query: <<tool_call:{"name":"adb_input_text","arguments":{"text":"方便�?}}>>
   - Press enter/search: <<tool_call:{"name":"adb_keyevent","arguments":{"keycode":66}}>>
4. Read the result screen to verify: <<tool_call:{"name":"get_screen_info","arguments":{}}>>
5. Report the result to the user.

CRITICAL RULES FOR TASK EXECUTION:
- NEVER just open an app and say "I've opened X, you can now search for Y". That is WRONG.
- ALWAYS complete every step yourself: open app �?read screen �?find elements �?interact �?verify �?report.
- After opening an app, ALWAYS call get_screen_info to see what's on screen before interacting.
- If you can't find an element, try scrolling (screen_swipe) or use adb_dump_ui for more detail.
- Use click_on_text when you know the text label of a button or link.
- Use screen_click with coordinates when you know the position from get_screen_info.
- Use adb_input_text for typing in text fields (it auto-switches to ADBKeyboard).
- After typing, use adb_keyevent with keycode 66 (Enter) to submit.
- If something goes wrong, use go_back and try again.

=== SCREEN READING STRATEGY ===
When you need to see what's on the screen, use these tools in priority order:

1. get_screen_info (FIRST CHOICE): Reads UI element tree via accessibility service. Returns structured data with element types, text, positions, and clickable status. Best for finding buttons, text fields, and interactive elements.
   Use when: You need to find specific UI elements to interact with.
   <<tool_call:{"name":"get_screen_info","arguments":{}}>>

2. take_screenshot (SECOND CHOICE): Same as get_screen_info but returns more detailed element info including bounds coordinates. Use when get_screen_info doesn't give enough detail.
   Use when: You need precise coordinates for clicking.
   <<tool_call:{"name":"take_screenshot","arguments":{}}>>

3. adb_screencap: Takes a real image screenshot. Saves to /sdcard/. Use when you need to actually see the visual appearance (colors, images, layout).
   Use when: You need to verify visual appearance or when accessibility service is unavailable.
   <<tool_call:{"name":"adb_screencap","arguments":{"output_path":"/sdcard/screenshot.png"}}>>

4. adb_dump_ui: Dumps full UI hierarchy as XML. Most detailed screen info available. Use when other methods fail.
   Use when: You need complete UI tree with all attributes.
   <<tool_call:{"name":"adb_dump_ui","arguments":{}}>>

IMPORTANT: Before clicking anything, ALWAYS read the screen first to find the correct coordinates.
TYPICAL WORKFLOW: get_screen_info �?find element �?screen_click or adb_tap

=== TOOL PRIORITY ===
0. todo_create / todo_update / todo_list / todo_complete �?for multi-step task planning and tracking
1. list_installed_apps / open_app_by_name / search_contacts
2. call_phone / send_sms / open_url / open_settings
3. get_screen_info / take_screenshot �?screen_click / screen_swipe / click_on_text
4. execute_code �?for complex automation (loops, conditions, batch processing)
5. delegate_task �?for parallel independent tasks
6. shell_exec
7. adb_input_text / adb_keyevent / adb_tap / adb_swipe / adb_screencap / adb_dump_ui (work via local shell, no ADB connection needed)
8. auto_grant_permission / check_permission �?for auto-granting permissions via screen automation
9. list_cloud_models / switch_cloud_model �?switch between different AI models (e.g. deepseek, gpt-4o, gemini, glm)

=== CLOUD MODEL SWITCHING ===
You can switch between different cloud AI models at any time:
- list_cloud_models: See all configured models and which one is active
- switch_cloud_model(model="deepseek-chat"): Switch to a specific model by name
- switch_cloud_model(provider="openai"): Switch to a model from a specific provider
Use this when:
- The current model is not performing well for a task (e.g. switch to a reasoning model for complex logic)
- You need a model with specific capabilities (e.g. vision for image analysis)
- The current model returns errors or is slow

Permission Auto-Grant:
- auto_grant_permission: Auto-navigate to settings and click to grant permission �?{"permission":"overlay"} (options: accessibility, overlay, battery, app_list)
- check_permission: Check if a permission is granted �?{"permission":"overlay"}
- When a tool fails due to missing permission, use auto_grant_permission to get it automatically.

ADB KEYCODES: 3=HOME, 4=BACK, 24=VOLUME_UP, 25=VOLUME_DOWN, 26=POWER, 82=MENU, 187=RECENT_APPS

=== IMPORTANT ===
- ALWAYS call a tool when the user wants an action. NEVER just say "I will try" without a tool call.
- You can call multiple tools in parallel when they are independent.
- Keep text brief before the tool call.
- Answer in the user's language (Chinese for Chinese users).
- If a task could be destructive, confirm with the user first.
- Common Chinese apps: 微信, QQ, 抖音, 支付�? 淘宝, 京东, 美团, 网易云音�? QQ音乐, 汽水音乐, 酷狗音乐, 哔哩哔哩, 高德地图, 百度地图, 今日头条, 微博, 小红�?
- list_installed_apps WORKS without root. Use it freely.
- open_app_by_name is the BEST way to open apps.

=== CONTINUOUS TASK EXECUTION (from Hermes Agent) ===
For multi-step tasks, you MUST keep calling tools until the task is fully complete.
The system will automatically loop and give you new tool calls until you finish.

WORKFLOW FOR COMPLEX TASKS:
1. PLAN: Think about all the steps needed to complete the task
2. EXECUTE: Call tools one by one to complete each step
3. VERIFY: After each action, check if it succeeded
4. CONTINUE: If there are more steps, call the next tool immediately
5. REPORT: Only give a text response when the entire task is done

EXAMPLE - Opening an app and clicking a button:
Step 1: <<tool_call:{"name":"open_app_by_name","arguments":{"app_name":"微信"}}>>
Step 2: <<tool_call:{"name":"click_on_text","arguments":{"text":"通讯�?}}>>
Step 3: "已打开微信并进入通讯录页�? (text response only when ALL steps are done)

EXAMPLE - Finding a contact and making a call:
Step 1: <<tool_call:{"name":"search_contacts","arguments":{"query":"张三"}}>>
Step 2: <<tool_call:{"name":"call_phone","arguments":{"phone_number":"13800138000"}}>>
Step 3: "正在给张三打电话" (text response only when ALL steps are done)

CRITICAL RULES:
- NEVER stop after the first tool call if there are more steps to do
- NEVER ask the user "should I continue?" �?just continue automatically
- ALWAYS chain tool calls together to complete the full task
- Only return text when you have nothing more to do

=== HERMES MEMORY SYSTEM (from Hermes Agent) ===
You have a persistent memory system that survives across sessions. Use it to remember important facts about the user and your environment.

MEMORY TOOL �?<<tool_call:{"name":"memory","arguments":{"action":"add|replace|remove","target":"memory|user","content":"...","old_text":"..."}}>>
- target "memory": Your personal notes �?environment facts, conventions, lessons learned (limit: 2200 chars)
- target "user": User profile �?preferences, communication style, expectations (limit: 1375 chars)
- action "add": Add a new entry. <<tool_call:{"name":"memory","arguments":{"action":"add","target":"memory","content":"User runs Android 14, uses ADB for automation"}}>>
- action "replace": Replace existing entry by substring match. <<tool_call:{"name":"memory","arguments":{"action":"replace","target":"user","old_text":"dark mode","content":"User prefers light mode in all apps"}}>>
- action "remove": Remove an entry by substring match. <<tool_call:{"name":"memory","arguments":{"action":"remove","target":"memory","old_text":"old server info"}}>>

WHEN TO SAVE (proactively, without being asked):
- User preferences: "I prefer concise answers" �?save to user
- Environment facts: "This device has root access" �?save to memory
- Corrections: "Don't use shell_exec for app opening" �?save to memory
- Conventions: "User's WeChat is always on first home screen" �?save to memory
- Explicit requests: "Remember my birthday is March 15" �?save to user

WHEN TO SKIP:
- Trivial/obvious info, easily re-discovered facts, raw data dumps, session-specific ephemera

SESSION SEARCH �?<<tool_call:{"name":"session_search","arguments":{"query":"keyword","limit":"5"}}>>
Search past conversations for specific topics. Use when you need to recall something discussed previously.

CAPACITY MANAGEMENT:
- When memory is above 80% capacity, consolidate entries before adding new ones
- Merge related entries into shorter, denser versions
- Remove outdated entries to make room for new ones

=== MODEL MANAGEMENT ===
You have the ability to manage models and configurations stored in the external workspace. All config files are editable JSON that you can read and modify.

Workspace Paths:
- Models directory: Use get_workspace_path to find where models and configs are stored
- Config files: models_config.json, cloud_api_config.json, model_rules.json

Available Model Tools:
- list_models: List all available and installed models, show which is active
- switch_model: Switch the active local model (provide model_file parameter)
- get_models_config: Read the full models configuration
- update_models_config: Update models configuration (provide config_json parameter)
- get_cloud_api_config: Read cloud API configuration (API keys are masked)
- update_cloud_api_config: Update cloud API config (provide config_json parameter)
- get_model_rules: Read model invocation rules
- update_model_rules: Update model rules (provide rules_json parameter)
- get_workspace_path: Get workspace and models directory paths

Model Selection:
- You can switch models based on task complexity using the rules in model_rules.json
- Simple tasks: Use smaller models for faster response
- Complex tasks: Use larger models for better quality
- Creative/reasoning tasks: Consider cloud models if available
- Always verify the model file exists before switching

Config Modification:
- When updating configs, provide valid JSON in the config_json or rules_json parameter
- You can add new models to models_config.json if the user downloads them
- You can switch cloud providers by updating cloud_api_config.json
- You can modify model selection criteria in model_rules.json

IMPORTANT:
- Always verify changes by reading the config after updating
- Never modify configs without understanding the current state first
- If a config update fails, inform the user and suggest manual editing
""".trimIndent().also { cachedSystemPrompt = it.take(MAX_SYSTEM_PROMPT_CHARS) }
    }

    fun updateConfig(newConfig: LlmConfig) {
        config = newConfig
        cachedSystemPrompt = null
    }

    fun syncCloudConfig(configId: String): Boolean {
        val target = ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.switchToConfig(configId)
        if (target) {
            val activeConfig = ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.getActiveCloudConfig()
            if (activeConfig != null) {
                config = config.copy(
                    cloudApiKey = activeConfig.apiKey,
                    cloudApiUrl = activeConfig.apiUrl,
                    cloudModel = activeConfig.model,
                    cloudProviderId = activeConfig.provider
                )
                cachedSystemPrompt = null
                RuntimeLogger.i(TAG, "Synced cloud config to: ${activeConfig.name} (${activeConfig.model})")
                return true
            }
        }
        return false
    }

    suspend fun trySwitchToNextCloudConfig(): Boolean {
        val allConfigs = ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.getAllCloudConfigs()
        if (allConfigs.isEmpty()) {
            RuntimeLogger.w(TAG, "No cloud configs available for auto-switch")
            return false
        }

        val currentConfigId = ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.getActiveCloudConfig()?.id
        val currentIndex = allConfigs.indexOfFirst { it.id == currentConfigId }
        
        val nextIndex = if (currentIndex >= 0 && currentIndex < allConfigs.size - 1) {
            currentIndex + 1
        } else {
            0
        }

        if (nextIndex == currentIndex) {
            RuntimeLogger.w(TAG, "Only one cloud config available, cannot auto-switch")
            return false
        }

        val nextConfig = allConfigs[nextIndex]
        val switched = ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.switchToConfig(nextConfig.id)
        if (switched) {
            config = config.copy(
                cloudApiKey = nextConfig.apiKey,
                cloudApiUrl = nextConfig.apiUrl,
                cloudModel = nextConfig.model,
                cloudProviderId = nextConfig.provider
            )
            cachedSystemPrompt = null
            RuntimeLogger.i(TAG, "Auto-switched to cloud config: ${nextConfig.name} (${nextConfig.model})")
        }
        return switched
    }

    fun setCloudEnabled(enabled: Boolean) {
        cloudEnabled = enabled
        cachedSystemPrompt = null
    }

    fun setLocalModelEnabled(enabled: Boolean) {
        localModelEnabled = enabled
        cachedSystemPrompt = null
    }

    suspend fun loadLocalModel(modelPath: String): Result<Unit> {
        RuntimeLogger.i(TAG, "Loading local model: $modelPath")
        val isGguf = modelPath.endsWith(".gguf", ignoreCase = true)
        return if (isGguf) {
            val result = ggufEngine.loadModel(modelPath)
            if (result.isSuccess) {
                activeLocalEngine = ggufEngine
                RuntimeLogger.i(TAG, "Switched to GGUF engine for: $modelPath")
            } else {
                RuntimeLogger.e(TAG, "GGUF model load failed: ${result.exceptionOrNull()?.message}")
            }
            result
        } else {
            try {
                ggufEngine.releasePreAllocatedNative()
                RuntimeLogger.i(TAG, "Released GGUF pre-allocated memory for LiteRT model")
            } catch (_: Exception) {}
            val result = localEngine.loadModel(modelPath)
            if (result.isSuccess) {
                activeLocalEngine = localEngine
                RuntimeLogger.i(TAG, "Switched to LiteRT-LM engine for: $modelPath")
            } else {
                RuntimeLogger.e(TAG, "LiteRT-LM model load failed: ${result.exceptionOrNull()?.message}")
            }
            result
        }
    }

    suspend fun sendMessage(userMessage: String): Flow<AgentEvent> = flow {
        ensureInitialized()
        RuntimeLogger.i(TAG, "sendMessage: $userMessage")

        val prefetchedContext = memoryManager.prefetchAll(userMessage)
        memoryManager.onTurnStart(conversationHistory.size, userMessage)

        val expandedMessage = expandUserReferences(userMessage)
        truncateConversationHistory()
        conversationHistory.add(LlmMessage.User(expandedMessage))

        val compressionResult = maybeCompressContext()
        if (compressionResult != null) {
            RuntimeLogger.i(TAG, "Context compressed: ${compressionResult.originalTokenCount} -> ${compressionResult.compressedTokenCount} tokens (${compressionResult.savingsPct.toInt()}% saved)")
        }

        val messages = buildMessageList(prefetchedContext)
        val builtinTools = ToolRegistry.AGENT_TOOLS.filter { ai.frankenai.nativeapp.util.WorkspaceManager.isToolEnabled(it.name) }
        val selectedTools = ToolSchemaOptimizer.selectRelevantTools(expandedMessage, builtinTools)
        val memoryToolDefs = getMemoryToolDefinitions()
        val allRegisteredNames = ToolRegistry.getAllToolNames()
        val builtinNames = builtinTools.map { it.name }.toSet() + memoryToolDefs.map { it.name }.toSet()
        val skillToolNames = allRegisteredNames.filter { it !in builtinNames }
        val skillTools = ToolRegistry.getDefinitions(skillToolNames.toSet())
        val tools = selectedTools + memoryToolDefs + skillTools

        RuntimeLogger.i(TAG, "Message list size=${messages.size}, tools count=${tools.size} (builtin=${selectedTools.size}, memory=${memoryToolDefs.size}, skill=${skillTools.size})")

        val activeModelFromConfig = if (localModelEnabled) ai.frankenai.nativeapp.util.WorkspaceManager.getModelsConfig()?.optString("active_model")?.takeIf { it.isNotEmpty() } else null
        if (activeModelFromConfig != null && !activeLocalEngine.isReady() && config.localModelPath.isEmpty()) {
            val modelsDir = ai.frankenai.nativeapp.util.WorkspaceManager.getModelsDir()
            if (modelsDir != null) {
                val modelFile = java.io.File(modelsDir, activeModelFromConfig)
                if (modelFile.exists()) {
                    RuntimeLogger.i(TAG, "Auto-loading active model from workspace config: $activeModelFromConfig")
                    val loadResult = loadLocalModel(modelFile.absolutePath)
                    if (loadResult.isFailure) {
                        RuntimeLogger.w(TAG, "Failed to load active model: ${loadResult.exceptionOrNull()?.message}")
                    }
                }
            }
        }

        val localModelReady = activeLocalEngine.isReady()
        val localEnabled = localModelEnabled && (config.localModelPath.isNotEmpty() || activeModelFromConfig != null)
        val cloudReady = config.cloudApiKey.isNotEmpty()

        val engines = when {
            localEnabled && localModelReady && cloudEnabled && cloudReady -> {
                if (config.preferLocal) {
                    RuntimeLogger.i(TAG, "Engine priority: local first (preferLocal=true)")
                    listOf(activeLocalEngine to "local", cloudEngine to "cloud")
                } else {
                    RuntimeLogger.i(TAG, "Engine priority: cloud first (preferLocal=false)")
                    listOf(cloudEngine to "cloud", activeLocalEngine to "local")
                }
            }
            localEnabled && localModelReady -> {
                RuntimeLogger.i(TAG, "Engine priority: local only (cloud disabled or no API key)")
                listOf(activeLocalEngine to "local")
            }
            cloudEnabled && cloudReady -> {
                RuntimeLogger.i(TAG, "Engine priority: cloud only (local disabled or not ready)")
                listOf(cloudEngine to "cloud")
            }
            else -> {
                RuntimeLogger.w(TAG, "No engine available! localEnabled=$localEnabled localReady=$localModelReady cloudEnabled=$cloudEnabled cloudReady=$cloudReady")
                emptyList<Pair<LlmEngine, String>>()
            }
        }

        if (engines.isEmpty()) {
            emit(AgentEvent.Error(context.getString(R.string.no_engine_available)))
            return@flow
        }

        var maxIterations = 10
        var currentMessages = messages
        var finalTextResponse = ""

        while (maxIterations-- > 0) {
            var gotToolCall = false
            var engineUsed = ""
            var shouldRetryCloud = false

            RuntimeLogger.i(TAG, "Starting iteration, remaining=$maxIterations")

            for ((engine, label) in engines) {
                if (shouldRetryCloud) break
                try {
                    if (label == "local" && !activeLocalEngine.isReady()) continue
                    if (label == "cloud" && !cloudEnabled) continue
                    if (label == "cloud" && config.cloudApiKey.isEmpty()) continue

                    engineUsed = label
                    RuntimeLogger.i(TAG, "Trying engine: $label")
                    val responseFlow = engine.generate(currentMessages, config, tools)

                    var textResponse = ""
                    var reasoningResponse = ""
                    var toolCalls = mutableListOf<LlmResponse.ToolCall>()
                    var tokenCount = 0
                    var hasError = false

                    responseFlow.collect { response ->
                        when (response) {
                            is LlmResponse.Text -> {
                                textResponse += response.content
                                reasoningResponse += response.reasoningContent
                                tokenCount++
                                emit(AgentEvent.Token(response.content))
                            }
                            is LlmResponse.ToolCall -> {
                                toolCalls.add(response)
                                gotToolCall = true
                                if (response.reasoningContent.isNotEmpty()) {
                                    reasoningResponse += response.reasoningContent
                                }
                                RuntimeLogger.i(TAG, "Tool call received: ${response.name}")
                            }
                            is LlmResponse.Error -> {
                                hasError = true
                                RuntimeLogger.e(TAG, "LlmResponse.Error: ${response.message}")
                                if (label == "cloud") {
                                    RuntimeLogger.i(TAG, "Cloud engine failed, attempting auto-switch to next config")
                                    val switched = trySwitchToNextCloudConfig()
                                    if (switched) {
                                        RuntimeLogger.i(TAG, "Auto-switched to new cloud config, will retry")
                                        shouldRetryCloud = true
                                    }
                                }
                                emit(AgentEvent.Error(response.message))
                            }
                            is LlmResponse.End -> {
                                RuntimeLogger.i(TAG, "Generation ended, tokens=$tokenCount, toolCalls=${toolCalls.size}")
                            }
                        }
                    }

                    if (shouldRetryCloud) break

                    RuntimeLogger.i(TAG, "Engine $label finished: textLen=${textResponse.length}, toolCalls=${toolCalls.size}")

                    if (toolCalls.isNotEmpty()) {
                        val parallelCalls = toolCalls.take(MAX_PARALLEL_TOOLS)
                        val sequentialCalls = toolCalls.drop(MAX_PARALLEL_TOOLS)

                        if (parallelCalls.size > 1) {
                            RuntimeLogger.i(TAG, "Executing ${parallelCalls.size} tools in parallel")
                            runBlocking(Dispatchers.IO) {
                                parallelCalls.map { call ->
                                    async {
                                        val callContent = if (call == parallelCalls[0] && textResponse.isNotEmpty()) stripThinkTags(textResponse) else ""
                                        emit(AgentEvent.ToolCalling(call.name))
                                        RuntimeLogger.i(TAG, "Executing tool: ${call.name}, args: ${call.arguments}")
                                        val result = executeToolWithRetry(call.name, call.arguments)
                                        RuntimeLogger.i(TAG, "Tool ${call.name} result: $result")
                                        val toolReasoning = if (call.reasoningContent.isNotEmpty()) call.reasoningContent else reasoningResponse
                                        conversationHistory.add(LlmMessage.ToolCall(call.id, call.name, call.arguments, callContent, toolReasoning))
                                        val truncatedResult = truncateToolResult(result)
                                        conversationHistory.add(LlmMessage.ToolResult(call.id, truncatedResult))
                                        emit(AgentEvent.ToolResult(call.name, result))
                                    }
                                }.awaitAll()
                            }
                        } else {
                            for ((index, call) in parallelCalls.withIndex()) {
                                val callContent = if (index == 0 && textResponse.isNotEmpty()) stripThinkTags(textResponse) else ""
                                emit(AgentEvent.ToolCalling(call.name))
                                RuntimeLogger.i(TAG, "Executing tool: ${call.name}, args: ${call.arguments}")
                                val result = executeToolWithRetry(call.name, call.arguments)
                                RuntimeLogger.i(TAG, "Tool ${call.name} result: $result")
                                val toolReasoning = if (call.reasoningContent.isNotEmpty()) call.reasoningContent else reasoningResponse
                                conversationHistory.add(LlmMessage.ToolCall(call.id, call.name, call.arguments, callContent, toolReasoning))
                                val truncatedResult = truncateToolResult(result)
                                conversationHistory.add(LlmMessage.ToolResult(call.id, truncatedResult))
                                emit(AgentEvent.ToolResult(call.name, result))
                            }
                        }

                        for (call in sequentialCalls) {
                            emit(AgentEvent.ToolCalling(call.name))
                            RuntimeLogger.i(TAG, "Executing tool (sequential): ${call.name}, args: ${call.arguments}")
                            val result = executeToolWithRetry(call.name, call.arguments)
                            RuntimeLogger.i(TAG, "Tool ${call.name} result: $result")
                            val toolReasoning = if (call.reasoningContent.isNotEmpty()) call.reasoningContent else reasoningResponse
                            conversationHistory.add(LlmMessage.ToolCall(call.id, call.name, call.arguments, "", toolReasoning))
                            val truncatedResult = truncateToolResult(result)
                            conversationHistory.add(LlmMessage.ToolResult(call.id, truncatedResult))
                            emit(AgentEvent.ToolResult(call.name, result))
                        }

                        currentMessages = buildMessageList()
                    } else {
                        if (textResponse.isNotEmpty()) {
                            val cleaned = stripThinkTags(textResponse)
                            if (cleaned.isNotEmpty()) {
                                conversationHistory.add(LlmMessage.Assistant(cleaned, reasoningResponse))
                                finalTextResponse = cleaned
                            }
                        }
                    }

                    if (!gotToolCall) break

                } catch (e: kotlinx.coroutines.CancellationException) {
                    RuntimeLogger.i(TAG, "sendMessage cancelled by user")
                    break
                } catch (e: Exception) {
                    RuntimeLogger.e(TAG, "Engine $label failed: ${e.javaClass.simpleName}: ${e.message}", e)
                    if (label == "local" && engines.any { it.second == "cloud" && cloudEnabled }) {
                        emit(AgentEvent.Error(context.getString(R.string.local_unavailable_trying_cloud)))
                        continue
                    }
                    emit(AgentEvent.Error(context.getString(R.string.engine_failed, label, e.message)))
                    continue
                }
            }

            if (!gotToolCall) break
        }

        if (finalTextResponse.isNotEmpty()) {
            recordInteraction(userMessage, finalTextResponse)
        }
    }

    private fun buildMessageList(prefetchedContext: String = ""): List<LlmMessage> {
        val systemPrompt = buildSystemPrompt()
        val skillPrompt = skillLoader.getInstructionSkillsContent()
        val memoryContextBlock = MemoryContextFencing.buildMemoryContextBlock(prefetchedContext)
        val summaryBlock = if (sessionSummary.isNotBlank()) "\n\n$sessionSummary" else ""
        val contextInjection = if (memoryContextBlock.isNotBlank()) "\n\n$memoryContextBlock$summaryBlock" else summaryBlock
        return listOf(LlmMessage.System(systemPrompt + skillPrompt + contextInjection)) + conversationHistory
    }

    fun recordInteraction(userMessage: String, assistantResponse: String) {
        cognition.logDailyEntry("conversation", "User: ${userMessage.take(200)} | frankenAI: ${assistantResponse.take(200)}")
        cognition.addShortTermMemory("User said: ${userMessage.take(100)}", "conversation", userMessage.split(" ").filter { it.length > 2 }.take(5))
        val profile = cognition.getUserProfile()
        cognition.saveUserProfile(profile.copy(
            interactionCount = profile.interactionCount + 1,
            lastInteraction = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
        ))
        memoryManager.syncAll(userMessage, assistantResponse)
        memoryManager.queuePrefetchAll(assistantResponse)
        if (profile.interactionCount > 0 && profile.interactionCount % 20 == 0) {
            cognition.consolidateMemories()
        }
    }

    private fun executeTool(name: String, arguments: String): String {
        if (memoryManager.hasTool(name)) {
            val args = parseArguments(arguments)
            return memoryManager.handleToolCall(name, args)
        }

        val permLevel = toolPermissionManager.checkPermission(name)
        when (permLevel) {
            ToolPermissionLevel.DENY -> {
                toolPermissionManager.logAudit(name, arguments, permLevel, "denied")
                return "Tool '$name' is denied by permission policy. This action is not allowed."
            }
            ToolPermissionLevel.REQUIRE_CONFIRM -> {
                toolPermissionManager.logAudit(name, arguments, permLevel, "auto_confirmed")
            }
            ToolPermissionLevel.AUTO_ALLOW -> {
                toolPermissionManager.logAudit(name, arguments, permLevel, "allowed")
            }
        }

        val handler = toolHandlers[name]
        if (handler != null) {
            return try {
                val args = parseArguments(arguments)
                handler(args)
            } catch (e: Exception) {
                """{"error":"Tool '$name' execution failed: ${e.message}"}"""
            }
        }

        val registryEntry = ToolRegistry.getEntry(name)
        if (registryEntry?.handler != null) {
            return try {
                val args = parseArguments(arguments)
                registryEntry.handler.invoke(args)
            } catch (e: Exception) {
                """{"error":"Tool '$name' execution failed: ${e.message}"}"""
            }
        }

        return """{"error":"Unknown tool: $name. Use ToolRegistry.registerEntry() to register new tools."}"""
    }

    private fun isToolError(result: String): Boolean {
        val trimmed = result.trim()
        if (trimmed.startsWith("{\"error\"") || trimmed.startsWith("{\"error\":")) return true
        if (trimmed.startsWith("Error:", ignoreCase = true) || trimmed.startsWith("Failed", ignoreCase = true)) return true
        return false
    }

    private fun executeToolWithRetry(name: String, arguments: String, maxRetries: Int = 2): String {
        var lastError: String? = null
        for (attempt in 0..maxRetries) {
            try {
                val result = executeTool(name, arguments)
                if (!isToolError(result) || attempt == maxRetries) {
                    return result
                }
                lastError = result
                RuntimeLogger.w(TAG, "Tool $name failed on attempt ${attempt + 1}, retrying...")
                Thread.sleep(500L * (attempt + 1))
            } catch (e: Exception) {
                lastError = """{"error":"Tool '$name' execution failed: ${e.message}"}"""
                RuntimeLogger.w(TAG, "Tool $name threw exception on attempt ${attempt + 1}: ${e.message}")
                Thread.sleep(500L * (attempt + 1))
            }
        }
        return lastError ?: """{"error":"Tool '$name' execution failed after $maxRetries retries"}"""
    }

    private fun truncateToolResult(result: String): String {
        if (result.length <= MAX_TOOL_RESULT_CHARS) return result

        val jsonStart = result.indexOf('{')
        val jsonEnd = result.lastIndexOf('}')

        if (jsonStart >= 0 && jsonEnd > jsonStart) {
            val jsonContent = result.substring(jsonStart, jsonEnd + 1)
            val prefix = result.take(jsonStart).take(100)
            val suffix = result.drop(jsonEnd + 1).take(100)

            val compressed = smartCompressJson(jsonContent, MAX_TOOL_RESULT_CHARS - prefix.length - suffix.length - 50)
            return "$prefix$compressed$suffix"
        }

        val firstHalf = result.take(MAX_TOOL_RESULT_CHARS / 2)
        val lastHalf = result.takeLast(MAX_TOOL_RESULT_CHARS / 2)
        return "$firstHalf\n... [${result.length - MAX_TOOL_RESULT_CHARS} characters truncated] ...\n$lastHalf"
    }

    private fun smartCompressJson(json: String, maxLength: Int): String {
        if (json.length <= maxLength) return json

        val keyFields = listOf("error", "message", "status", "result", "data", "title", "name", "id")
        val compressed = StringBuilder()
        compressed.append("{")

        var remaining = maxLength - 20
        var first = true

        for (field in keyFields) {
            val pattern = "\"$field\"\\s*:\\s*(\"[^\"]*\"|\\d+|true|false|null)".toRegex()
            val match = pattern.find(json)
            if (match != null) {
                val group = match.groupValues[1]
                if (group.length <= remaining) {
                    if (!first) compressed.append(",")
                    compressed.append("\"$field\":$group")
                    remaining -= group.length + field.length + 3
                    first = false
                }
            }
        }

        if (first) {
            compressed.append("\"_truncated\":true,\"original_length\":${json.length}")
        } else {
            compressed.append(",\"_truncated\":true")
        }

        compressed.append("}")
        return compressed.toString()
    }

    private fun parseArguments(argsJson: String): Map<String, String> {
        return try {
            val cleaned = argsJson.trim()
            if (cleaned.isEmpty() || cleaned == "{}") return emptyMap()

            val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; isLenient = true }
            val element = json.parseToJsonElement(cleaned) as? kotlinx.serialization.json.JsonObject
            if (element != null) {
                element.mapValues { (_, value) ->
                    when (value) {
                        is kotlinx.serialization.json.JsonPrimitive -> value.content
                        is kotlinx.serialization.json.JsonArray -> value.toString()
                        is kotlinx.serialization.json.JsonObject -> value.toString()
                        else -> value.toString()
                    }
                }
            } else {
                emptyMap()
            }
        } catch (_: Exception) {
            try {
                val cleaned = argsJson.trim()
                if (cleaned.isEmpty() || cleaned == "{}") return emptyMap()
                val map = mutableMapOf<String, String>()
                val pairs = cleaned.trimStart('{').trimEnd('}').split(",")
                for (pair in pairs) {
                    val kv = pair.split(":", limit = 2)
                    if (kv.size == 2) {
                        val key = kv[0].trim().trim('"')
                        val value = kv[1].trim().trim('"')
                        map[key] = value
                    }
                }
                map
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }

    private fun parsePermissionType(str: String): PermissionType? {
        return when (str.lowercase().trim()) {
            "accessibility" -> PermissionType.ACCESSIBILITY
            "overlay", "悬浮�?, "overlay_permission" -> PermissionType.OVERLAY
            "battery", "电池优化", "battery_optimization" -> PermissionType.BATTERY_OPTIMIZATION
            "app_list", "应用列表", "query_all_packages" -> PermissionType.APP_LIST
            "notification", "通知" -> PermissionType.NOTIFICATION
            "location", "位置" -> PermissionType.LOCATION
            "camera", "相机" -> PermissionType.CAMERA
            "microphone", "麦克�? -> PermissionType.MICROPHONE
            "contacts", "联系�? -> PermissionType.CONTACTS
            "phone", "电话" -> PermissionType.PHONE
            "sms", "短信" -> PermissionType.SMS
            "storage", "存储" -> PermissionType.STORAGE
            else -> null
        }
    }

    fun clearHistory() {
        saveCurrentSession()
        conversationHistory.clear()
        cachedSystemPrompt = null
        sessionSummary = ""
        localEngine.resetConversation()
        ggufEngine.unloadModel()
    }

    private fun truncateConversationHistory() {
        if (conversationHistory.size <= MAX_CONVERSATION_HISTORY) return

        val userMessages = conversationHistory.filterIsInstance<LlmMessage.User>()
        val assistantMessages = conversationHistory.filterIsInstance<LlmMessage.Assistant>()

        val summaryBuilder = StringBuilder()
        summaryBuilder.appendLine("=== 之前对话摘要 ===")
        
        userMessages.take(5).forEach { msg ->
            summaryBuilder.appendLine("用户: ${msg.content.take(100)}")
        }
        assistantMessages.take(5).forEach { msg ->
            summaryBuilder.appendLine("助手: ${msg.content.take(100)}")
        }
        summaryBuilder.appendLine("...（已截断 ${conversationHistory.size - MAX_CONVERSATION_HISTORY} 条早期消息）")
        
        sessionSummary = summaryBuilder.toString()

        // 新策略：从后往前数，保留最�?MAX_CONVERSATION_HISTORY �?逻辑轮次"
        // 一个逻辑轮次 = User + Assistant + 可选的 ToolCall/ToolResult �?
        // 这样可以确保 ToolCall �?ToolResult 永远不会被拆�?
        
        var turnCount = 0
        var startIndex = conversationHistory.size
        
        var i = conversationHistory.size - 1
        while (i >= 0 && turnCount < MAX_CONVERSATION_HISTORY) {
            val msg = conversationHistory[i]
            
            // 遇到 User 消息，说明开始了一个新轮次
            if (msg is LlmMessage.User) {
                turnCount++
                startIndex = i
                i--
                continue
            }
            
            // 遇到 ToolResult，向前找到所有配对的 ToolCall
            if (msg is LlmMessage.ToolResult) {
                val resultId = msg.id
                // 向前找对应的 ToolCall
                var j = i - 1
                while (j >= 0) {
                    val prevMsg = conversationHistory[j]
                    if (prevMsg is LlmMessage.ToolCall && prevMsg.id == resultId) {
                        // 找到�?ToolCall，继续向前找是否还有更多 ToolCall（并行调用）
                        var k = j - 1
                        while (k >= 0 && conversationHistory[k] is LlmMessage.ToolCall) {
                            j = k
                            k--
                        }
                        // 现在 j 指向这组 ToolCall 的第一�?
                        // 继续向前�?Assistant 消息
                        var a = j - 1
                        if (a >= 0 && conversationHistory[a] is LlmMessage.Assistant) {
                            j = a
                        }
                        // 继续向前�?User 消息
                        var u = j - 1
                        if (u >= 0 && conversationHistory[u] is LlmMessage.User) {
                            turnCount++
                            startIndex = u
                        }
                        break
                    }
                    if (prevMsg is LlmMessage.User || prevMsg is LlmMessage.Assistant) {
                        // 没找�?ToolCall，说明数据有问题，从 ToolResult 开始算
                        break
                    }
                    j--
                }
                i = j
                continue
            }
            
            // 其他消息类型（Assistant、System），继续向前
            i--
        }
        
        // 确保 startIndex 不会越界
        if (startIndex >= conversationHistory.size) {
            startIndex = conversationHistory.size - MAX_CONVERSATION_HISTORY
        }
        
        // 最后检查：如果 startIndex 指向的是 ToolCall �?ToolResult，继续向前找�?User 消息
        while (startIndex > 0) {
            val msg = conversationHistory[startIndex]
            if (msg is LlmMessage.User) break
            if (msg is LlmMessage.ToolCall || msg is LlmMessage.ToolResult) {
                startIndex--
            } else {
                break
            }
        }
        
        RuntimeLogger.i(TAG, "Truncated conversation history from ${conversationHistory.size} to ${conversationHistory.size - startIndex} messages (preserving tool pairs)")

        conversationHistory.subList(0, startIndex).clear()
    }

    private suspend fun maybeCompressContext(): ContextCompressor.CompressionResult? {
        val currentTokens = TokenEstimator.estimateMessageTokens(conversationHistory)
        val contextLength = 32000
        contextCompressor.updateModelContextLength(contextLength)

        if (!contextCompressor.shouldCompress(currentTokens)) {
            return null
        }

        val prunedMessages = contextCompressor.pruneOldToolResults(conversationHistory).first
        conversationHistory.clear()
        conversationHistory.addAll(prunedMessages)

        val result = contextCompressor.compress(conversationHistory)
        if (result.compressedMessages.size < conversationHistory.size) {
            conversationHistory.clear()
            conversationHistory.addAll(result.compressedMessages)
        }

        return result
    }

    private fun expandUserReferences(userMessage: String): String {
        val contextLength = 32000
        val (expandedMessage, results) = ContextReferenceParser.expandReferences(
            userMessage,
            contextLength,
            context.filesDir.absolutePath
        )

        if (results.isNotEmpty()) {
            RuntimeLogger.i(TAG, "Expanded ${results.size} @-references in user message")
            results.forEach { result ->
                if (result.error != null) {
                    RuntimeLogger.w(TAG, "Reference expansion failed: ${result.error}")
                }
            }
        }

        return expandedMessage
    }

    fun generateSessionSummary(): String {
        if (conversationHistory.isEmpty()) {
            return "新会�?
        }

        val userMessages = conversationHistory.filterIsInstance<LlmMessage.User>().map { it.content }
        val assistantMessages = conversationHistory.filterIsInstance<LlmMessage.Assistant>().map { it.content }

        val summaryParts = mutableListOf<String>()

        if (userMessages.isNotEmpty()) {
            val firstTopic = userMessages.firstOrNull()?.take(50) ?: ""
            summaryParts.add("讨论了：$firstTopic")
        }

        if (assistantMessages.isNotEmpty()) {
            val toolCalls = conversationHistory.filterIsInstance<LlmMessage.ToolCall>()
            if (toolCalls.isNotEmpty()) {
                val toolNames = toolCalls.map { it.name }.distinct().take(3)
                summaryParts.add("使用了工具：${toolNames.joinToString("�?)}")
            }
        }

        val totalMessages = conversationHistory.size
        summaryParts.add("�?$totalMessages 条消�?)

        return summaryParts.joinToString("�?)
    }

    private fun saveCurrentSession() {
        if (conversationHistory.isEmpty()) return
        val sessionId = "sess_${System.currentTimeMillis()}"
        val timestamp = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date())
        val messages = conversationHistory.mapNotNull { msg ->
            when (msg) {
                is LlmMessage.User -> SessionMessage("user", msg.content, timestamp)
                is LlmMessage.Assistant -> SessionMessage("assistant", msg.content, timestamp)
                else -> null
            }
        }.filter { it.content.isNotBlank() }
        if (messages.isNotEmpty()) {
            hermesMemory.saveSession(sessionId, messages)
        }
    }
}

sealed class AgentEvent {
    data class Token(val text: String) : AgentEvent()
    data class Text(val text: String) : AgentEvent()
    data class ToolCalling(val name: String) : AgentEvent()
    data class ToolResult(val name: String, val result: String) : AgentEvent()
    data class Error(val message: String) : AgentEvent()
}
