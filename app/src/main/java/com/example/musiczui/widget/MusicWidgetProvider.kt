package com.example.musiczui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.musiczui.MainActivity
import com.example.musiczui.PlaybackService
import com.example.musiczui.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Widget espacial minimalista para pantalla de inicio (push-only, sin polling ni consumo en reposo).
 */
class MusicWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        pushSavedState(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PREV, ACTION_PLAY_PAUSE, ACTION_NEXT -> {
                val handled = PlaybackService.handleWidgetAction(intent.action)
                if (!handled) {
                    val launchIntent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }
                    runCatching { context.startActivity(launchIntent) }
                }
            }
        }
    }

    companion object {
        const val ACTION_PREV = "com.example.musiczui.widget.ACTION_PREV"
        const val ACTION_PLAY_PAUSE = "com.example.musiczui.widget.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.example.musiczui.widget.ACTION_NEXT"

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        @Volatile
        private var lastArtKey: String? = null
        @Volatile
        private var lastArtBitmap: Bitmap? = null

        private fun buildActionPendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, MusicWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        private fun applyViews(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            title: String,
            artist: String,
            isPlaying: Boolean,
            artBitmap: Bitmap?
        ) {
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPending = PendingIntent.getActivity(
                context,
                100,
                openAppIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val prevPending = buildActionPendingIntent(context, ACTION_PREV, 101)
            val playPending = buildActionPendingIntent(context, ACTION_PLAY_PAUSE, 102)
            val nextPending = buildActionPendingIntent(context, ACTION_NEXT, 103)

            val views = RemoteViews(context.packageName, R.layout.widget_music_player).apply {
                setTextViewText(R.id.widget_title, title.ifBlank { "Musiczui" })
                setTextViewText(R.id.widget_artist, artist.ifBlank { "Toca para reproducir" })
                setImageViewResource(
                    R.id.widget_btn_play,
                    if (isPlaying) R.drawable.widget_ic_pause else R.drawable.widget_ic_play
                )
                if (artBitmap != null) {
                    setImageViewBitmap(R.id.widget_art, artBitmap)
                } else {
                    setImageViewResource(R.id.widget_art, R.drawable.widget_ic_note)
                }
                setOnClickPendingIntent(R.id.widget_root, openAppPending)
                setOnClickPendingIntent(R.id.widget_text_area, openAppPending)
                setOnClickPendingIntent(R.id.widget_art, openAppPending)
                setOnClickPendingIntent(R.id.widget_btn_prev, prevPending)
                setOnClickPendingIntent(R.id.widget_btn_play, playPending)
                setOnClickPendingIntent(R.id.widget_btn_next, nextPending)
            }
            for (id in ids) {
                manager.updateAppWidget(id, views)
            }
        }

        private fun pushSavedState(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray
        ) {
            val prefs = context.applicationContext.getSharedPreferences("user_ui_state", Context.MODE_PRIVATE)
            val title = prefs.getString("widget_title", "Musiczui") ?: "Musiczui"
            val artist = prefs.getString("widget_artist", "Toca para reproducir") ?: "Toca para reproducir"
            val isPlaying = PlaybackService.isCurrentlyPlaying()
            applyViews(context, manager, ids, title, artist, isPlaying, lastArtBitmap)
        }

        fun updateAllWidgets(
            context: Context,
            title: String,
            artist: String,
            isPlaying: Boolean,
            artworkUri: Uri?
        ) {
            val appCtx = context.applicationContext
            val manager = AppWidgetManager.getInstance(appCtx) ?: return
            val comp = ComponentName(appCtx, MusicWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(comp)
            if (ids.isEmpty()) return

            val prefs = appCtx.getSharedPreferences("user_ui_state", Context.MODE_PRIVATE)
            prefs.edit()
                .putString("widget_title", title)
                .putString("widget_artist", artist)
                .apply()

            val artKey = artworkUri?.toString()?.takeIf { it.isNotBlank() }
            if (artKey == null) {
                lastArtKey = null
                lastArtBitmap = null
                applyViews(appCtx, manager, ids, title, artist, isPlaying, null)
                return
            }

            if (artKey == lastArtKey && lastArtBitmap != null) {
                applyViews(appCtx, manager, ids, title, artist, isPlaying, lastArtBitmap)
                return
            }

            // Actualiza texto/estado de inmediato y resuelve carátula en segundo plano
            applyViews(appCtx, manager, ids, title, artist, isPlaying, null)
            widgetScope.launch {
                val bmp = runCatching {
                    val req = ImageRequest.Builder(appCtx)
                        .data(artworkUri)
                        .size(160)
                        .allowHardware(false)
                        .build()
                    val res = Coil.imageLoader(appCtx).execute(req)
                    (res as? SuccessResult)?.drawable?.let { drw ->
                        (drw as? BitmapDrawable)?.bitmap
                    } ?: if (artworkUri.scheme == "file" || artworkUri.scheme == "content") {
                        appCtx.contentResolver.openInputStream(artworkUri)?.use { input ->
                            BitmapFactory.decodeStream(input)
                        }
                    } else null
                }.getOrNull()
                if (bmp != null) {
                    val scaled = if (bmp.width > 160 || bmp.height > 160) {
                        Bitmap.createScaledBitmap(bmp, 160, 160, true)
                    } else bmp
                    lastArtKey = artKey
                    lastArtBitmap = scaled
                    val freshIds = manager.getAppWidgetIds(comp)
                    if (freshIds.isNotEmpty()) {
                        applyViews(appCtx, manager, freshIds, title, artist, PlaybackService.isCurrentlyPlaying(), scaled)
                    }
                }
            }
        }
    }
}
