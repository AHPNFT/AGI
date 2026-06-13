package ai.frankenai.nativeapp.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import ai.frankenai.nativeapp.util.RuntimeLogger

class FrankenAINotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        sbn?.let { notification ->
            val packageName = notification.packageName
            val title = notification.notification.extras.getString("android.title") ?: ""
            val text = notification.notification.extras.getCharSequence("android.text")?.toString() ?: ""
            if (packageName.contains("sogou", ignoreCase = true)
                || packageName.contains("inputmethod", ignoreCase = true)
                || title.contains("输入�?, ignoreCase = true)
                || title.contains("sogou", ignoreCase = true)
                || text.contains("搜狗输入�?, ignoreCase = true)
                || text.contains("sogou", ignoreCase = true)) return@let
            RuntimeLogger.d("NotificationListener", "Notification from $packageName: $title - $text")
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
    }

    companion object {
        const val TAG = "AGINotificationListener"
    }
}
