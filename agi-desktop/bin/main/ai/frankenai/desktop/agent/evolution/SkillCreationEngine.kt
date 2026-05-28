package ai.frankenai.desktop.agent.evolution

import ai.frankenai.desktop.agent.skills.frankenAISkillManager
import ai.frankenai.desktop.util.RuntimeLogger
import java.io.File

class SkillCreationEngine(
    private val workspaceDir: File,
    private val skillManager: frankenAISkillManager
) {
    private val creationDir = File(workspaceDir, "evolution/skill_creation").also { it.mkdirs() }

    fun createSkillFromExperience(
        name: String,
        description: String,
        pattern: String,
        solution: String
    ): Boolean {
        try {
            val skillId = name.lowercase().replace(" ", "_").replace(Regex("[^a-z0-9_]"), "")
            val skillContent = buildString {
                appendLine("# $name")
                appendLine()
                appendLine("## Description")
                appendLine(description)
                appendLine()
                appendLine("## Pattern")
                appendLine("When encountering: $pattern")
                appendLine()
                appendLine("## Solution")
                appendLine(solution)
                appendLine()
                appendLine("## Auto-generated")
                appendLine("This skill was automatically created by the Self-Evolution Engine.")
            }

            val success = skillManager.createSkillFromTemplate(name, description, skillContent)
            if (success) {
                RuntimeLogger.i(TAG, "Auto-created skill: $skillId")
                val logEntry = """{"timestamp":${System.currentTimeMillis()},"skill_id":"$skillId","name":"$name","auto_created":true}"""
                File(creationDir, "creation_log.jsonl").appendText("$logEntry\n")
            }
            return success
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to create skill: ${e.message}")
            return false
        }
    }

    fun getAutoCreatedSkills(): List<String> {
        val logFile = File(creationDir, "creation_log.jsonl")
        if (!logFile.exists()) return emptyList()
        return logFile.readLines().mapNotNull { line ->
            Regex("""\"skill_id\"\s*:\s*\"([^\"]+)\"""").find(line)?.groupValues?.get(1)
        }
    }

    companion object {
        private const val TAG = "SkillCreation"
    }
}
