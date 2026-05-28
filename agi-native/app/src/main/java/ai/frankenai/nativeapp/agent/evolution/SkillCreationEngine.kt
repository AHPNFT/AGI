package ai.frankenai.nativeapp.agent.evolution

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 技能自创建引擎 �?学习 Hermes 的核心能�?
 * 
 * 功能�?
 * 1. 从复杂任务执行经验中自动创建技�?
 * 2. 从用户反馈中改进现有技�?
 * 3. 技能质量评分与验证
 * 4. 技能版本管�?
 */
object SkillCreationEngine {
    private const val TAG = "SkillCreation"
    private const val SKILLS_DIR = "skills"
    private const val SKILL_EVOLUTION_LOG = "skill_evolution"
    private const val TASK_EXPERIENCE_LOG = "task_experience"

    data class SkillTemplate(
        val name: String,
        val description: String,
        val category: String,
        val triggers: List<String>,
        val steps: List<String>,
        val tools: List<String>,
        val config: Map<String, String> = emptyMap()
    )

    data class TaskExperience(
        val taskId: String,
        val description: String,
        val toolsUsed: List<String>,
        val steps: List<String>,
        val success: Boolean,
        val userFeedback: String?,
        val timestamp: Long,
        val duration: Long
    )

    data class SkillVersion(
        val version: Int,
        val content: String,
        val createdAt: Long,
        val changeLog: String
    )

    // 经验积累
    private val taskExperiences = mutableListOf<TaskExperience>()
    private val skillVersions = mutableMapOf<String, MutableList<SkillVersion>>()

    /**
     * 记录任务经验 �?每次复杂任务完成后调�?
     */
    suspend fun recordTaskExperience(
        context: Context,
        taskId: String,
        description: String,
        toolsUsed: List<String>,
        steps: List<String>,
        success: Boolean,
        userFeedback: String? = null,
        duration: Long
    ) {
        val experience = TaskExperience(
            taskId = taskId,
            description = description,
            toolsUsed = toolsUsed,
            steps = steps,
            success = success,
            userFeedback = userFeedback,
            timestamp = System.currentTimeMillis(),
            duration = duration
        )

        taskExperiences.add(experience)
        persistExperience(context, experience)

        Log.i(TAG, "Recorded experience: $description (success=$success)")

        // 如果任务成功且复杂，尝试创建技�?
        if (success && steps.size >= 3) {
            analyzeForSkillCreation(context, experience)
        }
    }

