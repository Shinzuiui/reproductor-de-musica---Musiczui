package com.example.musiczui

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
import com.example.musiczui.data.OfflineDownloadManager
import com.example.musiczui.model.PlaylistDownloadState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano para mantener activas las descargas protegidas de playlists
 * aunque el usuario cambie de app o apague la pantalla.
 */
class PlaylistDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notificationManager: NotificationManager? = null
    private var lastNotificationUpdateMs = 0L
    private var lastNotifiedCompleted = -1
    private var lastNotifiedPlaylistId: String? = null
    private var sawActiveDownload = false

    companion object {
        private const val CHANNEL_ID = "musiczui_downloads_channel"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_START = "com.example.musiczui.action.START_OFFLINE_DOWNLOAD"
        const val ACTION_CANCEL_ALL = "com.example.musiczui.action.CANCEL_OFFLINE_DOWNLOAD"

        fun start(context: Context) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, PlaylistDownloadService::class.java).setAction(ACTION_START)
            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (e: Exception) {
                Log.w("Musiczui", "No se pudo iniciar PlaylistDownloadService: ${e.message}")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        ensureChannel()

        serviceScope.launch {
            OfflineDownloadManager.state.collectLatest { dlState ->
                val hasWork = dlState.activePlaylistId != null || dlState.queuedPlaylistIds.isNotEmpty()
                if (hasWork) {
                    sawActiveDownload = true
                    val now = System.currentTimeMillis()
                    val majorChange = dlState.completedTracks != lastNotifiedCompleted ||
                        dlState.activePlaylistId != lastNotifiedPlaylistId
                    if (majorChange || now - lastNotificationUpdateMs >= 450L) {
                        lastNotificationUpdateMs = now
                        lastNotifiedCompleted = dlState.completedTracks
                        lastNotifiedPlaylistId = dlState.activePlaylistId
                        notificationManager?.notify(NOTIFICATION_ID, buildProgressNotification(dlState))
                    }
                } else if (sawActiveDownload) {
                    stopForegroundAndSelf()
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL_ALL) {
            OfflineDownloadManager.cancelAll()
            stopForegroundAndSelf()
            return START_NOT_STICKY
        }

        val currentState = OfflineDownloadManager.state.value
        val notification = buildProgressNotification(currentState)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.w("Musiczui", "Error entrando en primer plano de descargas: ${e.message}")
        }

        val hasWork = currentState.activePlaylistId != null || currentState.queuedPlaylistIds.isNotEmpty()
        if (!hasWork) {
            serviceScope.launch {
                kotlinx.coroutines.delay(800L)
                val latest = OfflineDownloadManager.state.value
                if (latest.activePlaylistId == null && latest.queuedPlaylistIds.isEmpty()) {
                    stopForegroundAndSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun stopForegroundAndSelf() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {}
        stopSelf()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Descargas sin conexión",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Progreso de playlists guardadas internamente sin conexión"
                setShowBadge(false)
            }
            notificationManager?.createNotificationChannel(channel)
        }
    }

    private fun buildProgressNotification(dlState: PlaylistDownloadState): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            10,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val cancelIntent = Intent(this, PlaylistDownloadService::class.java).apply {
            action = ACTION_CANCEL_ALL
        }
        val cancelPendingIntent = PendingIntent.getService(
            this,
            11,
            cancelIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val title = if (dlState.activePlaylistName.isNotBlank()) {
            "Descargando \"${dlState.activePlaylistName}\""
        } else {
            "Preparando descarga..."
        }
        val total = dlState.totalTracks.coerceAtLeast(1)
        val trackSub = dlState.currentTrackTitle.takeIf { it.isNotBlank() }
        val text = if (dlState.totalTracks > 0) {
            if (trackSub != null) {
                "${dlState.completedTracks}/${dlState.totalTracks} • $trackSub"
            } else {
                "${dlState.completedTracks}/${dlState.totalTracks} canciones"
            }
        } else {
            "Iniciando cola..."
        }

        val maxProgress = total * 100
        val currentProgress = (dlState.completedTracks * 100 +
            (dlState.currentTrackProgress * 100f).toInt()).coerceIn(0, maxProgress)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentPendingIntent)
            .setProgress(maxProgress, currentProgress, dlState.totalTracks <= 0)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancelar",
                cancelPendingIntent
            )
            .build()
    }
}
