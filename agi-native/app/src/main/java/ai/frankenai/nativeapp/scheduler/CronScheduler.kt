package ai.frankenai.nativeapp.scheduler

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import ai.frankenai.nativeapp.util.RuntimeLogger

@Serializable
data class CronJob(
    val id: String,
    val name: String,
    val prompt: String,
    val schedule: CronSchedule,
    val enabled: Boolean = true,
    val lastRun: String = "",
    val lastResult: String = "",
    val lastSuccess: Boolean = false,
    val nextRun: String = "",
    val runCount: Int = 0,
    val createdAt: String = "",
    val deliveryChannel: String = "notification",
    val skillId: String = "",
    val maxRetries: Int = 1,
    val retryCount: Int = 0,
    val isPaused: Boolean = false
)

@Serializable
data class CronSchedule(
    val type: String = "interval",
    val intervalMinutes: Int = 60,
    val hourOfDay: Int = 8,
    val minuteOfHour: Int = 0,
    val daysOfWeek: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
    val customCron: String = ""
)

@Serializable
data class CronResult(
    val jobId: String,
    val jobName: String,
    val result: String,
    val timestamp: String,
    val success: Boolean,
    val durationMs: Long = 0
)

class CronScheduler(private val context: Context) {

    companion object {
        private const val TAG = "CronScheduler"
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        prettyPrint = true
    }

    private val schedulerDir = File(context.filesDir, "scheduler").apply { mkdirs() }
    private val jobsFile = File(schedulerDir, "jobs.json")
    private val resultsFile = File(schedulerDir, "results.json")
    private val dateTimeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    fun getJobs(): List<CronJob> {
        return try {
            if (jobsFile.exists()) {
                json.decodeFromString<List<CronJob>>(jobsFile.readText())
            } else emptyList()
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to load jobs", e)
            emptyList()
        }
    }

    private fun saveJobs(jobs: List<CronJob>) {
        try {
            jobsFile.writeText(json.encodeToString(ListSerializer(CronJob.serializer()), jobs))
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to save jobs", e)
        }
    }

    fun addJob(job: CronJob): CronJob {
        val jobs = getJobs().toMutableList()
        val jobWithNextRun = job.copy(
            nextRun = calculateNextRun(job.schedule),
            createdAt = dateTimeFormat.format(Date())
        )
        jobs.add(jobWithNextRun)
        saveJobs(jobs)
        RuntimeLogger.i(TAG, "Job added: ${jobWithNextRun.name} (${jobWithNextRun.id})")
        return jobWithNextRun
    }

    fun removeJob(jobId: String): Boolean {
        val before = getJobs().size
        val jobs = getJobs().filter { it.id != jobId }
        saveJobs(jobs)
        val removed = before - jobs.size
        RuntimeLogger.i(TAG, "Job removed: $jobId (removed=$removed)")
        return removed > 0
    }

    fun updateJob(job: CronJob) {
        val jobs = getJobs().map {
            if (it.id == job.id) job.copy(nextRun = calculateNextRun(job.schedule)) else it
        }
        saveJobs(jobs)
        RuntimeLogger.i(TAG, "Job updated: ${job.name}")
    }

    fun toggleJob(jobId: String, enabled: Boolean) {
        val jobs = getJobs().map {
            if (it.id == jobId) it.copy(enabled = enabled) else it
        }
        saveJobs(jobs)
        RuntimeLogger.i(TAG, "Job toggled: $jobId enabled=$enabled")
    }

    fun pauseJob(jobId: String) {
        val jobs = getJobs().map {
            if (it.id == jobId) it.copy(isPaused = true) else it
        }
        saveJobs(jobs)
        RuntimeLogger.i(TAG, "Job paused: $jobId")
    }

    fun resumeJob(jobId: String) {
        val jobs = getJobs().map {
            if (it.id == jobId) it.copy(isPaused = false, nextRun = calculateNextRun(it.schedule)) else it
        }
        saveJobs(jobs)
        RuntimeLogger.i(TAG, "Job resumed: $jobId")
    }

    fun triggerJobNow(jobId: String): CronJob? {
        val jobs = getJobs().toMutableList()
        val idx = jobs.indexOfFirst { it.id == jobId }
        if (idx >= 0) {
            val job = jobs[idx].copy(nextRun = dateTimeFormat.format(Date()))
            jobs[idx] = job
            saveJobs(jobs)
            RuntimeLogger.i(TAG, "Job triggered now: $jobId")
            return job
        }
        return null
    }

