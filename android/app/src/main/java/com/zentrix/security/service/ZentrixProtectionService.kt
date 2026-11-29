package com.zentrix.security.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Environment
import android.os.FileObserver
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.zentrix.security.MainActivity
import com.zentrix.security.R
import com.zentrix.security.domain.SecurityAnalyzer
import java.io.File

/**
 * Persistent foreground security shield that keeps a status-bar protection notification active
 * and monitors the Downloads directory in real time for suspicious browser/Chrome downloads.
 */
class ZentrixProtectionService : Service() {

    private var downloadObserver: FileObserver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val notification = buildPersistentShieldNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                SHIELD_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(SHIELD_NOTIFICATION_ID, notification)
        }

        startDownloadsWatcher()
        return START_STICKY
    }

    override fun onDestroy() {
        downloadObserver?.stopWatching()
        downloadObserver = null
        super.onDestroy()
    }

    private fun buildPersistentShieldNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            101,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_LIVE_SHIELD)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("ZENTRIX সুরক্ষা চালু আছে (ON)")
            .setContentText("Chrome ডাউনলোড ও নতুন অ্যাপ ভাইরাস গার্ড সক্রিয়")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingOpen)
            .build()
    }

    @Suppress("DEPRECATION")
    private fun startDownloadsWatcher() {
        downloadObserver?.stopWatching()
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (downloadsDir == null || !downloadsDir.exists()) return

        val mask = FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO
        val handler: (Int, String?) -> Unit = { _, path ->
            if (!path.isNullOrBlank() && !path.endsWith(".crdownload") && !path.endsWith(".tmp")) {
                val target = File(downloadsDir, path)
                if (target.exists() && target.isFile) {
                    inspectNewBrowserDownload(target)
                }
            }
        }

        downloadObserver = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            object : FileObserver(downloadsDir, mask) {
                override fun onEvent(event: Int, path: String?) = handler(event, path)
            }
        } else {
            object : FileObserver(downloadsDir.absolutePath, mask) {
                override fun onEvent(event: Int, path: String?) = handler(event, path)
            }
        }
        downloadObserver?.startWatching()
    }

    private fun inspectNewBrowserDownload(file: File) {
        val lower = file.name.lowercase()
        val riskyExt = lower.endsWith(".apk") || lower.endsWith(".exe") || lower.endsWith(".bat") ||
            lower.endsWith(".sh") || Regex("\\.(pdf|jpg|png|mp4)\\.(apk|exe|html|js)$").containsMatchIn(lower)
        if (!riskyExt) return

        val analyzer = SecurityAnalyzer(applicationContext)
        val report = runCatching { analyzer.inspectDownloadedFileQuick(file) }.getOrNull() ?: return

        if (!report.isSafe) {
            postThreatAlertNotification(
                context = applicationContext,
                notificationId = file.name.hashCode(),
                title = "⚠️ ক্রোম ডাউনলোড সতর্কতা: ${file.name}",
                body = "${report.riskVerdict} — ${report.detail}"
            )
        }
    }

    companion object {
        const val CHANNEL_LIVE_SHIELD = "zentrix_live_shield"
        const val CHANNEL_THREAT_ALERTS = "zentrix_threat_alerts"
        const val SHIELD_NOTIFICATION_ID = 1001
        const val ACTION_START = "com.zentrix.security.action.START_SHIELD"
        const val ACTION_STOP = "com.zentrix.security.action.STOP_SHIELD"

        fun start(context: Context) {
            val intent = Intent(context, ZentrixProtectionService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ZentrixProtectionService::class.java))
        }

        fun ensureNotificationChannels(context: Context) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val liveChannel = NotificationChannel(
                CHANNEL_LIVE_SHIELD,
                "ZENTRIX Live Protection Shield",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent status notification while ZENTRIX real-time protection is ON."
            }
            val alertChannel = NotificationChannel(
                CHANNEL_THREAT_ALERTS,
                "ZENTRIX Malware & Browser Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Instant security alerts when Chrome downloads or newly installed apps contain risk flags."
            }
            manager.createNotificationChannel(liveChannel)
            manager.createNotificationChannel(alertChannel)
        }

        @SuppressLint("MissingPermission")
        fun postThreatAlertNotification(
            context: Context,
            notificationId: Int,
            title: String,
            body: String
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            ensureNotificationChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val pendingOpen = PendingIntent.getActivity(
                context,
                notificationId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_THREAT_ALERTS)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingOpen)
                .build()
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(notificationId, notif)
        }
    }
}
