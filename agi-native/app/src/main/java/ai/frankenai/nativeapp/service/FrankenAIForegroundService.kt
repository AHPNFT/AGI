package ai.frankenai.nativeapp.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import ai.frankenai.nativeapp.MainActivity
import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.agent.AgentOrchestrator
import ai.frankenai.nativeapp.agent.AgentOrchestratorManager
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.*

class FrankenAIForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var orchestrator: AgentOrchestrator? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        val notification = buildNotification(getString(R.string.fg_service_running), getString(R.string.fg_service_activated))
        startForeground(NOTIFICATION_ID, notification)
        acquireWakeLock()
        startOrchestrator()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_UPDATE -> {
                val title = intent.getStringExtra(EXTRA_TITLE) ?: getString(R.string.fg_service_running)
                val text = intent.getStringExtra(EXTRA_TEXT) ?: getString(R.string.fg_service_activated)
                val notification = buildNotification(title, text)
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(NOTIFICATION_ID, notification)
            }
            ACTION_STOP -> {
                stopOrchestrator()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        stopOrchestrator()
        releaseWakeLock()
        scope.cancel()
    }

    private fun startOrchestrator() {
        AgentOrchestratorManager.initialize(this)
        orchestrator = AgentOrchestratorManager.getInstance()
        RuntimeLogger.i(TAG, "Orchestrator started, instance=${orchestrator != null}")
    }

    private fun stopOrchestrator() {
        orchestrator = null
        RuntimeLogger.i(TAG, "Orchestrator reference released (not shutting down, managed by FrankenAIApplication)")
    }

    private fun ensureChannel() {
        val mgr = getSystemService(NotificationManager::class.java)
        if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.fg_service_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.fg_service_channel_desc)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            }
            mgr.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, text: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FrankenAIForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.stop), stopPendingIntent)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    private fun acquireWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "frankenAI::ForegroundService"
            ).apply {
                acquire(12 * 60 * 60 * 1000L)
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.let {
                if (it.isHeld) it.release()
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "FrankenAIForegroundService"
        private const val CHANNEL_ID = "agi_foreground"
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_UPDATE = "ai.frankenai.nativeapp.ACTION_UPDATE"
        private const val ACTION_STOP = "ai.frankenai.nativeapp.ACTION_STOP"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_TEXT = "extra_text"

        fun start(context: Context) {
            val intent = Intent(context, FrankenAIForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FrankenAIForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun update(context: Context, title: String, text: String) {
            val intent = Intent(context, FrankenAIForegroundService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_TEXT, text)
            }
            context.startService(intent)
        }
    }
}
