package ai.frankenai.desktop.agent.scheduler

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class CronTask(
    val id: String = "cron_${UUID.randomUUID().toString().take(8)}",
    val name: String,
    val description: String = "",
    val schedule: CronSchedule,
    val action: CronAction,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    var lastRunAt: Long = 0,
    var nextRunAt: Long = 0,
    var runCount: Int = 0,
    var lastResult: String = ""
)

@Serializable
data class CronSchedule(
    val type: ScheduleType = ScheduleType.INTERVAL,
    val intervalMinutes: Long = 60,
    val hour: Int = 9,
    val minute: Int = 0,
    val daysOfWeek: List<Int> = listOf(1, 2, 3, 4, 5),
    val cronExpression: String = ""
)

enum class ScheduleType {
    INTERVAL,
    DAILY,
    WEEKLY,
    CRON_EXPRESSION
}

@Serializable
data class CronAction(
    val type: ActionType = ActionType.PROMPT,
    val prompt: String = "",
    val command: String = "",
    val skillId: String = ""
)

enum class ActionType {
    PROMPT,
    COMMAND,
    SKILL
}

class CronScheduler(private val schedulerDir: File) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val tasks = ConcurrentHashMap<String, CronTask>()
    private var schedulerScope: CoroutineScope? = null
    private var isRunning = false
    private var onTaskTrigger: ((CronTask) -> Unit)? = null

    init {
        schedulerDir.mkdirs()
        loadTasks()
    }

    fun setOnTaskTrigger(listener: (CronTask) -> Unit) {
        onTaskTrigger = listener
    }

    fun start() {
        if (isRunning) return
        isRunning = true
        schedulerScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        schedulerScope?.launch {
            RuntimeLogger.i(TAG, "Cron scheduler started")
            while (isActive) {
                checkAndRunTasks()
                delay(30_000)
            }
        }
        RuntimeLogger.i(TAG, "Cron scheduler started")
    }

    fun stop() {
        isRunning = false
        schedulerScope?.cancel()
        schedulerScope = null
        RuntimeLogger.i(TAG, "Cron scheduler stopped")
    }

    fun addTask(task: CronTask): CronTask {
        val updated = task.copy(nextRunAt = calculateNextRun(task.schedule))
        tasks[updated.id] = updated
        saveTask(updated)
        RuntimeLogger.i(TAG, "Added cron task: ${updated.name} (next: ${updated.nextRunAt})")
        return updated
    }

    fun removeTask(taskId: String): Boolean {
        val removed = tasks.remove(taskId) ?: return false
        val file = File(schedulerDir, "${taskId}.json")
        if (file.exists()) file.delete()
        RuntimeLogger.i(TAG, "Removed cron task: $taskId")
        return true
    }

    fun enableTask(taskId: String) {
        tasks[taskId]?.let {
            val updated = it.copy(enabled = true, nextRunAt = calculateNextRun(it.schedule))
            tasks[taskId] = updated
            saveTask(updated)
        }
    }

    fun disableTask(taskId: String) {
        tasks[taskId]?.let {
            val updated = it.copy(enabled = false)
            tasks[taskId] = updated
            saveTask(updated)
        }
    }

    fun getTasks(): List<CronTask> = tasks.values.toList().sortedBy { it.nextRunAt }

    fun getTask(taskId: String): CronTask? = tasks[taskId]

    fun getEnabledTasks(): List<CronTask> = tasks.values.filter { it.enabled }

    private suspend fun checkAndRunTasks() {
        val now = System.currentTimeMillis()
        for (task in tasks.values.filter { it.enabled }) {
            if (task.nextRunAt <= now && task.nextRunAt > 0) {
                runTask(task)
                val updated = task.copy(
                    lastRunAt = now,
                    nextRunAt = calculateNextRun(task.schedule),
                    runCount = task.runCount + 1
                )
                tasks[task.id] = updated
                saveTask(updated)
            }
        }
    }

    private fun runTask(task: CronTask) {
        RuntimeLogger.i(TAG, "Running cron task: ${task.name}")
        try {
            onTaskTrigger?.invoke(task)
            val updated = task.copy(lastResult = "Triggered at ${System.currentTimeMillis()}")
            tasks[task.id] = updated
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Cron task failed: ${task.name} - ${e.message}")
            val updated = task.copy(lastResult = "Error: ${e.message}")
            tasks[task.id] = updated
        }
    }

    private fun calculateNextRun(schedule: CronSchedule): Long {
        val now = LocalDateTime.now()
        return when (schedule.type) {
            ScheduleType.INTERVAL -> {
                System.currentTimeMillis() + schedule.intervalMinutes * 60_000
            }
            ScheduleType.DAILY -> {
                val next = now.with(LocalTime.of(schedule.hour, schedule.minute))
                if (next.isBefore(now)) next.plusDays(1) else next
                next.atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            }
            ScheduleType.WEEKLY -> {
                val nextDay = schedule.daysOfWeek.minByOrNull { dayNum ->
                    val dayOfWeek = DayOfWeek.of(dayNum)
                    var candidate = now.with(dayOfWeek).with(LocalTime.of(schedule.hour, schedule.minute))
                    if (candidate.isBefore(now)) candidate = candidate.plusWeeks(1)
                    java.time.Duration.between(now, candidate).toMinutes()
                } ?: 1
                now.with(DayOfWeek.of(nextDay)).with(LocalTime.of(schedule.hour, schedule.minute))
                    .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            }
            ScheduleType.CRON_EXPRESSION -> {
                System.currentTimeMillis() + 60_000
            }
        }
    }

    private fun saveTask(task: CronTask) {
        try {
            val file = File(schedulerDir, "${task.id}.json")
            file.writeText(json.encodeToString(CronTask.serializer(), task))
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to save task: ${e.message}")
        }
    }

    private fun loadTasks() {
        val files = schedulerDir.listFiles { f -> f.name.endsWith(".json") } ?: return
        for (file in files) {
            try {
                val task = json.decodeFromString(CronTask.serializer(), file.readText())
                tasks[task.id] = task.copy(nextRunAt = calculateNextRun(task.schedule))
            } catch (e: Exception) {
                RuntimeLogger.w(TAG, "Failed to load task: ${file.name}")
            }
        }
        RuntimeLogger.i(TAG, "Loaded ${tasks.size} cron tasks")
    }

    fun isRunning(): Boolean = isRunning

    companion object {
        private const val TAG = "CronScheduler"
    }
}
