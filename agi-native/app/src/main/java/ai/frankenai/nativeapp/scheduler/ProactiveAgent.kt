package ai.frankenai.nativeapp.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ai.frankenai.nativeapp.agent.AgentOrchestrator
import ai.frankenai.nativeapp.agent.AgentOrchestratorManager
import ai.frankenai.nativeapp.cognition.CognitionEngine
import ai.frankenai.nativeapp.service.FrankenAIForegroundService
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ProactiveAgentReceiver : BroadcastReceiver() {
    companion object {
        private const val TAG = "ProactiveAgent"
        const val ACTION_CRON_TICK = "ai.frankenai.nativeapp.ACTION_CRON_TICK"
        const val ACTION_PROACTIVE_CHECK = "ai.frankenai.nativeapp.ACTION_PROACTIVE_CHECK"
        const val EXTRA_JOB_ID = "extra_job_id"

        fun scheduleCronTick(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, ProactiveAgentReceiver::class.java).apply {
                action = ACTION_CRON_TICK
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val intervalMs = 60_000L
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        android.os.SystemClock.elapsedRealtime() + intervalMs,
                        pendingIntent
                    )
                } else {
                    alarmManager.setInexactRepeating(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        android.os.SystemClock.elapsedRealtime() + intervalMs,
                        intervalMs,
                        pendingIntent
                    )
                }
                RuntimeLogger.i(TAG, "Cron tick scheduled every 60s")
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Failed to schedule cron tick", e)
            }
        }

        fun cancelCronTick(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, ProactiveAgentReceiver::class.java).apply {
                action = ACTION_CRON_TICK
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            alarmManager.cancel(pendingIntent)
        }

        fun scheduleProactiveCheck(context: Context, delayMs: Long = 30 * 60_000L) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, ProactiveAgentReceiver::class.java).apply {
                action = ACTION_PROACTIVE_CHECK
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context, 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.ELAPSED_REALTIME_WAKEUP,
                        android.os.SystemClock.elapsedRealtime() + delayMs,
                        pendingIntent
                    )
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Failed to schedule proactive check", e)
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_CRON_TICK -> handleCronTick(context)
            ACTION_PROACTIVE_CHECK -> handleProactiveCheck(context)
        }
    }

    private fun handleCronTick(context: Context) {
        val scheduler = CronScheduler(context)
        val dueJobs = scheduler.getDueJobs()
        if (dueJobs.isEmpty()) return

        RuntimeLogger.i(TAG, "Cron tick: ${dueJobs.size} jobs due")

        for (job in dueJobs) {
            CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
                val startTime = System.currentTimeMillis()
                try {
                    executeCronJob(context, job, scheduler, startTime)
                } catch (e: Exception) {
                    RuntimeLogger.e(TAG, "Cron job ${job.id} failed", e)
                    scheduler.markJobRun(job.id, "Error: ${e.message}", false, System.currentTimeMillis() - startTime)
                }
            }
        }
    }

    private suspend fun executeCronJob(context: Context, job: CronJob, scheduler: CronScheduler, startTime: Long) {
        val cognition = CognitionEngine(context)
        val orchestrator = AgentOrchestratorManager.getInstance()
        if (orchestrator == null) {
            RuntimeLogger.e(TAG, "AgentOrchestrator not ready for cron job ${job.id}")
            scheduler.markJobRun(job.id, "AgentOrchestrator not ready", false, System.currentTimeMillis() - startTime)
            return
        }

        val contextInfo = cognition.buildSelfAwarenessContext()
        val skillContext = if (job.skillId.isNotEmpty()) {
            cognition.findRelevantSkills(job.prompt).firstOrNull()?.let { skill ->
                "\n\nRelevant skill: ${skill.name} - ${skill.description}"
            } ?: ""
        } else ""

        val fullPrompt = "[Scheduled task: ${job.name}]\n$contextInfo$skillContext\n\nTask: ${job.prompt}"

        try {
            val resultBuilder = StringBuilder()
            orchestrator.sendMessage(fullPrompt).collect { event ->
                when (event) {
                    is ai.frankenai.nativeapp.agent.AgentEvent.Text -> resultBuilder.append(event.text)
                    is ai.frankenai.nativeapp.agent.AgentEvent.Token -> resultBuilder.append(event.text)
                    else -> {}
                }
            }
            val result = resultBuilder.toString()
            val duration = System.currentTimeMillis() - startTime
            scheduler.markJobRun(job.id, result, true, duration)

            when (job.deliveryChannel) {
                "notification" -> deliverViaNotification(context, job.name, result.take(200))
                "silent" -> RuntimeLogger.d(TAG, "Cron job ${job.id} completed silently")
                else -> deliverViaNotification(context, job.name, result.take(200))
            }
        } catch (e: Exception) {
            val duration = System.currentTimeMillis() - startTime
            scheduler.markJobRun(job.id, "Error: ${e.message}", false, duration)
        }
    }

    private fun deliverViaNotification(context: Context, title: String, text: String) {
        try {
            FrankenAIForegroundService.update(context, "frankenAI: $title", text)
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to deliver notification", e)
        }
    }

    private fun handleProactiveCheck(context: Context) {
        val cognition = CognitionEngine(context)
        val profile = cognition.getUserProfile()
        val recentLogs = cognition.getRecentDailyLogs(1)
        val recentActivity = recentLogs.firstOrNull()?.entries?.size ?: 0

        if (recentActivity == 0 && profile.interactionCount > 10) {
            val proactivePrompt = buildProactivePrompt(cognition)
            if (proactivePrompt.isNotEmpty()) {
                CoroutineScope(Dispatchers.IO + SupervisorJob()).launch {
                    try {
                        val orchestrator = AgentOrchestratorManager.getInstance()
                        if (orchestrator == null) {
                            RuntimeLogger.e(TAG, "AgentOrchestrator not ready for proactive check")
                            return@launch
                        }
                        val resultBuilder = StringBuilder()
                        orchestrator.sendMessage(proactivePrompt).collect { event ->
                            when (event) {
                                is ai.frankenai.nativeapp.agent.AgentEvent.Text -> resultBuilder.append(event.text)
                                is ai.frankenai.nativeapp.agent.AgentEvent.Token -> resultBuilder.append(event.text)
                                else -> {}
                            }
                        }
                        val result = resultBuilder.toString()
                        if (result.isNotBlank() && result != "NO_ACTION") {
                            deliverViaNotification(context, "frankenAI 主动提醒", result.take(200))
                        }
                    } catch (e: Exception) {
                        RuntimeLogger.e(TAG, "Proactive check failed", e)
                    }
                }
            }
        }

        scheduleProactiveCheck(context)
    }

    private fun buildProactivePrompt(cognition: CognitionEngine): String {
        val profile = cognition.getUserProfile()
        val memories = cognition.getLongTermMemories()
        val cal = java.util.Calendar.getInstance()
        val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val dayOfWeek = cal.get(java.util.Calendar.DAY_OF_WEEK)

        val sb = StringBuilder()
        sb.appendLine("[Proactive check - frankenAI is checking if user needs help]")
        sb.appendLine("Current time: $hour:00, day of week: $dayOfWeek")

        if (profile.frequentApps.isNotEmpty()) {
            sb.appendLine("User's frequent apps: ${profile.frequentApps.take(5).joinToString(", ")}")
        }
        if (profile.preferences.isNotEmpty()) {
            sb.appendLine("User preferences: ${profile.preferences.entries.take(5).joinToString { "${it.key}=${it.value}" }}")
        }

        val relevantMemories = memories.filter { it.importance >= 7 }.take(5)
        if (relevantMemories.isNotEmpty()) {
            sb.appendLine("Important memories:")
            relevantMemories.forEach { sb.appendLine("  - ${it.content}") }
        }

        sb.appendLine("\nBased on the time of day, user patterns, and memories, briefly suggest if there's something you should proactively help with. If nothing is relevant, respond with 'NO_ACTION'. Keep it under 50 words.")

        return sb.toString()
    }
}
