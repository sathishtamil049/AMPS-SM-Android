package com.smitpark.ampssm.data

import android.graphics.BitmapFactory
import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.smitpark.ampssm.MainActivity
import com.smitpark.ampssm.R

/**
 * Local status-bar & heads-up notifier for AMPS-SM operational events,
 * live server broadcasts, KPI shift alerts, and optional/mandatory app updates.
 */
object AppNotifier {
    private const val CHANNEL_ID = "amps_events_channel"
    private const val CHANNEL_NAME = "AMPS-SM Updates & Sync"

    private const val LIVE_CHANNEL_ID = "amps_live_alerts_v2"
    private const val LIVE_CHANNEL_NAME = "AMPS-SM Live Alerts & App Updates"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Alerts for new/updated/deleted records and offline sync status"
                }
                mgr.createNotificationChannel(ch)
            }
            if (mgr.getNotificationChannel(LIVE_CHANNEL_ID) == null) {
                val liveCh = NotificationChannel(
                    LIVE_CHANNEL_ID,
                    LIVE_CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Live broadcast notifications, KPI shift alerts, and available app updates"
                    enableVibration(true)
                }
                mgr.createNotificationChannel(liveCh)
            }
        }
    }

    fun notifyEvent(context: Context, title: String, message: String, idOffset: Int = 0) {
        postInternal(
            context = context,
            channelId = CHANNEL_ID,
            priority = NotificationCompat.PRIORITY_DEFAULT,
            useDefaults = false,
            title = title,
            message = message,
            idOffset = idOffset,
            openAction = ""
        )
    }

    fun notifyLiveAlert(
        context: Context,
        title: String,
        message: String,
        idOffset: Int = 0,
        openAction: String = "open_alerts"
    ) {
        postInternal(
            context = context,
            channelId = LIVE_CHANNEL_ID,
            priority = NotificationCompat.PRIORITY_HIGH,
            useDefaults = true,
            title = title,
            message = message,
            idOffset = idOffset,
            openAction = openAction
        )
    }

    private fun postInternal(
        context: Context,
        channelId: String,
        priority: Int,
        useDefaults: Boolean,
        title: String,
        message: String,
        idOffset: Int,
        openAction: String
    ) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) return
            }
            ensureChannel(context)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                if (openAction.isNotBlank()) putExtra("open_action", openAction)
            }
            val reqCode = if (idOffset > 0) idOffset else ((System.currentTimeMillis() % 10000).toInt() + 10)
            val pi = PendingIntent.getActivity(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val builder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_amps)
                .setColor(0xFF084C3D.toInt())
                .setLargeIcon(runCatching { BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher_round) }.getOrNull())
                .setContentTitle(title)
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .setPriority(priority)
                .setContentIntent(pi)
            if (useDefaults) {
                builder.setDefaults(NotificationCompat.DEFAULT_ALL)
            }
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val nid = 5200 + (if (idOffset > 0) idOffset else (System.currentTimeMillis() % 1000).toInt())
            mgr.notify(nid, builder.build())
        } catch (_: Exception) {}
    }
}
