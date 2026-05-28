package ai.frankenai.nativeapp.util

import kotlinx.coroutines.*
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileReader
import java.io.FileWriter
import java.util.concurrent.atomic.AtomicBoolean

/**
 * WorkspaceCore - 平台无关的工作区核心模块
 * 
 * 设计目标�?
 * 1. 零平台依赖（�?Android/iOS/Desktop API�?
 * 2. 所有模板和配置都从外部文件读取，不依赖 assets/bundle
 * 3. iOS/Windows/Linux 版本只需实现 PlatformWorkspaceProvider 接口
 * 4. 核心逻辑（文件监控、配置读写、技能管理）完全复用
 */
object WorkspaceCore {

    const val WORKSPACE_DIR_NAME = "frankenAI"
    const val WORKSPACE_SUBDIR = "workspace"
    const val LOG_SUBDIR = "logs"
    const val SKILLS_SUBDIR = "skills"
    const val MEMORY_SUBDIR = "memory"
    const val MODELS_SUBDIR = "models"
    const val TOOLS_CONFIG_FILE = "tools_config.json"
    const val SHORTCUTS_FILE = "shortcuts.json"
    const val SKILLS_CONFIG_FILE = "skills_config.json"
    const val WELCOME_FILE = "WELCOME.md"
    const val MODELS_CONFIG_FILE = "models_config.json"
    const val CLOUD_API_CONFIG_FILE = "cloud_api_config.json"
    const val MODEL_RULES_FILE = "model_rules.json"

    private var workspaceRoot: File? = null
    private var workspaceDir: File? = null
    private var logsDir: File? = null
    private var skillsDir: File? = null
    private var memoryDir: File? = null
    private var modelsDir: File? = null

    private var fileWatcherJob: Job? = null
    private val isWatching = AtomicBoolean(false)
    private val fileTimestamps = mutableMapOf<String, Long>()
    private val changeListeners = mutableListOf<((String) -> Unit)>()
    private const val WATCH_INTERVAL_MS = 2000L

    fun getWorkspaceDir(): File? = workspaceDir
    fun getLogsDir(): File? = logsDir
    fun getSkillsDir(): File? = skillsDir
    fun getMemoryDir(): File? = memoryDir
    fun getModelsDir(): File? = modelsDir
    fun getWorkspaceRoot(): File? = workspaceRoot

    fun isInitialized(): Boolean = workspaceDir != null && workspaceDir?.exists() == true

    fun initFromPath(externalPath: File): Boolean {
        try {
            workspaceRoot = File(externalPath, WORKSPACE_DIR_NAME)
            workspaceDir = File(workspaceRoot, WORKSPACE_SUBDIR)
            logsDir = File(workspaceRoot, LOG_SUBDIR)
            skillsDir = File(workspaceRoot, SKILLS_SUBDIR)
            memoryDir = File(workspaceRoot, MEMORY_SUBDIR)
            modelsDir = File(workspaceRoot, MODELS_SUBDIR)

            workspaceDir?.mkdirs()
            logsDir?.mkdirs()
            skillsDir?.mkdirs()
            memoryDir?.mkdirs()
            modelsDir?.mkdirs()

            if (workspaceDir?.canWrite() == true) {
                RuntimeLogger.i("WorkspaceCore", "Workspace initialized at ${workspaceDir?.absolutePath}")
                recordFileTimestamps()
                return true
            } else {
                RuntimeLogger.e("WorkspaceCore", "Workspace directory not writable at ${workspaceDir?.absolutePath}")
                return false
            }
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to init workspace: ${e.message}", e)
            return false
        }
    }

    fun startFileWatcher(scope: CoroutineScope) {
        if (isWatching.getAndSet(true)) return
        
        fileWatcherJob = scope.launch {
            while (isActive) {
                try {
                    checkForChanges()
                } catch (e: Exception) {
                    RuntimeLogger.e("WorkspaceCore", "File watcher error: ${e.message}")
                }
                delay(WATCH_INTERVAL_MS)
            }
        }
        RuntimeLogger.i("WorkspaceCore", "File watcher started")
    }

    fun stopFileWatcher() {
        fileWatcherJob?.cancel()
        isWatching.set(false)
        RuntimeLogger.i("WorkspaceCore", "File watcher stopped")
    }

    fun addChangeListener(listener: (String) -> Unit) {
        changeListeners.add(listener)
    }

    fun removeChangeListener(listener: (String) -> Unit) {
        changeListeners.remove(listener)
    }

    private fun recordFileTimestamps() {
        val watchedFiles = listOf(
            TOOLS_CONFIG_FILE,
            SHORTCUTS_FILE,
            SKILLS_CONFIG_FILE,
            WELCOME_FILE
        )
        watchedFiles.forEach { fileName ->
            val file = File(workspaceDir, fileName)
            if (file.exists()) {
                fileTimestamps[fileName] = file.lastModified()
            }
        }
    }

