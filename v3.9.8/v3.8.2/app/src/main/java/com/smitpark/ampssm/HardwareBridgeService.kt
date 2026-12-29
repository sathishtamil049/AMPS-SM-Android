package com.smitpark.ampssm

import android.graphics.BitmapFactory
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * Foreground service keeping live USB-OTG serial & Bluetooth SPP hardware connections
 * active when the screen briefly locks or the operator switches apps.
 */
class HardwareBridgeService : Service() {

    companion object {
        const val CHANNEL_ID = "amps_hw_bridge_channel"
        const val NOTIF_ID = 4401
        const val ACTION_START = "com.smitpark.ampssm.ACTION_HW_START"
        const val ACTION_STOP = "com.smitpark.ampssm.ACTION_HW_STOP"
        const val ACTION_DISCONNECT_ALL = "com.smitpark.ampssm.ACTION_HW_DISCONNECT_ALL"
        const val EXTRA_STATUS = "extra_status"

        @Volatile
        var onDisconnectAllRequested: (() -> Unit)? = null

        fun startOrUpdate(context: Context, statusText: String) {
            val i = Intent(context, HardwareBridgeService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_STATUS, statusText)
            }
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(i)
                } else {
                    context.startService(i)
                }
            } catch (_: Exception) {}
        }

        fun stop(context: Context) {
            val i = Intent(context, HardwareBridgeService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.stopService(i)
            } catch (_: Exception) {}
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_DISCONNECT_ALL -> {
                onDisconnectAllRequested?.invoke()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                val statusText = intent?.getStringExtra(EXTRA_STATUS)
                    ?: "Scale / Analyser bridge active"
                ensureChannel()
                val notif = buildNotification(statusText)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIF_ID,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                    )
                } else {
                    startForeground(NOTIF_ID, notif)
                }
                return START_STICKY
            }
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "AMPS-SM Hardware Bridge",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps Weighing Scale and Milk Analyser connections alive"
                }
                mgr.createNotificationChannel(ch)
            }
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val discIntent = Intent(this, HardwareBridgeService::class.java).apply {
            action = ACTION_DISCONNECT_ALL
        }
        val discPi = PendingIntent.getService(
            this,
            1,
            discIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_amps)
            .setColor(0xFF084C3D.toInt())
            .setLargeIcon(runCatching { BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher_round) }.getOrNull())
            .setContentTitle("AMPS-SM Hardware Connected")
            .setContentText(statusText)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .addAction(0, "Disconnect", discPi)
            .build()
    }
}
