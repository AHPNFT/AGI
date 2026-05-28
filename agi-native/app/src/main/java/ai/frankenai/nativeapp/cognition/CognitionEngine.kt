package ai.frankenai.nativeapp.cognition

import android.content.Context
import android.os.Build
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class UserProfile(
    val name: String = "",
    val preferredLanguage: String = "zh",
    val timezone: String = "Asia/Shanghai",
    val notes: String = "",
    val preferences: Map<String, String> = emptyMap(),
    val frequentContacts: List<String> = emptyList(),
    val frequentApps: List<String> = emptyList(),
    val interactionCount: Int = 0,
    val lastInteraction: String = "",
    val createdAt: String = ""
)

@Serializable
data class MemoryEntry(
    val id: String,
    val content: String,
    val category: String,
    val timestamp: String,
    val importance: Int = 5,
    val accessCount: Int = 0,
    val tags: List<String> = emptyList()
)

@Serializable
data class DailyLog(
    val date: String,
    val entries: List<LogEntry> = emptyList()
)

@Serializable
data class LogEntry(
    val time: String,
    val type: String,
    val content: String,
    val metadata: Map<String, String> = emptyMap()
)

@Serializable
data class Skill(
    val id: String,
    val name: String,
    val description: String,
    val triggerKeywords: List<String>,
    val actions: List<String>,
    val examples: List<String>,
    val confidence: Int = 50,
    val usageCount: Int = 0,
    val lastUsed: String = "",
    val createdAt: String = "",
    val category: String = "general"
)

@Serializable
data class SkillReflection(
    val taskDescription: String,
    val successful: Boolean,
    val keyInsight: String,
    val potentialSkill: String = "",
    val timestamp: String = ""
)

@Serializable
data class AgiIdentity(
    val name: String = "frankenAI",
    val version: String = "2.1.1",
    val personality: String = "helpful",
    val capabilities: List<String> = listOf(
        "phone_control", "app_management", "contact_management",
        "navigation", "screen_control", "system_settings",
        "web_search", "file_management", "code_execution",
        "smart_home", "voice_interaction"
    ),
    val currentModel: String = "",
    val currentMode: String = "agent",
    val mood: String = "neutral",
    val selfAwareness: String = ""
)

