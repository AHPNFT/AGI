package ai.frankenai.nativeapp.agent.evolution

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class TaskRecord(
    val id: String,
    val description: String,
    val startTime: Long,
    val endTime: Long? = null,
    val status: TaskStatus = TaskStatus.IN_PROGRESS,
    val steps: List<TaskStep> = emptyList(),
    val result: String? = null,
    val selfEvaluation: String? = null
)

@Serializable
enum class TaskStatus {
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    PARTIAL
}

@Serializable
data class TaskStep(
    val description: String,
    val status: StepStatus = StepStatus.PENDING,
    val result: String? = null
)

@Serializable
enum class StepStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    FAILED
}

@Serializable
data class ReviewReport(
    val taskId: String,
    val taskDescription: String,
    val overallStatus: TaskStatus,
    val completedSteps: Int,
    val totalSteps: Int,
    val completionRate: Float,
    val issues: List<String>,
    val suggestions: List<String>,
    val selfEvaluation: String?
)

object TaskReviewEngine {
    private const val TAG = "TaskReview"
    private const val TASKS_DIR = "agi_tasks"

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun createTask(context: Context, id: String, description: String, steps: List<String>): TaskRecord {
        return withContext(Dispatchers.IO) {
            val taskDir = getTaskDir(context)
            val taskFile = File(taskDir, "$id.json")

            val task = TaskRecord(
                id = id,
                description = description,
                startTime = System.currentTimeMillis(),
                steps = steps.map { TaskStep(it, StepStatus.PENDING) }
            )

            taskFile.writeText(json.encodeToString(TaskRecord.serializer(), task))
            Log.d(TAG, "Task created: $id")
            task
        }
    }

    suspend fun updateStep(context: Context, taskId: String, stepIndex: Int, status: StepStatus, result: String? = null): TaskRecord {
        return withContext(Dispatchers.IO) {
            val task = loadTask(context, taskId) ?: throw IllegalStateException("Task not found: $taskId")

            val updatedSteps = task.steps.toMutableList()
            if (stepIndex < updatedSteps.size) {
                updatedSteps[stepIndex] = updatedSteps[stepIndex].copy(status = status, result = result)
            }

            val updatedTask = task.copy(steps = updatedSteps)
            saveTask(context, updatedTask)
            Log.d(TAG, "Step $stepIndex updated for task: $taskId")
            updatedTask
        }
    }

    suspend fun completeTask(context: Context, taskId: String, result: String, evaluation: String? = null): TaskRecord {
        return withContext(Dispatchers.IO) {
            val task = loadTask(context, taskId) ?: throw IllegalStateException("Task not found: $taskId")

            val completedTask = task.copy(
                endTime = System.currentTimeMillis(),
                status = TaskStatus.COMPLETED,
                result = result,
                selfEvaluation = evaluation
            )

            saveTask(context, completedTask)
            Log.d(TAG, "Task completed: $taskId")
            completedTask
        }
    }

    suspend fun failTask(context: Context, taskId: String, reason: String): TaskRecord {
        return withContext(Dispatchers.IO) {
            val task = loadTask(context, taskId) ?: throw IllegalStateException("Task not found: $taskId")

            val failedTask = task.copy(
                endTime = System.currentTimeMillis(),
                status = TaskStatus.FAILED,
                result = reason
            )

            saveTask(context, failedTask)
            Log.d(TAG, "Task failed: $taskId - $reason")
            failedTask
        }
    }

    suspend fun reviewTask(context: Context, taskId: String): ReviewReport {
        return withContext(Dispatchers.IO) {
            val task = loadTask(context, taskId) ?: throw IllegalStateException("Task not found: $taskId")

            val completedSteps = task.steps.count { it.status == StepStatus.COMPLETED }
            val totalSteps = task.steps.size
            val completionRate = if (totalSteps > 0) completedSteps.toFloat() / totalSteps else 0f

            val issues = mutableListOf<String>()
            val suggestions = mutableListOf<String>()

            task.steps.forEachIndexed { index, step ->
                when (step.status) {
                    StepStatus.FAILED -> issues.add("Step ${index + 1} failed: ${step.description}")
                    StepStatus.PENDING -> issues.add("Step ${index + 1} not started: ${step.description}")
                    else -> {}
                }
            }

            if (completionRate < 1.0f) {
                suggestions.add("Complete remaining steps to finish the task")
            }

            if (task.status == TaskStatus.FAILED) {
                suggestions.add("Analyze failure reason and retry with fixes")
            }

            ReviewReport(
                taskId = task.id,
                taskDescription = task.description,
                overallStatus = task.status,
                completedSteps = completedSteps,
                totalSteps = totalSteps,
                completionRate = completionRate,
                issues = issues,
                suggestions = suggestions,
                selfEvaluation = task.selfEvaluation
            )
        }
    }

