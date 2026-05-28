package ai.frankenai.nativeapp.util

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Trajectory 决策轨迹记录�?�?学习 Hermes 的决策过程记�?
 * 
 * 功能�?
 * 1. 记录 frankenAI 的完整决策过�?
 * 2. 工具调用链追�?
 * 3. 决策分支记录
 * 4. 决策复盘与分�?
 * 5. 决策模式学习
 */
object TrajectoryRecorder {
    private const val TAG = "TrajectoryRecorder"
    private const val TRAJECTORY_DIR = "trajectories"

    data class TrajectoryStep(
        val timestamp: Long,
        val stepType: String,
        val description: String,
        val details: Map<String, Any> = emptyMap(),
        val decision: String? = null,
        val alternatives: List<String> = emptyList(),
        val outcome: String? = null
    )

    data class Trajectory(
        val id: String,
        val sessionId: String,
        val userQuery: String,
        val steps: List<TrajectoryStep>,
        val startTime: Long,
        val endTime: Long,
        val success: Boolean,
        val finalOutcome: String
    )

    data class DecisionPattern(
        val pattern: String,
        val frequency: Int,
        val successRate: Double,
        val avgSteps: Double
    )

    // 当前活跃的轨�?
    private val activeTrajectories = mutableMapOf<String, MutableList<TrajectoryStep>>()

    /**
     * 开始记录新轨迹
     */
    fun startTrajectory(sessionId: String, userQuery: String) {
        activeTrajectories[sessionId] = mutableListOf(
            TrajectoryStep(
                timestamp = System.currentTimeMillis(),
                stepType = "start",
                description = "Started trajectory for query: $userQuery",
                details = mapOf("query" to userQuery)
            )
        )
        Log.d(TAG, "Started trajectory for session: $sessionId")
    }

    /**
     * 记录决策步骤
     */
    fun recordStep(
        sessionId: String,
        stepType: String,
        description: String,
        details: Map<String, Any> = emptyMap(),
        decision: String? = null,
        alternatives: List<String> = emptyList()
    ) {
        val steps = activeTrajectories[sessionId] ?: return
        
        steps.add(
            TrajectoryStep(
                timestamp = System.currentTimeMillis(),
                stepType = stepType,
                description = description,
                details = details,
                decision = decision,
                alternatives = alternatives
            )
        )
    }

    /**
     * 记录工具调用
     */
    fun recordToolCall(
        sessionId: String,
        toolName: String,
        args: Map<String, Any>,
        result: String,
        success: Boolean
    ) {
        recordStep(
            sessionId = sessionId,
            stepType = "tool_call",
            description = "Called tool: $toolName",
            details = mapOf(
                "tool" to toolName,
                "args" to args,
                "result" to result,
                "success" to success
            ),
            decision = if (success) "Tool succeeded" else "Tool failed, need alternative"
        )
    }

    /**
     * 记录决策分支
     */
    fun recordDecision(
        sessionId: String,
        description: String,
        chosenOption: String,
        alternatives: List<String>,
        reasoning: String
    ) {
        recordStep(
            sessionId = sessionId,
            stepType = "decision",
            description = description,
            details = mapOf(
                "chosen" to chosenOption,
                "reasoning" to reasoning
            ),
            decision = chosenOption,
            alternatives = alternatives
        )
    }

    /**
     * 结束轨迹并保�?
     */
    suspend fun endTrajectory(
        context: Context,
        sessionId: String,
        userQuery: String,
        success: Boolean,
        finalOutcome: String
    ): Trajectory? {
        val steps = activeTrajectories.remove(sessionId) ?: return null
        
        val trajectory = Trajectory(
            id = generateTrajectoryId(),
            sessionId = sessionId,
            userQuery = userQuery,
            steps = steps,
            startTime = steps.first().timestamp,
            endTime = System.currentTimeMillis(),
            success = success,
            finalOutcome = finalOutcome
        )

        saveTrajectory(context, trajectory)
        Log.d(TAG, "Ended trajectory: ${trajectory.id} (success=$success)")
        
        return trajectory
    }

    /**
     * 获取轨迹统计
     */
    suspend fun getTrajectoryStats(context: Context): TrajectoryStats {
        return withContext(Dispatchers.IO) {
            val trajectories = loadAllTrajectories(context)
            
            TrajectoryStats(
                totalTrajectories = trajectories.size,
                successRate = if (trajectories.isNotEmpty()) {
                    trajectories.count { it.success }.toDouble() / trajectories.size
                } else {
                    0.0
                },
                avgSteps = if (trajectories.isNotEmpty()) {
                    trajectories.map { it.steps.size }.average()
                } else {
                    0.0
                },
                avgDuration = if (trajectories.isNotEmpty()) {
                    trajectories.map { it.endTime - it.startTime }.average()
                } else {
                    0.0
                },
                topPatterns = extractDecisionPatterns(trajectories)
            )
        }
    }

    /**
     * 获取最近轨�?
     */
    suspend fun getRecentTrajectories(context: Context, limit: Int = 10): List<Trajectory> {
        return withContext(Dispatchers.IO) {
            loadAllTrajectories(context)
                .sortedByDescending { it.endTime }
                .take(limit)
        }
    }

