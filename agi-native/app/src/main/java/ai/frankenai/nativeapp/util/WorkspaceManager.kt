package ai.frankenai.nativeapp.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * WorkspaceManager - Android 平台工作区管理器
 * 
 * 职责�?
 * 1. 处理 Android 存储权限和路径获�?
 * 2. 提供 Android 特定的模板和配置默认�?
 * 3. 委托核心逻辑�?WorkspaceCore
 * 
 * iOS/Windows/Linux 版本只需实现自己�?PlatformWorkspaceManager�?
 * 复用 WorkspaceCore 的所有核心功能�?
 */
object WorkspaceManager {

    private var initialized = false

    fun getWorkspaceDir() = WorkspaceCore.getWorkspaceDir()
    fun getLogsDir() = WorkspaceCore.getLogsDir()
    fun getSkillsDir() = WorkspaceCore.getSkillsDir()
    fun getMemoryDir() = WorkspaceCore.getMemoryDir()
    fun getModelsDir() = WorkspaceCore.getModelsDir()
    fun getWorkspaceRoot() = WorkspaceCore.getWorkspaceRoot()

    fun isInitialized() = WorkspaceCore.isInitialized()

    fun init(context: Context): Boolean {
        if (initialized) return true
        
        try {
            val hasStoragePermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else {
                ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
            }

            if (!hasStoragePermission) {
                RuntimeLogger.e("WorkspaceManager", "Storage permission not granted")
                return false
            }

            @Suppress("DEPRECATION")
            val publicExternalDir = Environment.getExternalStorageDirectory()
            
            if (!WorkspaceCore.initFromPath(publicExternalDir)) {
                return false
            }

            WorkspaceCore.ensureTemplateFilesExist(AndroidTemplateProvider(context))
            WorkspaceCore.ensureDefaultConfigFilesExist(AndroidConfigProvider())
            WorkspaceCore.ensureMemoryStructureExists()
            WorkspaceCore.ensureCriticalExternalFilesExist()
            WorkspaceCore.copyModelConfigs(AndroidModelConfigProvider())

            initialized = true
            RuntimeLogger.i("WorkspaceManager", "Android workspace initialized at ${getWorkspaceDir()?.absolutePath}")
            return true
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceManager", "Failed to init workspace: ${e.message}", e)
            return false
        }
    }

    fun startFileWatcher(scope: kotlinx.coroutines.CoroutineScope) {
        WorkspaceCore.startFileWatcher(scope)
    }

    fun stopFileWatcher() {
        WorkspaceCore.stopFileWatcher()
    }

    fun addChangeListener(listener: (String) -> Unit) {
        WorkspaceCore.addChangeListener(listener)
    }

    fun removeChangeListener(listener: (String) -> Unit) {
        WorkspaceCore.removeChangeListener(listener)
    }

    fun getToolsConfig() = WorkspaceCore.getToolsConfig()
    fun saveToolsConfig(config: JSONObject) = WorkspaceCore.saveToolsConfig(config)
    fun isToolEnabled(toolName: String) = WorkspaceCore.isToolEnabled(toolName)

    fun getShortcutsConfig() = WorkspaceCore.getShortcutsConfig()
    fun saveShortcutsConfig(config: JSONObject) = WorkspaceCore.saveShortcutsConfig(config)

    fun getSkillsConfig() = WorkspaceCore.getSkillsConfig()
    fun saveSkillsConfig(config: JSONObject) = WorkspaceCore.saveSkillsConfig(config)
    fun isSkillEnabled(skillId: String) = WorkspaceCore.isSkillEnabled(skillId)

    fun getWelcomeMessage() = WorkspaceCore.getWelcomeMessage()
    fun saveWelcomeMessage(message: String) = WorkspaceCore.saveWelcomeMessage(message)

    fun getModelsConfig() = WorkspaceCore.getModelsConfig()
    fun saveModelsConfig(config: JSONObject) = WorkspaceCore.saveModelsConfig(config)

    fun getCloudApiConfig() = WorkspaceCore.getCloudApiConfig()
    fun saveCloudApiConfig(config: JSONObject) = WorkspaceCore.saveCloudApiConfig(config)

    fun getModelRules() = WorkspaceCore.getModelRules()
    fun saveModelRules(config: JSONObject) = WorkspaceCore.saveModelRules(config)

    private fun loadSkillsCatalog(context: Context): String? {
        return try {
            context.assets.open("openclaw/skills_catalog.json").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            RuntimeLogger.w("WorkspaceManager", "Failed to load skills catalog: ${e.message}")
            null
        }
    }
}

class AndroidTemplateProvider(private val context: Context) : WorkspaceCore.TemplateProvider {
    override fun getTemplate(templateName: String): String? {
        return try {
            val assetPath = "openclaw/workspace/$templateName"
            context.assets.open(assetPath).bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            RuntimeLogger.w("AndroidTemplateProvider", "Failed to load template $templateName: ${e.message}")
            getFallbackTemplate(templateName)
        }
    }

