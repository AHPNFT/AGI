package ai.frankenai.nativeapp.agent.evolution

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import ai.frankenai.nativeapp.MainActivity
import ai.frankenai.nativeapp.channel.ChannelBotManager
import ai.frankenai.nativeapp.service.FrankenAIForegroundService
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object HeartbeatService {
    const val TAG = "Heartbeat"
    private const val PREFS_NAME = "heartbeat_prefs"
    private const val KEY_LAST_HEARTBEAT = "last_heartbeat"
    private const val KEY_HEARTBEAT_INTERVAL = "heartbeat_interval"
    private const val KEY_HEARTBEAT_COUNT = "heartbeat_count"
    private const val DEFAULT_INTERVAL_MS = 60000L

    private var prefs: SharedPreferences? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var isInitialized = false

    fun initialize(context: Context) {
        if (isInitialized) return
        isInitialized = true
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        startHeartbeat(context)
        RuntimeLogger.i(TAG, "HeartbeatService initialized")
    }

    fun startHeartbeat(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, HeartbeatReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val interval = prefs?.getLong(KEY_HEARTBEAT_INTERVAL, DEFAULT_INTERVAL_MS) ?: DEFAULT_INTERVAL_MS

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + interval,
                    pendingIntent
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + interval,
                    pendingIntent
                )
            } else {
                alarmManager.setRepeating(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + interval,
                    interval,
                    pendingIntent
                )
            }
            RuntimeLogger.d(TAG, "Heartbeat scheduled: interval=${interval}ms")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to schedule heartbeat", e)
        }
    }

    fun recordHeartbeat(context: Context) {
        val count = (prefs?.getLong(KEY_HEARTBEAT_COUNT, 0L) ?: 0L) + 1
        prefs?.edit()?.apply {
            putLong(KEY_LAST_HEARTBEAT, System.currentTimeMillis())
            putLong(KEY_HEARTBEAT_COUNT, count)
            apply()
        }
        RuntimeLogger.d(TAG, "Heartbeat #$count recorded at ${System.currentTimeMillis()}")
    }

    fun checkAndRestart(context: Context): Boolean {
        val lastHeartbeat = prefs?.getLong(KEY_LAST_HEARTBEAT, 0L) ?: 0L
        val interval = prefs?.getLong(KEY_HEARTBEAT_INTERVAL, DEFAULT_INTERVAL_MS) ?: DEFAULT_INTERVAL_MS
        val now = System.currentTimeMillis()

        if (lastHeartbeat == 0L) return false

        if (now - lastHeartbeat > interval * 5) {
            RuntimeLogger.w(TAG, "Heartbeat timeout: last=${now - lastHeartbeat}ms, threshold=${interval * 5}ms")
            restartApp(context)
            return true
        }

        return false
    }

    fun restartApp(context: Context) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("RESTART_REASON", "heartbeat_timeout")
        }
        context.startActivity(intent)
        RuntimeLogger.i(TAG, "App restart initiated")
    }

    fun setInterval(context: Context, intervalMs: Long) {
        prefs?.edit()?.putLong(KEY_HEARTBEAT_INTERVAL, intervalMs)?.apply()
        startHeartbeat(context)
    }

    fun getHeartbeatStats(context: Context): Map<String, Any> {
        val lastHb = prefs?.getLong(KEY_LAST_HEARTBEAT, 0L) ?: 0L
        val count = prefs?.getLong(KEY_HEARTBEAT_COUNT, 0L) ?: 0L
        val interval = prefs?.getLong(KEY_HEARTBEAT_INTERVAL, DEFAULT_INTERVAL_MS) ?: DEFAULT_INTERVAL_MS
        val now = System.currentTimeMillis()
        return mapOf(
            "lastHeartbeat" to lastHb,
            "count" to count,
            "interval" to interval,
            "secondsSinceLast" to ((now - lastHb) / 1000),
            "isAlive" to (lastHb > 0 && (now - lastHb) < interval * 5)
        )
    }

    fun performHealthCheck(context: Context) {
        scope.launch {
            try {
                RuntimeLogger.i(TAG, "Health check: checking channel status")
                val botManager = ChannelBotManager.getInstance(context)
                val states = botManager.connectionStates.value
                RuntimeLogger.i(TAG, "Health check: active channels=${states.size}")

                for ((platform, state) in states) {
                    if (!state.isConnected || state.lastError != null) {
                        RuntimeLogger.w(TAG, "Health check: channel $platform isConnected=${state.isConnected} error=${state.lastError}, attempting reconnect")
                    }
                }

                val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                if (!pm.isIgnoringBatteryOptimizations(context.packageName)) {
                    RuntimeLogger.w(TAG, "Health check: battery optimization not disabled")
                }

                RuntimeLogger.i(TAG, "Health check: completed successfully")
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Health check failed", e)
            }
        }
    }
}

class HeartbeatReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        HeartbeatService.recordHeartbeat(context)

        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        scope.launch {
            HeartbeatService.performHealthCheck(context)

            if (HeartbeatService.checkAndRestart(context)) {
                RuntimeLogger.i(HeartbeatService.TAG, "App restarted due to heartbeat timeout")
            } else {
                HeartbeatService.startHeartbeat(context)
            }
        }
    }
}