    /**
     * 按查询搜索轨�?
     */
    suspend fun searchTrajectories(context: Context, query: String): List<Trajectory> {
        return withContext(Dispatchers.IO) {
            loadAllTrajectories(context).filter { trajectory ->
                trajectory.userQuery.contains(query, ignoreCase = true) ||
                trajectory.steps.any { it.description.contains(query, ignoreCase = true) }
            }
        }
    }

    /**
     * 复盘指定轨迹
     */
    fun replayTrajectory(trajectory: Trajectory): String {
        return buildString {
            append("📋 Trajectory Replay: ${trajectory.id}\n")
            append("Query: ${trajectory.userQuery}\n")
            append("Duration: ${trajectory.endTime - trajectory.startTime}ms\n")
            append("Success: ${trajectory.success}\n\n")

            trajectory.steps.forEachIndexed { index, step ->
                append("${index + 1}. [${step.stepType}] ${step.description}\n")
                if (step.decision != null) {
                    append("   Decision: ${step.decision}\n")
                }
                if (step.alternatives.isNotEmpty()) {
                    append("   Alternatives: ${step.alternatives.joinToString(", ")}\n")
                }
                append("\n")
            }

            append("Outcome: ${trajectory.finalOutcome}\n")
        }
    }

    // ========== 私有方法 ==========

    private fun saveTrajectory(context: Context, trajectory: Trajectory) {
        try {
            val trajectoryDir = File(context.filesDir, TRAJECTORY_DIR)
            if (!trajectoryDir.exists()) trajectoryDir.mkdirs()

            val dateStr = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date(trajectory.startTime))
            val trajectoryFile = File(trajectoryDir, "${dateStr}_${trajectory.id}.json")

            val json = JSONObject().apply {
                put("id", trajectory.id)
                put("sessionId", trajectory.sessionId)
                put("userQuery", trajectory.userQuery)
                put("startTime", trajectory.startTime)
                put("endTime", trajectory.endTime)
                put("success", trajectory.success)
                put("finalOutcome", trajectory.finalOutcome)

                val stepsArray = org.json.JSONArray()
                trajectory.steps.forEach { step ->
                    stepsArray.put(JSONObject().apply {
                        put("timestamp", step.timestamp)
                        put("stepType", step.stepType)
                        put("description", step.description)
                        put("decision", step.decision)
                        put("alternatives", org.json.JSONArray(step.alternatives))
                    })
                }
                put("steps", stepsArray)
            }

            trajectoryFile.writeText(json.toString(2))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save trajectory", e)
        }
    }

    private fun loadAllTrajectories(context: Context): List<Trajectory> {
        return try {
            val trajectoryDir = File(context.filesDir, TRAJECTORY_DIR)
            if (!trajectoryDir.exists()) return emptyList()

            trajectoryDir.listFiles { f -> f.name.endsWith(".json") }?.mapNotNull { file ->
                try {
                    val json = JSONObject(file.readText())
                    val stepsArray = json.getJSONArray("steps")
                    val steps = List(stepsArray.length()) { i ->
                        val stepJson = stepsArray.getJSONObject(i)
                        TrajectoryStep(
                            timestamp = stepJson.getLong("timestamp"),
                            stepType = stepJson.getString("stepType"),
                            description = stepJson.getString("description"),
                            decision = if (stepJson.has("decision")) stepJson.getString("decision") else null,
                            alternatives = if (stepJson.has("alternatives")) {
                                val arr = stepJson.getJSONArray("alternatives")
                                List(arr.length()) { j -> arr.getString(j) }
                            } else {
                                emptyList()
                            }
                        )
                    }

                    Trajectory(
                        id = json.getString("id"),
                        sessionId = json.getString("sessionId"),
                        userQuery = json.getString("userQuery"),
                        steps = steps,
                        startTime = json.getLong("startTime"),
                        endTime = json.getLong("endTime"),
                        success = json.getBoolean("success"),
                        finalOutcome = json.getString("finalOutcome")
                    )
                } catch (e: Exception) {
                    null
                }
            } ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun extractDecisionPatterns(trajectories: List<Trajectory>): List<DecisionPattern> {
        val patterns = mutableMapOf<String, MutableList<Boolean>>()

        trajectories.forEach { trajectory ->
            trajectory.steps.filter { it.stepType == "decision" }.forEach { step ->
                val pattern = step.decision ?: "unknown"
                patterns.getOrPut(pattern) { mutableListOf() }.add(trajectory.success)
            }
        }

        return patterns.map { (pattern, outcomes) ->
            DecisionPattern(
                pattern = pattern,
                frequency = outcomes.size,
                successRate = outcomes.count { it }.toDouble() / outcomes.size,
                avgSteps = trajectories.filter { t ->
                    t.steps.any { it.decision == pattern }
                }.map { it.steps.size }.average()
            )
        }.sortedByDescending { it.frequency }.take(10)
    }

    private fun generateTrajectoryId(): String {
        return System.currentTimeMillis().toString(36) + 
               (1000..9999).random().toString(36)
    }

    data class TrajectoryStats(
        val totalTrajectories: Int,
        val successRate: Double,
        val avgSteps: Double,
        val avgDuration: Double,
        val topPatterns: List<DecisionPattern>
    )
}