    private fun checkForChanges() {
        val watchedFiles = listOf(
            TOOLS_CONFIG_FILE,
            SHORTCUTS_FILE,
            SKILLS_CONFIG_FILE,
            WELCOME_FILE
        )
        
        watchedFiles.forEach { fileName ->
            val file = File(workspaceDir, fileName)
            val currentTimestamp = if (file.exists()) file.lastModified() else -1
            val previousTimestamp = fileTimestamps[fileName] ?: -1
            
            if (currentTimestamp != previousTimestamp) {
                fileTimestamps[fileName] = currentTimestamp
                RuntimeLogger.i("WorkspaceCore", "File changed: $fileName")
                changeListeners.forEach { listener ->
                    try {
                        listener(fileName)
                    } catch (e: Exception) {
                        RuntimeLogger.e("WorkspaceCore", "Listener error for $fileName: ${e.message}")
                    }
                }
            }
        }
    }

    fun ensureTemplateFilesExist(templateProvider: TemplateProvider) {
        val wsDir = workspaceDir ?: return
        
        val templates = listOf(
            "AGENTS.md", "SOUL.md", "USER.md", "TOOLS.md", 
            "IDENTITY.md", "HEARTBEAT.md", "MEMORY.md", "README.md"
        )
        
        for (template in templates) {
            val targetFile = File(wsDir, template)
            if (!targetFile.exists()) {
                try {
                    val content = templateProvider.getTemplate(template)
                    if (content != null) {
                        targetFile.writeText(content)
                        RuntimeLogger.i("WorkspaceCore", "Created template: $template")
                    }
                } catch (e: Exception) {
                    RuntimeLogger.w("WorkspaceCore", "Failed to create template $template: ${e.message}")
                }
            }
        }
    }

    fun ensureDefaultConfigFilesExist(configProvider: ConfigProvider) {
        val wsDir = workspaceDir ?: return

        val toolsConfigFile = File(wsDir, TOOLS_CONFIG_FILE)
        if (!toolsConfigFile.exists()) {
            try {
                toolsConfigFile.writeText(configProvider.getDefaultToolsConfig())
                RuntimeLogger.i("WorkspaceCore", "Created default tools config")
            } catch (e: Exception) {
                RuntimeLogger.w("WorkspaceCore", "Failed to create tools config: ${e.message}")
            }
        }

        val shortcutsFile = File(wsDir, SHORTCUTS_FILE)
        if (!shortcutsFile.exists()) {
            try {
                shortcutsFile.writeText(configProvider.getDefaultShortcutsConfig())
                RuntimeLogger.i("WorkspaceCore", "Created default shortcuts config")
            } catch (e: Exception) {
                RuntimeLogger.w("WorkspaceCore", "Failed to create shortcuts config: ${e.message}")
            }
        }

        val skillsConfigFile = File(wsDir, SKILLS_CONFIG_FILE)
        if (!skillsConfigFile.exists()) {
            try {
                skillsConfigFile.writeText(configProvider.getDefaultSkillsConfig())
                RuntimeLogger.i("WorkspaceCore", "Created default skills config")
            } catch (e: Exception) {
                RuntimeLogger.w("WorkspaceCore", "Failed to create skills config: ${e.message}")
            }
        }

        val welcomeFile = File(wsDir, WELCOME_FILE)
        if (!welcomeFile.exists()) {
            try {
                welcomeFile.writeText(configProvider.getDefaultWelcomeMessage())
                RuntimeLogger.i("WorkspaceCore", "Created default welcome message")
            } catch (e: Exception) {
                RuntimeLogger.w("WorkspaceCore", "Failed to create welcome message: ${e.message}")
            }
        }
    }

    fun ensureMemoryStructureExists() {
        val wsDir = workspaceDir ?: return
        val memDir = File(wsDir, "memory")
        memDir.mkdirs()
        
        val dailyDir = File(memDir, "daily")
        dailyDir.mkdirs()
        
        val dreamsDir = File(memDir, "dreams")
        dreamsDir.mkdirs()
    }

    fun ensureCriticalExternalFilesExist() {
        val wsDir = workspaceDir ?: return

        val memoryFile = File(wsDir, "memory.json")
        if (!memoryFile.exists()) {
            try {
                val defaultMemory = JSONObject().apply {
                    put("version", "1.0")
                    put("created_at", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).format(java.util.Date()))
                    put("short_term", JSONArray())
                    put("long_term", JSONObject().apply {
                        put("user_preferences", JSONObject())
                        put("interaction_patterns", JSONObject())
                        put("knowledge_base", JSONObject())
                    })
                    put("summary", "")
                }
                memoryFile.writeText(defaultMemory.toString(2))
                RuntimeLogger.i("WorkspaceCore", "Created memory.json")
            } catch (e: Exception) {
                RuntimeLogger.w("WorkspaceCore", "Failed to create memory.json: ${e.message}")
            }
        }

