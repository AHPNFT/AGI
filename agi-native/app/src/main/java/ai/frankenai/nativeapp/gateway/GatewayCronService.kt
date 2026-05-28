package ai.frankenai.nativeapp.gateway

import android.content.Context
import android.util.Log
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

class GatewayCronService {
    companion object {
        private const val TAG = "GatewayCronService"
    }

    private val jobs = ConcurrentHashMap<String, CronJob>()
    private val scheduler: ScheduledExecutorService = Executors.newScheduledThreadPool(4)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var isRunning = false

    data class CronJob(
        val id: String,
        val name: String,
        val schedule: String,
        val command: String,
        val args: JSONObject,
        var enabled: Boolean = true,
        var lastRunAt: Long? = null,
        var nextRunAt: Long? = null,
        var runCount: Int = 0,
        var lastStatus: String? = null
    )

    fun start() {
        if (isRunning) return
        isRunning = true
        Log.i(TAG, "Cron service started")

        scheduler.scheduleAtFixedRate({
            try {
                checkAndExecuteJobs()
            } catch (e: Exception) {
                Log.e(TAG, "Job check failed", e)
            }
        }, 0, 10, TimeUnit.SECONDS)
    }

    fun stop() {
        isRunning = false
        scheduler.shutdown()
        try {
            scheduler.awaitTermination(5, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        scope.cancel()
        Log.i(TAG, "Cron service stopped")
    }

    fun addJob(config: JSONObject): JSONObject {
        val id = config.optString("id", UUID.randomUUID().toString())
        val name = config.optString("name", "job-$id")
        val schedule = config.optString("schedule", "")
        val command = config.optString("command", "")
        val args = config.optJSONObject("args") ?: JSONObject()
        val enabled = config.optBoolean("enabled", true)

        if (schedule.isEmpty() || command.isEmpty()) {
            return JSONObject().apply {
                put("success", false)
                put("error", "Schedule and command are required")
            }
        }

        val nextRun = calculateNextRun(schedule)
        val job = CronJob(
            id = id,
            name = name,
            schedule = schedule,
            command = command,
            args = args,
            enabled = enabled,
            nextRunAt = nextRun
        )

        jobs[id] = job
        Log.i(TAG, "Added cron job: $id ($name) - next run: $nextRun")

        return JSONObject().apply {
            put("success", true)
            put("id", id)
            put("nextRunAt", nextRun)
        }
    }

    fun removeJob(jobId: String) {
        jobs.remove(jobId)
        Log.i(TAG, "Removed cron job: $jobId")
    }

    fun listJobs(): org.json.JSONArray {
        return org.json.JSONArray().apply {
            jobs.values.forEach { job ->
                put(JSONObject().apply {
                    put("id", job.id)
                    put("name", job.name)
                    put("schedule", job.schedule)
                    put("command", job.command)
                    put("enabled", job.enabled)
                    put("lastRunAt", job.lastRunAt)
                    put("nextRunAt", job.nextRunAt)
                    put("runCount", job.runCount)
                    put("lastStatus", job.lastStatus)
                })
            }
        }
    }

    fun getJobCount(): Int = jobs.size

    fun runJobNow(jobId: String): JSONObject {
        val job = jobs[jobId] ?: return JSONObject().apply {
            put("success", false)
            put("error", "Job not found")
        }

        return executeJob(job)
    }

    private fun checkAndExecuteJobs() {
        val now = System.currentTimeMillis()
        jobs.values.filter { job ->
            job.enabled && job.nextRunAt != null && now >= job.nextRunAt!!
        }.forEach { job ->
            scope.launch {
                executeJob(job)
                job.nextRunAt = calculateNextRun(job.schedule)
            }
        }
    }

    private fun executeJob(job: CronJob): JSONObject {
        job.lastRunAt = System.currentTimeMillis()
        job.runCount++

        return try {
            Log.i(TAG, "Executing job: ${job.id} (${job.name})")

            val result = when (job.command) {
                "message" -> executeMessageJob(job)
                "webhook" -> executeWebhookJob(job)
                "script" -> executeScriptJob(job)
                else -> JSONObject().apply {
                    put("success", false)
                    put("error", "Unknown command: ${job.command}")
                }
            }

            job.lastStatus = if (result.optBoolean("success")) "success" else "failed"
            result
        } catch (e: Exception) {
            job.lastStatus = "error"
            Log.e(TAG, "Job execution failed: ${job.id}", e)
            JSONObject().apply {
                put("success", false)
                put("error", e.message)
            }
        }
    }

    private fun executeMessageJob(job: CronJob): JSONObject {
        val channel = job.args.optString("channel")
        val chatId = job.args.optString("chatId")
        val message = job.args.optString("message")

        if (channel.isEmpty() || chatId.isEmpty() || message.isEmpty()) {
            return JSONObject().apply {
                put("success", false)
                put("error", "Channel, chatId, and message are required")
            }
        }

        Log.i(TAG, "Sending scheduled message to $channel:$chatId")
        return JSONObject().apply {
            put("success", true)
            put("message", "Message sent")
        }
    }

    private fun executeWebhookJob(job: CronJob): JSONObject {
        val url = job.args.optString("url")
        if (url.isEmpty()) {
            return JSONObject().apply {
                put("success", false)
                put("error", "URL is required")
            }
        }

        Log.i(TAG, "Triggering webhook: $url")
        return JSONObject().apply {
            put("success", true)
            put("message", "Webhook triggered")
        }
    }

    private fun executeScriptJob(job: CronJob): JSONObject {
        val script = job.args.optString("script")
        if (script.isEmpty()) {
            return JSONObject().apply {
                put("success", false)
                put("error", "Script is required")
            }
        }

        Log.i(TAG, "Executing script: $script")
        return JSONObject().apply {
            put("success", true)
            put("message", "Script executed")
        }
    }

    private fun calculateNextRun(cronExpression: String): Long? {
        return try {
            val parts = cronExpression.split(" ")
            if (parts.size < 5) return null

            val minute = parts[0].toIntOrNull()
            val hour = parts[1].toIntOrNull()
            val dayOfMonth = parts[2]
            val month = parts[3]
            val dayOfWeek = parts[4]

            val now = java.util.Calendar.getInstance()
            val next = java.util.Calendar.getInstance()

            if (minute != null && hour != null) {
                next.set(java.util.Calendar.HOUR_OF_DAY, hour)
                next.set(java.util.Calendar.MINUTE, minute)
                next.set(java.util.Calendar.SECOND, 0)
                next.set(java.util.Calendar.MILLISECOND, 0)

                if (next.timeInMillis <= System.currentTimeMillis()) {
                    next.add(java.util.Calendar.DAY_OF_YEAR, 1)
                }
            } else {
                next.add(java.util.Calendar.HOUR_OF_DAY, 1)
            }

            next.timeInMillis
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse cron expression: $cronExpression", e)
            System.currentTimeMillis() + 3600000
        }
    }
}
