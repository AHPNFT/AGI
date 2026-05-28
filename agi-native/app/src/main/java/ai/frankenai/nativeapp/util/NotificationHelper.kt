package ai.frankenai.nativeapp.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import ai.frankenai.nativeapp.MainActivity

object NotificationHelper {

    private const val CHANNEL_MESSAGE_ID = "agi_message_reply"
    private const val CHANNEL_MESSAGE_NAME = "frankenAI 消息回复"
    private const val CHANNEL_MESSAGE_DESC = "frankenAI 回复消息时发送通知和提示音"

    private const val CHANNEL_PAIRING_ID = "agi_pairing_request"
    private const val CHANNEL_PAIRING_NAME = "frankenAI 配对请求"
    private const val CHANNEL_PAIRING_DESC = "收到三方平台配对验证请求时通知"

    fun init(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        if (manager.getNotificationChannel(CHANNEL_MESSAGE_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_MESSAGE_ID,
                CHANNEL_MESSAGE_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = CHANNEL_MESSAGE_DESC
                setShowBadge(true)
                enableVibration(true)
                enableLights(true)
            }
            manager.createNotificationChannel(channel)
        }

        if (manager.getNotificationChannel(CHANNEL_PAIRING_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_PAIRING_ID,
                CHANNEL_PAIRING_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = CHANNEL_PAIRING_DESC
                setShowBadge(true)
                enableVibration(true)
                enableLights(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun showReplyNotification(context: Context, platform: String, userName: String, replyText: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            System.currentTimeMillis().toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGE_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("$platform - $userName")
            .setContentText(replyText.take(100))
            .setStyle(NotificationCompat.BigTextStyle().bigText(replyText))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_VIBRATE or NotificationCompat.DEFAULT_LIGHTS)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            .build()

        manager.notify(System.currentTimeMillis().toInt(), notification)
    }

    fun showPairingNotification(context: Context, platform: String, userName: String, code: String) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("navigate_to", "channel_gateway")
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            System.currentTimeMillis().toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_PAIRING_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("配对请求 - $platform")
            .setContentText("$userName 请求配对，配对码: $code")
            .setStyle(NotificationCompat.BigTextStyle().bigText("用户: $userName\n平台: $platform\n配对�? $code\n\n点击打开配对管理界面"))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_VIBRATE or NotificationCompat.DEFAULT_LIGHTS)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
            .build()

        manager.notify(System.currentTimeMillis().toInt(), notification)
    }
}