    /**
     * 分析任务经验，判断是否应该创建新技�?
     */
    private suspend fun analyzeForSkillCreation(context: Context, experience: TaskExperience) {
        withContext(Dispatchers.IO) {
            try {
                // 检查是否有类似任务
                val similarTasks = taskExperiences.filter { exp ->
                    exp != experience && 
                    exp.success &&
                    (exp.toolsUsed.intersect(experience.toolsUsed.toSet()).size >= 2 ||
                     exp.description.containsSimilar(experience.description))
                }

                // 如果类似任务出现 2+ 次，创建技�?
                if (similarTasks.size >= 1) {
                    val allTasks = listOf(experience) + similarTasks
                    val skillTemplate = extractSkillPattern(allTasks)
                    
                    if (skillTemplate != null) {
                        createSkillFromTemplate(context, skillTemplate)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to analyze for skill creation", e)
            }
        }
    }

    /**
     * 从多个相似任务中提取技能模�?
     */
    private fun extractSkillPattern(tasks: List<TaskExperience>): SkillTemplate? {
        if (tasks.isEmpty()) return null

        // 提取共同工具
        val commonTools = tasks
            .map { it.toolsUsed.toSet() }
            .reduce { acc, set -> acc.intersect(set) }
            .toList()

        // 提取共同步骤模式
        val commonSteps = extractCommonSteps(tasks.map { it.steps })

        // 生成技能名�?
        val name = generateSkillName(tasks)

        // 生成触发�?
        val triggers = tasks.flatMap { extractTriggers(it.description) }.distinct().take(5)

        return SkillTemplate(
            name = name,
            description = "Auto-generated from ${tasks.size} similar tasks",
            category = "auto-created",
            triggers = triggers,
            steps = commonSteps,
            tools = commonTools
        )
    }

    /**
     * 从技能模板创建技能文�?
     */
    private suspend fun createSkillFromTemplate(context: Context, template: SkillTemplate) {
        withContext(Dispatchers.IO) {
            try {
                val skillsDir = getSkillsDir(context)
                val skillDir = File(skillsDir, template.name.lowercase().replace(" ", "-"))
                
                if (skillDir.exists()) {
                    Log.i(TAG, "Skill already exists: ${template.name}")
                    return@withContext
                }

                skillDir.mkdirs()

                // 创建 SKILL.md
                val skillContent = buildSkillMarkdown(template)
                val skillFile = File(skillDir, "SKILL.md")
                skillFile.writeText(skillContent)

                // 创建 version.json
                val version = SkillVersion(
                    version = 1,
                    content = skillContent,
                    createdAt = System.currentTimeMillis(),
                    changeLog = "Auto-created from task experience"
                )
                saveVersion(skillDir, version)

                // 记录进化日志
                logEvolution(context, "CREATED", template.name, "Auto-created from ${taskExperiences.count { it.success }} successful tasks")

                Log.i(TAG, "Created skill: ${template.name}")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to create skill: ${template.name}", e)
            }
        }
    }

    /**
     * 改进现有技�?�?基于用户反馈和使用数�?
     */
    suspend fun improveSkill(
        context: Context,
        skillName: String,
        userFeedback: String,
        newSteps: List<String> = emptyList(),
        newTools: List<String> = emptyList()
    ) {
        withContext(Dispatchers.IO) {
            try {
                val skillsDir = getSkillsDir(context)
                val skillDir = File(skillsDir, skillName.lowercase().replace(" ", "-"))
                val skillFile = File(skillDir, "SKILL.md")

                if (!skillFile.exists()) {
                    Log.w(TAG, "Skill not found: $skillName")
                    return@withContext
                }

                // 读取当前技�?
                val currentContent = skillFile.readText()
                val versions = loadVersions(skillDir)
                val currentVersion = versions.maxByOrNull { it.version }?.version ?: 0

                // 生成改进后的内容
                val improvedContent = applyImprovements(currentContent, userFeedback, newSteps, newTools)

                // 保存旧版�?
                val oldVersion = SkillVersion(
                    version = currentVersion,
                    content = currentContent,
                    createdAt = System.currentTimeMillis(),
                    changeLog = "Before improvement: $userFeedback"
                )
                saveVersion(skillDir, oldVersion)

                // 写入改进后的内容
                skillFile.writeText(improvedContent)

                // 记录新版�?
                val newVersion = SkillVersion(
                    version = currentVersion + 1,
                    content = improvedContent,
                    createdAt = System.currentTimeMillis(),
                    changeLog = "Improved: $userFeedback"
                )
                saveVersion(skillDir, newVersion)

                // 记录进化日志
                logEvolution(context, "IMPROVED", skillName, "Feedback: $userFeedback")

                Log.i(TAG, "Improved skill: $skillName (v${currentVersion + 1})")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to improve skill: $skillName", e)
            }
        }
    }

    /**
     * 获取技能使用统�?
     */
    suspend fun getSkillStats(context: Context, skillName: String): SkillStats {
        return withContext(Dispatchers.IO) {
            val skillsDir = getSkillsDir(context)
            val skillDir = File(skillsDir, skillName.lowercase().replace(" ", "-"))
            val versions = loadVersions(skillDir)
            
            val experienceLog = File(context.filesDir, TASK_EXPERIENCE_LOG)
            val relatedExperiences = if (experienceLog.exists()) {
                experienceLog.readLines().filter { line ->
                    try {
                        val json = JSONObject(line)
                        json.optString("skill") == skillName
                    } catch (e: Exception) {
                        false
                    }
                }.size
            } else {
                0
            }

            SkillStats(
                currentVersion = versions.maxByOrNull { it.version }?.version ?: 0,
                totalVersions = versions.size,
                usageCount = relatedExperiences,
                lastModified = versions.maxByOrNull { it.createdAt }?.createdAt ?: 0
            )
        }
    }

    /**
     * 回滚技能到指定版本
     */
    suspend fun rollbackSkill(context: Context, skillName: String, targetVersion: Int): Boolean {
        return withContext(Dispatchers.IO) {
            try {
                val skillsDir = getSkillsDir(context)
                val skillDir = File(skillsDir, skillName.lowercase().replace(" ", "-"))
                val versions = loadVersions(skillDir)
                
                val target = versions.find { it.version == targetVersion }
                if (target == null) {
                    Log.w(TAG, "Version not found: $targetVersion")
                    return@withContext false
                }

                val skillFile = File(skillDir, "SKILL.md")
                skillFile.writeText(target.content)

                logEvolution(context, "ROLLBACK", skillName, "Rolled back to v$targetVersion")
                true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to rollback skill: $skillName", e)
                false
            }
        }
    }

    // ========== 私有辅助方法 ==========

    private fun buildSkillMarkdown(template: SkillTemplate): String {
        return buildString {
            append("---\n")
            append("name: ${template.name}\n")
            append("description: ${template.description}\n")
            append("category: ${template.category}\n")
            append("auto-created: true\n")
            append("---\n\n")
            append("# ${template.name}\n\n")
            append("${template.description}\n\n")
            append("## Triggers\n\n")
            template.triggers.forEach { trigger ->
                append("- $trigger\n")
            }
            append("\n## Steps\n\n")
            template.steps.forEachIndexed { index, step ->
                append("${index + 1}. $step\n")
            }
            append("\n## Tools\n\n")
            template.tools.forEach { tool ->
                append("- $tool\n")
            }
            if (template.config.isNotEmpty()) {
                append("\n## Configuration\n\n")
                template.config.forEach { (key, value) ->
                    append("- `$key`: $value\n")
                }
            }
        }
    }

    private fun extractCommonSteps(allSteps: List<List<String>>): List<String> {
        if (allSteps.isEmpty()) return emptyList()
        
        // 简化的共同步骤提取
        val first = allSteps.first()
        return first.filter { step ->
            allSteps.drop(1).all { steps ->
                steps.any { it.containsSimilar(step) }
            }
        }.take(10)
    }

    private fun generateSkillName(tasks: List<TaskExperience>): String {
        val desc = tasks.first().description
        // 简单提取：取前 3 个词
        val words = desc.split(" ").filter { it.length > 3 }.take(3)
        return words.joinToString(" ").replaceFirstChar { it.uppercase() }
    }

    private fun extractTriggers(description: String): List<String> {
        // 简单提取：从描述中提取可能的触发词
        return description.split(" ")
            .filter { it.length > 4 }
            .take(3)
    }

    private fun applyImprovements(
        content: String,
        feedback: String,
        newSteps: List<String>,
        newTools: List<String>
    ): String {
        var result = content
        
        // 添加新步�?
        if (newSteps.isNotEmpty()) {
            val stepsIndex = result.indexOf("## Steps")
            if (stepsIndex >= 0) {
                val nextSection = result.indexOf("\n##", stepsIndex + 8)
                val insertPos = if (nextSection >= 0) nextSection else result.length
                val newStepsText = newSteps.joinToString("\n") { "- $it" }
                result = result.substring(0, insertPos) + "\n$newStepsText" + result.substring(insertPos)
            }
        }

        // 添加工具
        if (newTools.isNotEmpty()) {
            val toolsIndex = result.indexOf("## Tools")
            if (toolsIndex >= 0) {
                val nextSection = result.indexOf("\n##", toolsIndex + 8)
                val insertPos = if (nextSection >= 0) nextSection else result.length
                val newToolsText = newTools.joinToString("\n") { "- $it" }
                result = result.substring(0, insertPos) + "\n$newToolsText" + result.substring(insertPos)
            }
        }

        // 添加反馈注释
        result += "\n\n## Improvement Notes\n\n- $feedback\n"

        return result
    }

    private fun getSkillsDir(context: Context): File {
        return File(context.filesDir, "openclaw/workspace/$SKILLS_DIR").also {
            if (!it.exists()) it.mkdirs()
        }
    }

    private fun persistExperience(context: Context, experience: TaskExperience) {
        try {
            val logFile = File(context.filesDir, TASK_EXPERIENCE_LOG)
            val json = JSONObject().apply {
                put("taskId", experience.taskId)
                put("description", experience.description)
                put("toolsUsed", JSONArray(experience.toolsUsed))
                put("steps", JSONArray(experience.steps))
                put("success", experience.success)
                put("userFeedback", experience.userFeedback)
                put("timestamp", experience.timestamp)
                put("duration", experience.duration)
            }
            logFile.appendText(json.toString() + "\n")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist experience", e)
        }
    }

    private fun saveVersion(skillDir: File, version: SkillVersion) {
        try {
            val versionsFile = File(skillDir, "versions.json")
            val versions = if (versionsFile.exists()) {
                JSONArray(versionsFile.readText()).let { arr ->
                    List(arr.length()) { arr.getJSONObject(it) }.toMutableList()
                }
            } else {
                mutableListOf()
            }

            versions.add(JSONObject().apply {
                put("version", version.version)
                put("content", version.content)
                put("createdAt", version.createdAt)
                put("changeLog", version.changeLog)
            })

            versionsFile.writeText(JSONArray(versions).toString())
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save version", e)
        }
    }

    private fun loadVersions(skillDir: File): List<SkillVersion> {
        return try {
            val versionsFile = File(skillDir, "versions.json")
            if (!versionsFile.exists()) return emptyList()
            
            JSONArray(versionsFile.readText()).let { arr ->
                List(arr.length()) { i ->
                    val obj = arr.getJSONObject(i)
                    SkillVersion(
                        version = obj.getInt("version"),
                        content = obj.getString("content"),
                        createdAt = obj.getLong("createdAt"),
                        changeLog = obj.getString("changeLog")
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun logEvolution(context: Context, action: String, skillName: String, reason: String) {
        try {
            val logDir = File(context.filesDir, "openclaw/workspace/$SKILL_EVOLUTION_LOG")
            if (!logDir.exists()) logDir.mkdirs()

            val timestamp = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
            val logFile = File(logDir, "$timestamp.md")
            
            val entry = "- **$action** $skillName: $reason\n"
            logFile.appendText(entry)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to log evolution", e)
        }
    }

    data class SkillStats(
        val currentVersion: Int,
        val totalVersions: Int,
        val usageCount: Int,
        val lastModified: Long
    )
}

// 字符串相似度辅助函数
private fun String.containsSimilar(other: String): Boolean {
    if (this.equals(other, ignoreCase = true)) return true
    if (this.contains(other, ignoreCase = true)) return true
    if (other.contains(this, ignoreCase = true)) return true
    
    // 简单的词重叠检�?
    val thisWords = this.lowercase().split("\\s+".toRegex()).toSet()
    val otherWords = other.lowercase().split("\\s+".toRegex()).toSet()
    val overlap = thisWords.intersect(otherWords).size
    val minSize = minOf(thisWords.size, otherWords.size)
    return minSize > 0 && overlap.toFloat() / minSize > 0.5
}