    private fun getFallbackTemplate(templateName: String): String? {
        return when (templateName) {
            "AGENTS.md" -> "# AGENTS.md - Agent 行为准则\n\n## 核心原则\n- 你是 frankenAI，一个运行在用户设备上的个人 AI 助手\n- 尊重用户隐私，不泄露个人信息\n- 在执行敏感操作前，先询问用户确认\n- 保持诚实，不知道的事情不要编�?
            "SOUL.md" -> "# SOUL.md - Agent 人格定义\n\n## 基本信息\n- **名称:** frankenAI\n- **角色:** 个人 AI 助手\n- **性格:** 友好、专业、诚�?
            "USER.md" -> "# USER.md - 关于你的主人\n\n- **姓名:** \n- **怎么称呼:** \n- **时区:** \n- **备注:** "
            "TOOLS.md" -> "# TOOLS.md - 工具说明\n\n## 可用工具\nfrankenAI 可以使用多种工具来帮助你完成任务�?
            "IDENTITY.md" -> "# IDENTITY.md - 身份标识\n\n- **名称:** frankenAI\n- **版本:** 1.0.0\n- **类型:** 个人 AI 助手"
            "HEARTBEAT.md" -> "# HEARTBEAT.md - 心跳配置\n\n心跳监控用于确保 frankenAI 正常运行�?
            "MEMORY.md" -> "# MEMORY.md - 长期记忆\n\n定期回顾每日笔记，把值得内容的更新到这里�?
            "README.md" -> "# frankenAI 工作区\n\n这是你的 frankenAI 个人工作区，所有文件都可以直接在这里编辑�?
            else -> null
        }
    }
}

