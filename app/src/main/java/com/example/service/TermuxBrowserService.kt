package com.example.service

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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.server.ServerManager

/**
 * Foreground Service that keeps the Termux Browser REST server and Headless WebEngine
 * alive in the background without needing the UI Activity to remain open.
 */
class TermuxBrowserService : Service() {

    companion object {
        private const val TAG = "TermuxBrowserService"
        const val CHANNEL_ID = "termux_browser_bg_channel"
        const val NOTIFICATION_ID = 8765

        const val ACTION_START = "com.example.service.ACTION_START"
        const val ACTION_STOP = "com.example.service.ACTION_STOP"

        var isServiceRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, TermuxBrowserService::class.java).apply {
                action = ACTION_START
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Throwable) {
                Log.w(TAG, "startForegroundService rejected, trying startService fallback", e)
                try {
                    context.startService(intent)
                } catch (e2: Throwable) {
                    Log.w(TAG, "startService also blocked by OS background policy; starting in-process server only", e2)
                    try {
                        ServerManager.start(context.applicationContext, 8765)
                    } catch (e3: Throwable) {
                        Log.e(TAG, "In-process server start failed", e3)
                    }
                }
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, TermuxBrowserService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.startService(intent)
            } catch (e: Throwable) {
                Log.w(TAG, "Could not send ACTION_STOP to service; stopping ServerManager directly", e)
                isServiceRunning = false
                ServerManager.stop()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: intent?.getStringExtra("action") ?: ACTION_START

        if (action == ACTION_STOP || action == "stop") {
            Log.d(TAG, "Stopping TermuxBrowserService on user request")
            stopServiceInternal()
            return START_NOT_STICKY
        }

        Log.d(TAG, "Starting TermuxBrowserService in foreground")
        val fgOk = startForegroundInternal()
        if (!fgOk) {
            isServiceRunning = false
            // Still ensure local server runs if possible, then exit service cleanly so OS doesn't raise ForegroundServiceDidNotStartInTimeException
            try {
                val port = intent?.getIntExtra("port", 8765) ?: 8765
                ServerManager.start(applicationContext, port)
            } catch (e: Exception) {
                Log.e(TAG, "Fallback server start failed", e)
            }
            stopSelf(startId)
            return START_NOT_STICKY
        }
        isServiceRunning = true

        val port = intent?.getIntExtra("port", 8765) ?: 8765
        try {
            ServerManager.start(applicationContext, port)
        } catch (e: Exception) {
            Log.e(TAG, "Error starting ServerManager", e)
        }

        return START_STICKY
    }

    private fun startForegroundInternal(): Boolean {
        return try {
            val notification = buildNotification("Port 8765 | Headless Engine Ready")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (e: Throwable) {
            Log.e(TAG, "Error starting foreground notification", e)
            false
        }
    }

    private fun stopServiceInternal() {
        isServiceRunning = false
        ServerManager.stop()
        ServerManager.releaseHeadless()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping foreground state", e)
        }
        stopSelf()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        ServerManager.trimMemory(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        ServerManager.releaseHeadless()
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceRunning = false
        Log.d(TAG, "TermuxBrowserService destroyed")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Termux Browser Automation Service",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Keeps REST API and headless engine running in background for Termux automation"
                    setShowBadge(false)
                }
                val manager = getSystemService(NotificationManager::class.java)
                manager?.createNotificationChannel(channel)
            } catch (e: Throwable) {
                Log.w(TAG, "Error creating notification channel", e)
            }
        }
    }

    private fun buildNotification(contentText: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, TermuxBrowserService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Termux Browser Server Active")
            .setContentText(contentText)
            .setSmallIcon(R.drawable.ic_stat_tbrowser)
            .setOngoing(true)
            .setContentIntent(openPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Server", stopPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }
}