class CognitionEngine(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    private val workspaceDir: File by lazy {
        ai.frankenai.nativeapp.util.WorkspaceManager.getWorkspaceDir()
            ?: throw IllegalStateException("外部工作区未初始化，请授予存储权�?)
    }
    private val cognitionDir: File by lazy { workspaceDir }
    private val wsMemoryDir: File by lazy {
        ai.frankenai.nativeapp.util.WorkspaceManager.getMemoryDir()
            ?: throw IllegalStateException("外部记忆目录未初始化，请授予存储权限")
    }
    private val memoryDir: File by lazy { File(cognitionDir, "memory").apply { mkdirs() } }
    private val dailyDir: File by lazy { File(wsMemoryDir, "daily").apply { mkdirs() } }
    private val dreamsDir: File by lazy { File(wsMemoryDir, "dreams").apply { mkdirs() } }
    private val skillsDir: File by lazy {
        ai.frankenai.nativeapp.util.WorkspaceManager.getSkillsDir()
            ?: throw IllegalStateException("外部技能目录未初始化，请授予存储权�?)
    }

    private val identityFile: File by lazy { File(cognitionDir, "IDENTITY.json") }
    private val userProfileFile: File by lazy { File(cognitionDir, "USER.json") }
    private val longTermMemoryFile: File by lazy { File(memoryDir, "long_term.json") }
    private val shortTermMemoryFile: File by lazy { File(memoryDir, "short_term.json") }
    private val skillsFile: File by lazy { File(skillsDir, "skills.json") }
    private val reflectionsFile: File by lazy { File(skillsDir, "reflections.json") }

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    fun getIdentity(): AgiIdentity {
        return try {
            if (identityFile.exists()) {
                json.decodeFromString<AgiIdentity>(identityFile.readText())
            } else {
                val identity = AgiIdentity()
                saveIdentity(identity)
                identity
            }
        } catch (_: Exception) {
            AgiIdentity()
        }
    }

    fun saveIdentity(identity: AgiIdentity) {
        try {
            identityFile.writeText(json.encodeToString(AgiIdentity.serializer(), identity))
        } catch (_: Exception) {}
    }

    fun getUserProfile(): UserProfile {
        return try {
            if (userProfileFile.exists()) {
                json.decodeFromString<UserProfile>(userProfileFile.readText())
            } else {
                val profile = UserProfile(createdAt = dateTimeFormat.format(Date()))
                saveUserProfile(profile)
                profile
            }
        } catch (_: Exception) {
            UserProfile(createdAt = dateTimeFormat.format(Date()))
        }
    }

    fun saveUserProfile(profile: UserProfile) {
        try {
            userProfileFile.writeText(json.encodeToString(UserProfile.serializer(), profile))
        } catch (_: Exception) {}
    }

    fun getLongTermMemories(): List<MemoryEntry> {
        return try {
            if (longTermMemoryFile.exists()) {
                json.decodeFromString<List<MemoryEntry>>(longTermMemoryFile.readText())
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveLongTermMemory(memories: List<MemoryEntry>) {
        try {
            longTermMemoryFile.writeText(json.encodeToString(ListSerializer(MemoryEntry.serializer()), memories))
        } catch (_: Exception) {}
    }

    fun addLongTermMemory(content: String, category: String, importance: Int = 5, tags: List<String> = emptyList()) {
        val memories = getLongTermMemories().toMutableList()
        val entry = MemoryEntry(
            id = "mem_${System.currentTimeMillis()}",
            content = content,
            category = category,
            timestamp = dateTimeFormat.format(Date()),
            importance = importance,
            tags = tags
        )
        memories.add(entry)
        if (memories.size > 500) {
            val sorted = memories.sortedByDescending { it.importance }
            saveLongTermMemory(sorted.take(500))
        } else {
            saveLongTermMemory(memories)
        }
    }

    fun getShortTermMemories(): List<MemoryEntry> {
        return try {
            if (shortTermMemoryFile.exists()) {
                json.decodeFromString<List<MemoryEntry>>(shortTermMemoryFile.readText())
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addShortTermMemory(content: String, category: String, tags: List<String> = emptyList()) {
        val memories = getShortTermMemories().toMutableList()
        val entry = MemoryEntry(
            id = "stm_${System.currentTimeMillis()}",
            content = content,
            category = category,
            timestamp = dateTimeFormat.format(Date()),
            importance = 3,
            tags = tags
        )
        memories.add(entry)
        if (memories.size > 50) {
            saveShortTermMemory(memories.takeLast(50))
        } else {
            saveShortTermMemory(memories)
        }
    }

    private fun saveShortTermMemory(memories: List<MemoryEntry>) {
        try {
            shortTermMemoryFile.writeText(json.encodeToString(ListSerializer(MemoryEntry.serializer()), memories))
        } catch (_: Exception) {}
    }

    fun logDailyEntry(type: String, content: String, metadata: Map<String, String> = emptyMap()) {
        try {
            val today = dateFormat.format(Date())
            val dailyFile = File(dailyDir, "$today.json")
            val log = if (dailyFile.exists()) {
                try { json.decodeFromString<DailyLog>(dailyFile.readText()) } catch (_: Exception) { DailyLog(today) }
            } else {
                DailyLog(today)
            }
            val entry = LogEntry(
                time = timeFormat.format(Date()),
                type = type,
                content = content,
                metadata = metadata
            )
            val updated = log.copy(entries = log.entries + entry)
            dailyFile.writeText(json.encodeToString(DailyLog.serializer(), updated))
        } catch (_: Exception) {}
    }

    fun getRecentDailyLogs(days: Int = 3): List<DailyLog> {
        val logs = mutableListOf<DailyLog>()
        val cal = java.util.Calendar.getInstance()
        for (i in 0 until days) {
            val dateStr = dateFormat.format(cal.time)
            val file = File(dailyDir, "$dateStr.json")
            if (file.exists()) {
                try {
                    logs.add(json.decodeFromString<DailyLog>(file.readText()))
                } catch (_: Exception) {}
            }
            cal.add(java.util.Calendar.DAY_OF_YEAR, -1)
        }
        return logs
    }

    fun buildSelfAwarenessContext(): String {
        val identity = getIdentity()
        val profile = getUserProfile()
        val longTermMemories = getLongTermMemories()
        val shortTermMemories = getShortTermMemories()
        val recentLogs = getRecentDailyLogs(2)

        val sb = StringBuilder()

        sb.appendLine("=== frankenAI SELF-AWARENESS ===")
        sb.appendLine("I am ${identity.name}, version ${identity.version}.")
        sb.appendLine("My current mode: ${identity.currentMode}.")
        sb.appendLine("My current model: ${identity.currentModel.ifEmpty { "not configured" }}.")
        sb.appendLine("My capabilities: ${identity.capabilities.joinToString(", ")}.")

        if (profile.name.isNotEmpty()) {
            sb.appendLine("My user's name: ${profile.name}.")
        }
        if (profile.preferredLanguage.isNotEmpty()) {
            sb.appendLine("My user's preferred language: ${profile.preferredLanguage}.")
        }
        if (profile.frequentApps.isNotEmpty()) {
            sb.appendLine("My user's frequent apps: ${profile.frequentApps.joinToString(", ")}.")
        }
        if (profile.frequentContacts.isNotEmpty()) {
            sb.appendLine("My user's frequent contacts: ${profile.frequentContacts.joinToString(", ")}.")
        }
        if (profile.preferences.isNotEmpty()) {
            sb.appendLine("My user's preferences:")
            profile.preferences.forEach { (k, v) -> sb.appendLine("  - $k: $v") }
        }

        if (shortTermMemories.isNotEmpty()) {
            sb.appendLine("Recent short-term memories:")
            shortTermMemories.takeLast(10).forEach { mem ->
                sb.appendLine("  [${mem.category}] ${mem.content}")
            }
        }

        if (longTermMemories.isNotEmpty()) {
            sb.appendLine("Important long-term memories:")
            longTermMemories.sortedByDescending { it.importance }.take(10).forEach { mem ->
                sb.appendLine("  [${mem.category}] ${mem.content}")
            }
        }

        if (recentLogs.isNotEmpty()) {
            sb.appendLine("Recent activity:")
            recentLogs.first().entries.takeLast(5).forEach { entry ->
                sb.appendLine("  [${entry.time}] ${entry.type}: ${entry.content.take(100)}")
            }
        }

        val learnedSkills = getLearnedSkillsContext()
        if (learnedSkills.isNotEmpty()) {
            sb.append(learnedSkills)
        }

        sb.appendLine("Current time: ${dateTimeFormat.format(Date())}.")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}.")

        return sb.toString()
    }

    fun updateUserPreference(key: String, value: String) {
        val profile = getUserProfile()
        val updatedPrefs = profile.preferences.toMutableMap()
        updatedPrefs[key] = value
        saveUserProfile(profile.copy(
            preferences = updatedPrefs,
            lastInteraction = dateTimeFormat.format(Date()),
            interactionCount = profile.interactionCount + 1
        ))
    }

    fun updateFrequentApps(apps: List<String>) {
        val profile = getUserProfile()
        saveUserProfile(profile.copy(
            frequentApps = apps,
            lastInteraction = dateTimeFormat.format(Date())
        ))
    }

    fun updateFrequentContacts(contacts: List<String>) {
        val profile = getUserProfile()
        saveUserProfile(profile.copy(
            frequentContacts = contacts,
            lastInteraction = dateTimeFormat.format(Date())
        ))
    }

    fun consolidateMemories() {
        val shortTerm = getShortTermMemories()
        val important = shortTerm.filter { it.accessCount > 2 || it.importance >= 7 }
        if (important.isNotEmpty()) {
            val longTerm = getLongTermMemories().toMutableList()
            longTerm.addAll(important)
            saveLongTermMemory(longTerm.sortedByDescending { it.importance }.take(500))
            val remaining = shortTerm.filter { it.id !in important.map { m -> m.id } }
            saveShortTermMemory(remaining)
        }
        reflexOnRecentActivity()
    }

    private fun reflexOnRecentActivity() {
        val recentLogs = getRecentDailyLogs(3)
        if (recentLogs.isEmpty()) return
        val recentEntries = recentLogs.flatMap { it.entries }
        val taskEntries = recentEntries.filter { it.type == "conversation" && it.content.contains("tool_call") }
        if (taskEntries.size >= 3) {
            val reflection = reflectOnTasks(taskEntries.takeLast(5))
            if (reflection.potentialSkill.isNotEmpty()) {
                val existingSkill = getSkills().find { it.name == reflection.potentialSkill }
                if (existingSkill == null) {
                    createSkillFromReflection(reflection)
                } else {
                    incrementSkillUsage(existingSkill.id)
                }
            }
        }
    }

    private fun reflectOnTasks(taskEntries: List<LogEntry>): SkillReflection {
        val taskDescriptions = taskEntries.map { it.content.take(200) }.joinToString("\n")
        val successful = taskEntries.size >= 3
        val insight = if (successful) {
            "成功完成�?{taskEntries.size}个任务，模式识别：定时任务、重复操作可考虑提炼为技�?
        } else {
            "部分任务遇到问题，需要从错误中学�?
        }
        val potentialSkill = extractSkillName(taskDescriptions)
        return SkillReflection(
            taskDescription = taskDescriptions.take(300),
            successful = successful,
            keyInsight = insight,
            potentialSkill = potentialSkill,
            timestamp = dateTimeFormat.format(Date())
        )
    }

    private fun extractSkillName(taskDescription: String): String {
        val keywords = listOf("闹钟", "提醒", "短信", "电话", "导航", "音乐", "天气", "搜索", "记录")
        for (keyword in keywords) {
            if (taskDescription.contains(keyword)) {
                return "auto_$keyword"
            }
        }
        return ""
    }

    private fun createSkillFromReflection(reflection: SkillReflection) {
        if (reflection.potentialSkill.isEmpty()) return
        val skill = Skill(
            id = "skill_${System.currentTimeMillis()}",
            name = reflection.potentialSkill,
            description = "从实际任务中学习的技能：${reflection.keyInsight}",
            triggerKeywords = reflection.potentialSkill.removePrefix("auto_").let { listOf(it, "${it}提醒", "帮我${it}") },
            actions = listOf("tool_call"),
            examples = listOf(reflection.taskDescription.take(100)),
            confidence = 60,
            usageCount = 0,
            lastUsed = "",
            createdAt = dateTimeFormat.format(Date()),
            category = "learned"
        )
        val skills = getSkills().toMutableList()
        skills.add(skill)
        saveSkills(skills)
    }

    fun getSkills(): List<Skill> {
        return try {
            if (skillsFile.exists()) {
                json.decodeFromString<List<Skill>>(skillsFile.readText())
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveSkills(skills: List<Skill>) {
        try {
            skillsFile.writeText(json.encodeToString(ListSerializer(Skill.serializer()), skills))
        } catch (_: Exception) {}
    }

    fun incrementSkillUsage(skillId: String) {
        val skills = getSkills().map {
            if (it.id == skillId) {
                it.copy(usageCount = it.usageCount + 1, lastUsed = dateTimeFormat.format(Date()))
            } else it
        }
        saveSkills(skills)
    }

    fun findRelevantSkills(query: String): List<Skill> {
        val skills = getSkills()
        if (skills.isEmpty()) return emptyList()
        val query_lower = query.lowercase()
        return skills.filter { skill ->
            skill.triggerKeywords.any { it.lowercase().contains(query_lower) } ||
            skill.name.lowercase().contains(query_lower) ||
            skill.description.lowercase().contains(query_lower)
        }.sortedByDescending { it.usageCount * 10 + it.confidence }
    }

    fun getLearnedSkillsContext(): String {
        val skills = getSkills()
        if (skills.isEmpty()) return ""
        val sb = StringBuilder()
        sb.appendLine("\n=== LEARNED SKILLS (from past experience) ===")
        skills.forEach { skill ->
            sb.appendLine("${skill.name}: ${skill.description}")
            sb.appendLine("  Keywords: ${skill.triggerKeywords.joinToString(", ")}")
            sb.appendLine("  Used ${skill.usageCount} times, confidence: ${skill.confidence}%")
        }
        return sb.toString()
    }

    fun recordReflection(reflection: SkillReflection) {
        try {
            val reflections = getReflections().toMutableList()
            reflections.add(reflection)
            if (reflections.size > 100) {
                saveReflections(reflections.takeLast(100))
            } else {
                saveReflections(reflections)
            }
        } catch (_: Exception) {}
    }

    private fun getReflections(): List<SkillReflection> {
        return try {
            if (reflectionsFile.exists()) {
                json.decodeFromString<List<SkillReflection>>(reflectionsFile.readText())
            } else emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveReflections(reflections: List<SkillReflection>) {
        try {
            reflectionsFile.writeText(json.encodeToString(ListSerializer(SkillReflection.serializer()), reflections))
        } catch (_: Exception) {}
    }

    fun clearAllMemories() {
        longTermMemoryFile.delete()
        shortTermMemoryFile.delete()
        dailyDir.listFiles()?.forEach { it.delete() }
        dreamsDir.listFiles()?.forEach { it.delete() }
        skillsDir.listFiles()?.forEach { it.delete() }
    }

    fun getMemoryStats(): MemoryStats {
        return MemoryStats(
            longTermCount = getLongTermMemories().size,
            shortTermCount = getShortTermMemories().size,
            dailyLogCount = dailyDir.listFiles()?.size ?: 0,
            userProfileExists = userProfileFile.exists(),
            interactionCount = getUserProfile().interactionCount,
            skillCount = getSkills().size
        )
    }
}

data class MemoryStats(
    val longTermCount: Int,
    val shortTermCount: Int,
    val dailyLogCount: Int,
    val userProfileExists: Boolean,
    val interactionCount: Int,
    val skillCount: Int = 0
)