        val skillsDir = File(wsDir, "skills")
        if (!skillsDir.exists()) {
            try {
                skillsDir.mkdirs()
                RuntimeLogger.i("WorkspaceCore", "Created skills/ directory")
            } catch (e: Exception) {
                RuntimeLogger.w("WorkspaceCore", "Failed to create skills/: ${e.message}")
            }
        }
    }

    fun installSkillsFromCatalog(catalogJson: String?, skillsDirOverride: File? = null): Int {
        val targetSkillsDir = skillsDirOverride ?: skillsDir ?: return 0
        targetSkillsDir.mkdirs()
        
        if (catalogJson == null) {
            RuntimeLogger.w("WorkspaceCore", "Skills catalog is null, cannot install skills")
            return 0
        }
        
        var installedCount = 0
        try {
            val catalog = JSONArray(catalogJson)
            
            for (i in 0 until catalog.length()) {
                try {
                    val skillObj = catalog.getJSONObject(i)
                    val skillId = skillObj.optString("id", "")
                    val skillName = skillObj.optString("name", skillId)
                    val skillVersion = skillObj.optString("version", "1.0.0")
                    val skillDescription = skillObj.optString("description", "")
                    val skillEmoji = skillObj.optString("emoji", "")
                    val requiresBins = skillObj.optJSONArray("requiresBins") ?: JSONArray()
                    val requiresEnv = skillObj.optJSONArray("requiresEnv") ?: JSONArray()
                    val skillDirectory = skillObj.optString("directory", skillId)
                    
                    val targetDir = File(targetSkillsDir, skillId)
                    targetDir.mkdirs()
                    
                    val enabledFile = File(targetDir, "enabled")
                    if (enabledFile.exists()) continue
                    
                    val manifest = JSONObject().apply {
                        put("id", skillId)
                        put("name", skillName)
                        put("version", skillVersion)
                        put("description", skillDescription)
                        put("emoji", skillEmoji)
                        put("requiresBins", requiresBins)
                        put("requiresEnv", requiresEnv)
                        put("directory", skillDirectory)
                    }

                    File(targetDir, "skill.json").writeText(manifest.toString(2))
                    enabledFile.writeText("")

                    RuntimeLogger.i("WorkspaceCore", "Installed skill: $skillName v$skillVersion")
                    installedCount++
                } catch (e: Exception) {
                    RuntimeLogger.w("WorkspaceCore", "Failed to install skill: ${e.message}")
                }
            }

            if (installedCount > 0) {
                RuntimeLogger.i("WorkspaceCore", "Successfully installed $installedCount skills to ${targetSkillsDir.absolutePath}")
            }
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to load skills catalog: ${e.message}", e)
        }
        
        return installedCount
    }

    fun copyModelConfigs(modelConfigProvider: ModelConfigProvider) {
        val wsDir = workspaceDir ?: return

        val modelsConfigFile = File(wsDir, MODELS_CONFIG_FILE)
        if (!modelsConfigFile.exists()) {
            try {
                modelsConfigFile.writeText(modelConfigProvider.getDefaultModelsConfig())
                RuntimeLogger.i("WorkspaceCore", "Created default models config")
            } catch (e: Exception) {
                RuntimeLogger.w("WorkspaceCore", "Failed to create models config: ${e.message}")
            }
        }

        val cloudApiConfigFile = File(wsDir, CLOUD_API_CONFIG_FILE)
        if (!cloudApiConfigFile.exists()) {
            try {
                cloudApiConfigFile.writeText(modelConfigProvider.getDefaultCloudApiConfig())
                RuntimeLogger.i("WorkspaceCore", "Created default cloud API config")
            } catch (e: Exception) {
                RuntimeLogger.w("WorkspaceCore", "Failed to create cloud API config: ${e.message}")
            }
        }

        val modelRulesFile = File(wsDir, MODEL_RULES_FILE)
        if (!modelRulesFile.exists()) {
            try {
                modelRulesFile.writeText(modelConfigProvider.getDefaultModelRules())
                RuntimeLogger.i("WorkspaceCore", "Created default model rules")
            } catch (e: Exception) {
                RuntimeLogger.w("WorkspaceCore", "Failed to create model rules: ${e.message}")
            }
        }
    }

    fun getToolsConfig(): JSONObject? {
        val file = File(workspaceDir, TOOLS_CONFIG_FILE)
        return try {
            if (file.exists()) JSONObject(FileReader(file).readText()) else null
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to read tools config: ${e.message}")
            null
        }
    }

    fun saveToolsConfig(config: JSONObject): Boolean {
        val file = File(workspaceDir, TOOLS_CONFIG_FILE)
        return try {
            FileWriter(file).use { it.write(config.toString(2)) }
            true
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to save tools config: ${e.message}")
            false
        }
    }

    fun isToolEnabled(toolName: String): Boolean {
        val config = getToolsConfig() ?: return true
        return try {
            val tools = config.optJSONObject("tools") ?: return true
            val toolConfig = tools.optJSONObject(toolName) ?: return true
            toolConfig.optBoolean("enabled", true)
        } catch (e: Exception) {
            true
        }
    }

    fun getShortcutsConfig(): JSONObject? {
        val file = File(workspaceDir, SHORTCUTS_FILE)
        return try {
            if (file.exists()) JSONObject(FileReader(file).readText()) else null
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to read shortcuts config: ${e.message}")
            null
        }
    }

    fun saveShortcutsConfig(config: JSONObject): Boolean {
        val file = File(workspaceDir, SHORTCUTS_FILE)
        return try {
            FileWriter(file).use { it.write(config.toString(2)) }
            true
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to save shortcuts config: ${e.message}")
            false
        }
    }

    fun getSkillsConfig(): JSONObject? {
        val file = File(workspaceDir, SKILLS_CONFIG_FILE)
        return try {
            if (file.exists()) JSONObject(FileReader(file).readText()) else null
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to read skills config: ${e.message}")
            null
        }
    }

    fun saveSkillsConfig(config: JSONObject): Boolean {
        val file = File(workspaceDir, SKILLS_CONFIG_FILE)
        return try {
            FileWriter(file).use { it.write(config.toString(2)) }
            true
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to save skills config: ${e.message}")
            false
        }
    }

    fun isSkillEnabled(skillId: String): Boolean {
        val config = getSkillsConfig() ?: return true
        return try {
            val skills = config.optJSONObject("skills") ?: return true
            val skillConfig = skills.optJSONObject(skillId) ?: return true
            skillConfig.optBoolean("enabled", true)
        } catch (e: Exception) {
            true
        }
    }

    fun getWelcomeMessage(): String? {
        val file = File(workspaceDir, WELCOME_FILE)
        return try {
            if (file.exists()) file.readText() else null
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to read welcome message: ${e.message}")
            null
        }
    }

    fun saveWelcomeMessage(message: String): Boolean {
        val file = File(workspaceDir, WELCOME_FILE)
        return try {
            file.writeText(message)
            true
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to save welcome message: ${e.message}")
            false
        }
    }

    fun getModelsConfig(): JSONObject? {
        val file = File(workspaceDir, MODELS_CONFIG_FILE)
        return try {
            if (file.exists()) JSONObject(FileReader(file).readText()) else null
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to read models config: ${e.message}")
            null
        }
    }

    fun saveModelsConfig(config: JSONObject): Boolean {
        val file = File(workspaceDir, MODELS_CONFIG_FILE)
        return try {
            FileWriter(file).use { it.write(config.toString(2)) }
            true
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to save models config: ${e.message}")
            false
        }
    }

    fun getCloudApiConfig(): JSONObject? {
        val file = File(workspaceDir, CLOUD_API_CONFIG_FILE)
        return try {
            if (file.exists()) JSONObject(FileReader(file).readText()) else null
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to read cloud API config: ${e.message}")
            null
        }
    }

    fun saveCloudApiConfig(config: JSONObject): Boolean {
        val file = File(workspaceDir, CLOUD_API_CONFIG_FILE)
        return try {
            FileWriter(file).use { it.write(config.toString(2)) }
            true
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to save cloud API config: ${e.message}")
            false
        }
    }

    fun getModelRules(): JSONObject? {
        val file = File(workspaceDir, MODEL_RULES_FILE)
        return try {
            if (file.exists()) JSONObject(FileReader(file).readText()) else null
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to read model rules: ${e.message}")
            null
        }
    }

    fun saveModelRules(config: JSONObject): Boolean {
        val file = File(workspaceDir, MODEL_RULES_FILE)
        return try {
            FileWriter(file).use { it.write(config.toString(2)) }
            true
        } catch (e: Exception) {
            RuntimeLogger.e("WorkspaceCore", "Failed to save model rules: ${e.message}")
            false
        }
    }

    interface TemplateProvider {
        fun getTemplate(templateName: String): String?
    }

    interface ConfigProvider {
        fun getDefaultToolsConfig(): String
        fun getDefaultShortcutsConfig(): String
        fun getDefaultSkillsConfig(): String
        fun getDefaultWelcomeMessage(): String
    }

    interface ModelConfigProvider {
        fun getDefaultModelsConfig(): String
        fun getDefaultCloudApiConfig(): String
        fun getDefaultModelRules(): String
    }
}
