package ai.frankenai.desktop.agent.evolution

import ai.frankenai.desktop.agent.memory.MemoryManager
import ai.frankenai.desktop.agent.skills.frankenAISkillManager
import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class SelfEvolutionEngine(
    private val workspaceDir: File,
    private val skillManager: frankenAISkillManager,
    private val memoryManager: MemoryManager
) {
    private val evolutionDir = File(workspaceDir, "evolution").also { it.mkdirs() }
    private val experienceLog = File(evolutionDir, "experiences.jsonl")

    data class Experience(
        val timestamp: Long,
        val type: String,
        val input: String,
        val output: String,
        val success: Boolean,
        val toolUsed: String?,
        val duration: Long
    )

    fun recordExperience(experience: Experience) {
        try {
            val line = buildString {
                append("{")
                append("\"timestamp\":${experience.timestamp},")
                append("\"type\":\"${experience.type}\",")
                append("\"input\":\"${escapeJson(experience.input.take(500))}\",")
                append("\"output\":\"${escapeJson(experience.output.take(500))}\",")
                append("\"success\":${experience.success},")
                append("\"toolUsed\":\"${experience.toolUsed ?: ""}\",")
                append("\"duration\":${experience.duration}")
                append("}")
            }
            experienceLog.appendText("$line\n")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to record experience: ${e.message}")
        }
    }

    suspend fun analyzeAndEvolve(): EvolutionResult = withContext(Dispatchers.IO) {
        try {
            if (!experienceLog.exists()) return@withContext EvolutionResult("No experiences to analyze", false)

            val lines = experienceLog.readLines().takeLast(100)
            if (lines.isEmpty()) return@withContext EvolutionResult("No recent experiences", false)

            var successCount = 0
            var failureCount = 0
            val toolUsage = mutableMapOf<String, Int>()
            val failurePatterns = mutableListOf<String>()

            for (line in lines) {
                try {
                    val successMatch = Regex("""\"success\"\s*:\s*(true|false)""").find(line)?.groupValues?.get(1)
                    if (successMatch == "true") successCount++ else failureCount++
                    val toolMatch = Regex("""\"toolUsed\"\s*:\s*\"([^\"]+)\"""").find(line)?.groupValues?.get(1)
                    if (toolMatch != null && toolMatch.isNotEmpty()) {
                        toolUsage[toolMatch] = (toolUsage[toolMatch] ?: 0) + 1
                    }
                    if (successMatch == "false") {
                        val inputMatch = Regex("""\"input\"\s*:\s*\"([^\"]+)\"""").find(line)?.groupValues?.get(1)
                        if (inputMatch != null) failurePatterns.add(inputMatch.take(100))
                    }
                } catch (_: Exception) {}
            }

            val totalOps = successCount + failureCount
            val successRate = if (totalOps > 0) successCount * 100 / totalOps else 0

            RuntimeLogger.i(TAG, "Evolution analysis: $successRate% success rate, ${toolUsage.size} tools used")

            val insights = mutableListOf<String>()
            if (successRate < 50 && totalOps > 10) {
                insights.add("Low success rate detected ($successRate%). Consider adjusting strategies.")
            }
            val mostUsedTool = toolUsage.maxByOrNull { it.value }
            if (mostUsedTool != null) {
                insights.add("Most used tool: ${mostUsedTool.key} (${mostUsedTool.value} times)")
            }

            if (failurePatterns.size >= 3) {
                val commonPattern = failurePatterns.groupBy { it }.maxByOrNull { it.value.size }?.key
                if (commonPattern != null) {
                    insights.add("Common failure pattern: $commonPattern")
                    memoryManager.save(
                        content = "Failure pattern detected: $commonPattern (occurred ${failurePatterns.size} times)",
                        category = "evolution",
                        tags = listOf("failure_pattern", "auto_detected"),
                        importance = 6
                    )
                }
            }

            EvolutionResult(
                message = insights.joinToString("; ").ifEmpty { "System is performing well ($successRate% success)" },
                evolved = insights.isNotEmpty()
            )
        } catch (e: Exception) {
            EvolutionResult("Evolution analysis failed: ${e.message}", false)
        }
    }

    data class EvolutionResult(
        val message: String,
        val evolved: Boolean
    )

    private fun escapeJson(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")

    companion object {
        private const val TAG = "SelfEvolution"
    }
}
