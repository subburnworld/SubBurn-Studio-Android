package com.example.export

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.SubBurnApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class ExportForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var exportJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as SubBurnApplication
        val coordinator = app.container.exportCoordinator

        when (intent?.action) {
            ACTION_CANCEL_EXPORT -> {
                app.container.videoExportEngine.cancelActiveExport()
                exportJob?.cancel()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_EXPORT -> {
                if (exportJob?.isActive == true) return START_NOT_STICKY
                startForegroundWithProgress(0, getString(R.string.export_notif_title))
                exportJob = serviceScope.launch {
                    val outcome = coordinator.executePendingExport { pct, status ->
                        updateProgressNotification(pct, status)
                    }
                    postCompletionNotification(outcome)
                    stopForegroundCompat()
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val app = application as? SubBurnApplication
        app?.container?.videoExportEngine?.cancelActiveExport()
        exportJob?.cancel()
        stopForegroundCompat()
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    private fun startForegroundWithProgress(percent: Int, statusText: String) {
        val notification = buildProgressNotification(percent, statusText).build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            startForeground(NOTIF_ID_PROGRESS, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID_PROGRESS, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID_PROGRESS, notification)
        }
    }

    private fun updateProgressNotification(percent: Int, statusText: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIF_ID_PROGRESS, buildProgressNotification(percent, statusText).build())
    }

    private fun buildProgressNotification(percent: Int, statusText: String): NotificationCompat.Builder {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ExportForegroundService::class.java).apply { action = ACTION_CANCEL_EXPORT },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.export_notif_title))
            .setContentText(statusText)
            .setProgress(100, percent.coerceIn(0, 100), percent <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.action_cancel), cancelIntent)
    }

    private fun postCompletionNotification(outcome: ExportRunState) {
        val nm = getSystemService(NotificationManager::class.java)
        val title: String
        val body: String
        when (outcome) {
            is ExportRunState.Completed -> {
                title = getString(R.string.export_status_completed)
                body = outcome.result.outputFileName
            }
            is ExportRunState.Cancelled -> {
                title = getString(R.string.export_status_cancelled)
                body = getString(R.string.app_name)
            }
            is ExportRunState.Failed -> {
                title = getString(R.string.export_status_failed)
                body = outcome.errorMessage
            }
            else -> return
        }
        val openIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val doneNotif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        nm.notify(NOTIF_ID_DONE, doneNotif)
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.export_notif_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        const val ACTION_START_EXPORT = "com.example.export.START"
        const val ACTION_CANCEL_EXPORT = "com.example.export.CANCEL"
        private const val CHANNEL_ID = "subburn_export_channel"
        private const val NOTIF_ID_PROGRESS = 1001
        private const val NOTIF_ID_DONE = 1002
    }
}
