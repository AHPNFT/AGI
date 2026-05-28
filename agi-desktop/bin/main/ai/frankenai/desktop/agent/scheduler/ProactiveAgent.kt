package ai.frankenai.desktop.agent.scheduler

import ai.frankenai.desktop.agent.memory.MemoryManager
import ai.frankenai.desktop.util.RuntimeLogger
import kotlinx.coroutines.*
import java.io.File

class ProactiveAgent(
    private val schedulerDir: File,
    private val memoryManager: MemoryManager
) {
    private val cronScheduler = CronScheduler(schedulerDir)
    private var agentScope: CoroutineScope? = null
    private var isRunning = false
    private var onProactiveMessage: ((String) -> Unit)? = null

    fun setOnProactiveMessage(listener: (String) -> Unit) {
        onProactiveMessage = listener
    }

    fun start() {
        if (isRunning) return
        isRunning = true

        cronScheduler.setOnTaskTrigger { task ->
            handleProactiveTask(task)
        }
        cronScheduler.start()

        agentScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        agentScope?.launch {
            RuntimeLogger.i(TAG, "Proactive agent started")
            while (isActive) {
                checkProactiveConditions()
                delay(300_000)
            }
        }

        RuntimeLogger.i(TAG, "Proactive agent started")
    }

    fun stop() {
        isRunning = false
        cronScheduler.stop()
        agentScope?.cancel()
        agentScope = null
        RuntimeLogger.i(TAG, "Proactive agent stopped")
    }

    private suspend fun checkProactiveConditions() {
        try {
            val hour = java.time.LocalTime.now().hour
            if (hour in 22..23 || hour in 0..7) return

            val memories = memoryManager.recall("reminder", limit = 3)
            for (memory in memories) {
                if (memory.tags.contains("reminder") && memory.importance >= 7) {
                    onProactiveMessage?.invoke("Reminder: ${memory.content}")
                }
            }
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Proactive check failed: ${e.message}")
        }
    }

    private fun handleProactiveTask(task: CronTask) {
        when (task.action.type) {
            ActionType.PROMPT -> {
                onProactiveMessage?.invoke(task.action.prompt)
            }
            ActionType.COMMAND -> {
                try {
                    val process = ProcessBuilder("sh", "-c", task.action.command)
                        .redirectErrorStream(true)
                        .start()
                    val output = process.inputStream.bufferedReader().readText()
                    process.waitFor()
                    RuntimeLogger.i(TAG, "Cron command output: ${output.take(200)}")
                } catch (e: Exception) {
                    RuntimeLogger.e(TAG, "Cron command failed: ${e.message}")
                }
            }
            ActionType.SKILL -> {
                RuntimeLogger.i(TAG, "Cron skill trigger: ${task.action.skillId}")
            }
        }
    }

    fun addReminder(name: String, prompt: String, intervalMinutes: Long): CronTask {
        val task = CronTask(
            name = name,
            schedule = CronSchedule(type = ScheduleType.INTERVAL, intervalMinutes = intervalMinutes),
            action = CronAction(type = ActionType.PROMPT, prompt = prompt)
        )
        return cronScheduler.addTask(task)
    }

    fun addDailyTask(name: String, prompt: String, hour: Int, minute: Int = 0): CronTask {
        val task = CronTask(
            name = name,
            schedule = CronSchedule(type = ScheduleType.DAILY, hour = hour, minute = minute),
            action = CronAction(type = ActionType.PROMPT, prompt = prompt)
        )
        return cronScheduler.addTask(task)
    }

    fun getScheduledTasks(): List<CronTask> = cronScheduler.getTasks()

    fun removeTask(taskId: String): Boolean = cronScheduler.removeTask(taskId)

    fun isRunning(): Boolean = isRunning

    companion object {
        private const val TAG = "ProactiveAgent"
    }
}
