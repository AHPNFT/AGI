package ai.frankenai.desktop.agent.gateway

import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

@Serializable
data class CronTask(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val expression: String,
    val command: String,
    val enabled: Boolean = true,
    val lastRun: Long = 0,
    val nextRun: Long = 0,
    val runCount: Int = 0
)

object CronScheduler {
    private const val TAG = "CronScheduler"
    private val json = Json { ignoreUnknownKeys = true }
    private val tasks = ConcurrentHashMap<String, CronTask>()
    private val scheduledFutures = ConcurrentHashMap<String, ScheduledFuture<*>>()
    private val scheduler = Executors.newScheduledThreadPool(4)
    private var commandHandler: ((String) -> String)? = null

    fun setCommandHandler(handler: (String) -> String) {
        commandHandler = handler
    }

    fun addTask(task: CronTask): CronTask {
        tasks[task.id] = task
        scheduleTask(task)
        RuntimeLogger.i(TAG, "Cron task added: ${task.name}")
        return task
    }

    fun removeTask(id: String) {
        scheduledFutures[id]?.cancel(false)
        scheduledFutures.remove(id)
        tasks.remove(id)
        RuntimeLogger.i(TAG, "Cron task removed: $id")
    }

    fun getTasks(): List<CronTask> = tasks.values.toList()

    fun getTask(id: String): CronTask? = tasks[id]

    private fun scheduleTask(task: CronTask) {
        scheduledFutures[task.id]?.cancel(false)
        if (!task.enabled) return

        val intervalMs = parseInterval(task.expression)
        if (intervalMs > 0) {
            val future = scheduler.scheduleAtFixedRate({
                try {
                    val result = commandHandler?.invoke(task.command) ?: "No handler"
                    val updated = task.copy(lastRun = System.currentTimeMillis(), runCount = task.runCount + 1)
                    tasks[task.id] = updated
                    RuntimeLogger.i(TAG, "Cron executed: ${task.name} -> ${result.take(100)}")
                } catch (e: Exception) {
                    RuntimeLogger.e(TAG, "Cron error: ${task.name} - ${e.message}")
                }
            }, intervalMs, intervalMs, TimeUnit.MILLISECONDS)
            scheduledFutures[task.id] = future
        }
    }

    private fun parseInterval(expression: String): Long {
        val parts = expression.trim().lowercase()
        return when {
            parts.startsWith("every ") -> {
                val value = parts.removePrefix("every ").trim()
                parseDuration(value)
            }
            parts.matches(Regex("\\d+[smhd]")) -> parseDuration(parts)
            parts == "hourly" -> 3600000L
            parts == "daily" -> 86400000L
            parts == "weekly" -> 604800000L
            parts == "monthly" -> 2592000000L
            else -> {
                val num = parts.toLongOrNull()
                if (num != null && num > 0) num * 1000 else 0L
            }
        }
    }

    private fun parseDuration(value: String): Long {
        val regex = Regex("(\\d+)([smhd])")
        val match = regex.find(value)
        return if (match != null) {
            val num = match.groupValues[1].toLong()
            when (match.groupValues[2]) {
                "s" -> num * 1000
                "m" -> num * 60000
                "h" -> num * 3600000
                "d" -> num * 86400000
                else -> 0L
            }
        } else {
            value.toLongOrNull()?.times(1000) ?: 0L
        }
    }

    fun shutdown() {
        scheduler.shutdown()
        scheduledFutures.values.forEach { it.cancel(false) }
    }
}