    suspend fun listActiveTasks(context: Context): List<TaskRecord> {
        return withContext(Dispatchers.IO) {
            val taskDir = getTaskDir(context)
            if (!taskDir.exists()) return@withContext emptyList()

            taskDir.listFiles { file -> file.extension == "json" }
                ?.mapNotNull { file ->
                    try {
                        json.decodeFromString(TaskRecord.serializer(), file.readText())
                    } catch (e: Exception) {
                        Log.e(TAG, "Failed to load task: ${file.name}", e)
                        null
                    }
                }
                ?.filter { it.status == TaskStatus.IN_PROGRESS }
                ?: emptyList()
        }
    }

    suspend fun generateSelfReview(context: Context): String {
        return withContext(Dispatchers.IO) {
            val activeTasks = listActiveTasks(context)
            val taskDir = getTaskDir(context)

            if (!taskDir.exists() || taskDir.listFiles().isNullOrEmpty()) {
                return@withContext "No tasks found. System is idle."
            }

            val allTasks = taskDir.listFiles { file -> file.extension == "json" }
                ?.mapNotNull { file ->
                    try {
                        json.decodeFromString(TaskRecord.serializer(), file.readText())
                    } catch (e: Exception) {
                        null
                    }
                } ?: emptyList()

            val completedCount = allTasks.count { it.status == TaskStatus.COMPLETED }
            val failedCount = allTasks.count { it.status == TaskStatus.FAILED }
            val inProgressCount = allTasks.count { it.status == TaskStatus.IN_PROGRESS }

            val report = StringBuilder()
            report.appendLine("=== Self Review Report ===")
            report.appendLine("Total Tasks: ${allTasks.size}")
            report.appendLine("Completed: $completedCount")
            report.appendLine("Failed: $failedCount")
            report.appendLine("In Progress: $inProgressCount")
            report.appendLine()

            if (activeTasks.isNotEmpty()) {
                report.appendLine("=== Active Tasks ===")
                activeTasks.forEach { task ->
                    val completedSteps = task.steps.count { it.status == StepStatus.COMPLETED }
                    report.appendLine("- ${task.description} ($completedSteps/${task.steps.size} steps)")
                }
                report.appendLine()
            }

            if (failedCount > 0) {
                report.appendLine("=== Failed Tasks ===")
                allTasks.filter { it.status == TaskStatus.FAILED }.forEach { task ->
                    report.appendLine("- ${task.description}: ${task.result}")
                }
                report.appendLine()
            }

            report.appendLine("=== Suggestions ===")
            if (inProgressCount > 0) {
                report.appendLine("- Continue working on $inProgressCount active task(s)")
            }
            if (failedCount > 0) {
                report.appendLine("- Review and retry $failedCount failed task(s)")
            }
            if (completedCount > 0 && failedCount == 0 && inProgressCount == 0) {
                report.appendLine("- All tasks completed. Ready for new tasks.")
            }

            report.toString()
        }
    }

    private fun getTaskDir(context: Context): File {
        val dir = File(context.filesDir, TASKS_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun loadTask(context: Context, taskId: String): TaskRecord? {
        val taskFile = File(getTaskDir(context), "$taskId.json")
        return if (taskFile.exists()) {
            json.decodeFromString(TaskRecord.serializer(), taskFile.readText())
        } else {
            null
        }
    }

    private fun saveTask(context: Context, task: TaskRecord) {
        val taskFile = File(getTaskDir(context), "${task.id}.json")
        taskFile.writeText(json.encodeToString(TaskRecord.serializer(), task))
    }
}