    fun getDueJobs(): List<CronJob> {
        val now = Date()
        val nowStr = dateTimeFormat.format(now)
        return getJobs().filter { job ->
            job.enabled && !job.isPaused && job.nextRun.isNotEmpty() && job.nextRun <= nowStr
        }
    }

    fun markJobRun(jobId: String, result: String, success: Boolean, durationMs: Long = 0) {
        val jobs = getJobs().map { job ->
            if (job.id == jobId) {
                job.copy(
                    lastRun = dateTimeFormat.format(Date()),
                    lastResult = result.take(1000),
                    lastSuccess = success,
                    nextRun = calculateNextRun(job.schedule),
                    runCount = job.runCount + 1,
                    retryCount = if (success) 0 else job.retryCount + 1
                )
            } else job
        }
        saveJobs(jobs)

        val jobName = jobs.find { it.id == jobId }?.name ?: jobId
        val results = getResults().toMutableList()
        results.add(CronResult(jobId, jobName, result.take(500), dateTimeFormat.format(Date()), success, durationMs))
        if (results.size > 500) {
            saveResults(results.takeLast(500))
        } else {
            saveResults(results)
        }

        RuntimeLogger.i(TAG, "Job run recorded: $jobId success=$success duration=${durationMs}ms")
    }

    fun getResults(): List<CronResult> {
        return try {
            if (resultsFile.exists()) {
                json.decodeFromString<List<CronResult>>(resultsFile.readText())
            } else emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun getJobResults(jobId: String, limit: Int = 10): List<CronResult> {
        return getResults().filter { it.jobId == jobId }.takeLast(limit)
    }

    fun getJobStats(jobId: String): Map<String, Any> {
        val job = getJobs().find { it.id == jobId } ?: return emptyMap()
        val results = getJobResults(jobId, 100)
        val successCount = results.count { it.success }
        val totalDuration = results.sumOf { it.durationMs }
        val avgDuration = if (results.isNotEmpty()) totalDuration / results.size else 0L
        return mapOf(
            "name" to job.name,
            "runCount" to job.runCount,
            "successCount" to successCount,
            "successRate" to (if (results.isNotEmpty()) successCount.toDouble() / results.size else 0.0),
            "avgDurationMs" to avgDuration,
            "lastRun" to job.lastRun,
            "nextRun" to job.nextRun,
            "enabled" to job.enabled,
            "isPaused" to job.isPaused
        )
    }

    private fun saveResults(results: List<CronResult>) {
        try {
            resultsFile.writeText(json.encodeToString(ListSerializer(CronResult.serializer()), results))
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to save results", e)
        }
    }

    private fun calculateNextRun(schedule: CronSchedule): String {
        val cal = Calendar.getInstance()
        when (schedule.type) {
            "interval" -> {
                cal.add(Calendar.MINUTE, schedule.intervalMinutes)
            }
            "daily" -> {
                cal.set(Calendar.HOUR_OF_DAY, schedule.hourOfDay)
                cal.set(Calendar.MINUTE, schedule.minuteOfHour)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                if (cal.time.before(Date())) {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            "weekly" -> {
                val today = cal.get(Calendar.DAY_OF_WEEK)
                val targetDays = schedule.daysOfWeek.map { if (it == 7) 1 else it + 1 }
                cal.set(Calendar.HOUR_OF_DAY, schedule.hourOfDay)
                cal.set(Calendar.MINUTE, schedule.minuteOfHour)
                cal.set(Calendar.SECOND, 0)
                cal.set(Calendar.MILLISECOND, 0)
                if (cal.time.before(Date())) {
                    var daysToAdd = 1
                    while (daysToAdd <= 7) {
                        cal.add(Calendar.DAY_OF_YEAR, 1)
                        val nextDay = cal.get(Calendar.DAY_OF_WEEK)
                        if (nextDay in targetDays) break
                        daysToAdd++
                    }
                }
            }
            "once" -> {
                return dateTimeFormat.format(Date(Long.MAX_VALUE))
            }
        }
        return dateTimeFormat.format(cal.time)
    }

    fun parseNaturalLanguageSchedule(input: String): CronSchedule? {
        val lower = input.lowercase()
        return when {
            lower.contains("æ¯å¤©") || lower.contains("daily") -> {
                val hour = extractHour(lower) ?: 8
                val minute = extractMinute(lower) ?: 0
                CronSchedule(type = "daily", hourOfDay = hour, minuteOfHour = minute)
            }
            lower.contains("æ¯å°æ—?) || lower.contains("hourly") -> {
                CronSchedule(type = "interval", intervalMinutes = 60)
            }
            lower.contains("æ¯åˆ†é’?) || lower.contains("every minute") -> {
                CronSchedule(type = "interval", intervalMinutes = 1)
            }
            lower.contains("æ¯?0åˆ?) || lower.contains("every 30 min") -> {
                CronSchedule(type = "interval", intervalMinutes = 30)
            }
            lower.contains("æ¯?5åˆ?) || lower.contains("every 15 min") -> {
                CronSchedule(type = "interval", intervalMinutes = 15)
            }
            lower.contains("æ¯?åˆ?) || lower.contains("every 5 min") -> {
                CronSchedule(type = "interval", intervalMinutes = 5)
            }
            lower.contains("æ¯?å°æ—¶") || lower.contains("every 2 hour") -> {
                CronSchedule(type = "interval", intervalMinutes = 120)
            }
            lower.contains("æ¯?å°æ—¶") || lower.contains("every 3 hour") -> {
                CronSchedule(type = "interval", intervalMinutes = 180)
            }
            lower.contains("æ¯å‘¨") || lower.contains("weekly") -> {
                val hour = extractHour(lower) ?: 9
                val minute = extractMinute(lower) ?: 0
                CronSchedule(type = "weekly", hourOfDay = hour, minuteOfHour = minute, daysOfWeek = listOf(1, 2, 3, 4, 5))
            }
            lower.contains("å·¥ä½œæ—?) || lower.contains("weekday") -> {
                val hour = extractHour(lower) ?: 9
                val minute = extractMinute(lower) ?: 0
                CronSchedule(type = "weekly", hourOfDay = hour, minuteOfHour = minute, daysOfWeek = listOf(2, 3, 4, 5, 6))
            }
            lower.contains("å‘¨æœ«") || lower.contains("weekend") -> {
                val hour = extractHour(lower) ?: 10
                val minute = extractMinute(lower) ?: 0
                CronSchedule(type = "weekly", hourOfDay = hour, minuteOfHour = minute, daysOfWeek = listOf(1, 7))
            }
            lower.contains("ä¸€æ¬?) || lower.contains("once") || lower.contains("one-time") -> {
                CronSchedule(type = "once", intervalMinutes = 0)
            }
            else -> {
                val intervalMinutes = extractIntervalMinutes(lower)
                if (intervalMinutes > 0) {
                    CronSchedule(type = "interval", intervalMinutes = intervalMinutes)
                } else null
            }
        }
    }

    private fun extractIntervalMinutes(input: String): Int {
        val patterns = listOf(
            Regex("æ¯?\\d+)åˆ†é’Ÿ"),
            Regex("every (\\d+) min"),
            Regex("æ¯?\\d+)åˆ?),
            Regex("(\\d+)m"),
            Regex("(\\d+) minute")
        )
        for (pattern in patterns) {
            val match = pattern.find(input)
            if (match != null) {
                return match.groupValues[1].toIntOrNull() ?: 0
            }
        }
        return 0
    }

    private fun extractHour(input: String): Int? {
        val patterns = listOf(
            Regex("(\\d+)ç‚?),
            Regex("at (\\d+)"),
            Regex("(\\d+):\\d+"),
            Regex("(\\d+) am"),
            Regex("(\\d+) pm")
        )
        for (pattern in patterns) {
            val match = pattern.find(input)
            if (match != null) {
                var hour = match.groupValues[1].toIntOrNull() ?: continue
                if (input.contains("pm", ignoreCase = true) && hour < 12) hour += 12
                return hour
            }
        }
        return null
    }

    private fun extractMinute(input: String): Int? {
        val patterns = listOf(
            Regex("\\d+:(\\d+)"),
            Regex("(\\d+)åˆ?)
        )
        for (pattern in patterns) {
            val match = pattern.find(input)
            if (match != null) {
                return match.groupValues[1].toIntOrNull()
            }
        }
        return null
    }
}