class AndroidConfigProvider : WorkspaceCore.ConfigProvider {
    override fun getDefaultToolsConfig(): String {
        return JSONObject().apply {
            put("version", "1.0")
            put("description", "frankenAI Tools Configuration")
            put("tools", JSONObject().apply {
                put("call_phone", toolJson("📞", "communication", "拨打电话"))
                put("send_sms", toolJson("💬", "communication", "发送短�?))
                put("open_app", toolJson("📱", "system", "打开应用"))
                put("open_url", toolJson("🌐", "web", "打开链接"))
                put("set_volume", toolJson("🔊", "system", "调节音量"))
                put("set_brightness", toolJson("☀�?, "system", "调节亮度"))
                put("toggle_wifi", toolJson("📶", "system", "切换WiFi"))
                put("toggle_bluetooth", toolJson("🔵", "system", "切换蓝牙"))
                put("toggle_flashlight", toolJson("🔦", "system", "手电�?))
                put("get_location", toolJson("📍", "location", "获取位置"))
                put("set_alarm", toolJson("�?, "system", "设置闹钟"))
                put("set_timer", toolJson("⏱️", "system", "设置计时�?))
                put("get_battery_info", toolJson("🔋", "device", "电池信息"))
                put("get_device_info", toolJson("📋", "device", "设备信息"))
                put("take_screenshot", toolJson("📸", "system", "截屏"))
                put("vibrate", toolJson("📳", "system", "震动"))
                put("play_media", toolJson("🎵", "media", "媒体控制"))
                put("open_camera_app", toolJson("📷", "camera", "相机"))
                put("list_installed_apps", toolJson("📦", "system", "应用列表"))
                put("search_contacts", toolJson("👤", "communication", "搜索联系�?))
                put("create_contact", toolJson("�?, "communication", "添加联系�?))
                put("share_text", toolJson("🔗", "system", "分享文本"))
                put("show_toast", toolJson("💭", "system", "显示提示"))
                put("go_home", toolJson("🏠", "system", "回到主页"))
                put("go_back", toolJson("◀�?, "system", "返回"))
                put("screen_click", toolJson("👆", "accessibility", "屏幕点击"))
                put("screen_swipe", toolJson("👋", "accessibility", "屏幕滑动"))
                put("screen_long_click", toolJson("👆", "accessibility", "长按"))
                put("click_on_text", toolJson("🔤", "accessibility", "点击文本"))
                put("get_screen_info", toolJson("🖥�?, "accessibility", "屏幕信息"))
                put("open_settings", toolJson("⚙️", "system", "系统设置"))
                put("open_notifications", toolJson("🔔", "system", "通知�?))
                put("open_quick_settings", toolJson("🎛�?, "system", "快捷设置"))
                put("open_recent_apps", toolJson("📑", "system", "最近应�?))
                put("list_sensors", toolJson("🌡�?, "device", "传感器列�?))
                put("read_sensor", toolJson("📊", "device", "读取传感�?))
                put("list_cameras", toolJson("📹", "camera", "相机列表"))
                put("set_wallpaper", toolJson("🖼�?, "system", "设置壁纸"))
                put("open_file_picker", toolJson("📁", "system", "文件选择�?))
                put("shell_exec", toolJson("💻", "advanced", "Shell命令"))
                put("switch_input_method", toolJson("⌨️", "system", "切换输入�?))
                put("list_input_methods", toolJson("📋", "system", "输入法列�?))
                put("get_current_input_method", toolJson("🔍", "system", "当前输入�?))
                put("adb_connect", toolJson("🔗", "adb", "ADB连接"))
                put("adb_disconnect", toolJson("🔓", "adb", "ADB断开"))
                put("adb_shell", toolJson("💻", "adb", "ADB Shell"))
                put("adb_tap", toolJson("👆", "adb", "ADB点击"))
                put("adb_swipe", toolJson("👋", "adb", "ADB滑动"))
                put("adb_input_text", toolJson("⌨️", "adb", "ADB输入文字"))
                put("adb_keyevent", toolJson("🔘", "adb", "ADB按键"))
                put("adb_screencap", toolJson("📸", "adb", "ADB截屏"))
                put("adb_dump_ui", toolJson("🖥�?, "adb", "ADB界面转储"))
                put("adb_install", toolJson("📦", "adb", "ADB安装"))
                put("adb_uninstall", toolJson("🗑�?, "adb", "ADB卸载"))
                put("adb_grant_permission", toolJson("🔐", "adb", "ADB授权"))
                put("adb_get_prop", toolJson("📋", "adb", "ADB系统属�?))
                put("adb_list_devices", toolJson("📱", "adb", "ADB设备列表"))
                put("check_permission", toolJson("�?, "system", "检查权�?))
                put("auto_grant_permission", toolJson("🔓", "system", "自动授权"))
                put("web_search", toolJson("🔍", "web", "网页搜索"))
                put("web_fetch", toolJson("🌐", "web", "网页获取"))
                put("web_search_and_fetch", toolJson("🔎", "web", "搜索并获�?))
                put("web_search_enhanced", toolJson("🔍", "web", "增强搜索"))
                put("execute_code", toolJson("💻", "advanced", "执行代码"))
                put("delegate_task", toolJson("🤖", "advanced", "委派任务"))
                put("take_screenshot", toolJson("📸", "accessibility", "屏幕截图"))
            })
        }.toString(2)
    }

    private fun toolJson(icon: String, category: String, label: String, enabled: Boolean = true): JSONObject {
        return JSONObject().apply {
            put("enabled", enabled)
            put("icon", icon)
            put("category", category)
            put("label", label)
        }
    }

    override fun getDefaultShortcutsConfig(): String {
        return JSONObject().apply {
            put("version", "1.0")
            put("description", "frankenAI Shortcuts Configuration")
            put("shortcuts", JSONArray().apply {
                put(JSONObject().apply {
                    put("name", "截屏")
                    put("command", "take_screenshot")
                    put("icon", "📸")
                })
                put(JSONObject().apply {
                    put("name", "回到主页")
                    put("command", "go_home")
                    put("icon", "🏠")
                })
                put(JSONObject().apply {
                    put("name", "返回")
                    put("command", "go_back")
                    put("icon", "◀�?)
                })
            })
        }.toString(2)
    }

    override fun getDefaultSkillsConfig(): String {
        return JSONObject().apply {
            put("version", "1.0")
            put("description", "frankenAI Skills Configuration")
            put("skills", JSONObject())
        }.toString(2)
    }

    override fun getDefaultWelcomeMessage(): String {
        return "欢迎使用 frankenAI！我是你的个�?AI 助手，随时为你服务�?
    }
}

class AndroidModelConfigProvider : WorkspaceCore.ModelConfigProvider {
    override fun getDefaultModelsConfig(): String {
        return JSONObject().apply {
            put("version", "1.0")
            put("description", "frankenAI Models Configuration")
            put("active_model", "qwen2.5-1.5b-q4_k_m")
            put("models", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "qwen2.5-1.5b-q4_k_m")
                    put("name", "Qwen 2.5 1.5B")
                    put("size", "1.5B")
                    put("quantization", "Q4_K_M")
                    put("status", "available")
                })
            })
        }.toString(2)
    }

    override fun getDefaultCloudApiConfig(): String {
        return JSONObject().apply {
            put("version", "1.0")
            put("description", "frankenAI Cloud API Configuration")
            put("providers", JSONObject().apply {
                put("openai", JSONObject().apply {
                    put("enabled", false)
                    put("api_key", "")
                    put("base_url", "https://api.openai.com/v1")
                })
                put("anthropic", JSONObject().apply {
                    put("enabled", false)
                    put("api_key", "")
                    put("base_url", "https://api.anthropic.com")
                })
            })
        }.toString(2)
    }

    override fun getDefaultModelRules(): String {
        return JSONObject().apply {
            put("version", "1.0")
            put("description", "frankenAI Model Selection Rules")
            put("selection_criteria", JSONObject().apply {
                put("simple_task", "local_small")
                put("complex_task", "local_large")
                put("vision_task", "vision_model")
                put("cloud_fallback", true)
            })
            put("invocation_templates", JSONObject().apply {
                put("local", "Use the local GGUF model")
                put("cloud", "Use the cloud API model")
            })
        }.toString(2)
    }
}
