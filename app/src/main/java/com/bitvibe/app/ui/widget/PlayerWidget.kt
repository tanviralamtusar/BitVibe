package com.bitvibe.app.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import com.bitvibe.app.MainActivity
import com.bitvibe.app.R
import com.bitvibe.app.data.art.AlbumArt
import com.bitvibe.app.data.model.AudioFile
import com.bitvibe.app.domain.player.MusicController
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The 4×1 home-screen player: cover, title, artist and previous / play-pause / next.
 * The player pushes new state through [PlayerWidget.update]; a freshly placed widget shows the
 * last song it knew about (kept in SharedPreferences) until playback starts.
 */
class PlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val last = PlayerWidget.lastState(context)
        manager.updateAppWidget(appWidgetIds, PlayerWidget.views(context, last.first, last.second, playing = false, art = null))
    }
}

/** Handles the widget's buttons by driving the app's player. */
class PlayerWidgetActionReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WidgetEntryPoint {
        fun musicController(): MusicController
    }

    override fun onReceive(context: Context, intent: Intent) {
        val controller = EntryPointAccessors
            .fromApplication(context.applicationContext, WidgetEntryPoint::class.java)
            .musicController()
        when (intent.action) {
            ACTION_PREVIOUS -> controller.skipToPrevious()
            ACTION_NEXT -> controller.skipToNext()
            ACTION_PLAY_PAUSE -> {
                val wasPlaying = controller.isPlaying.value
                controller.togglePlayPause()
                if (!wasPlaying) {
                    // The app may have just been started for this tap: stay alive until the
                    // player connects, restores the queue and starts (or give up after a while).
                    val pending = goAsync()
                    CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
                        try {
                            withTimeoutOrNull(8_000L) { controller.isPlaying.first { it } }
                        } finally {
                            pending.finish()
                        }
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.bitvibe.app.widget.PLAY_PAUSE"
        const val ACTION_NEXT = "com.bitvibe.app.widget.NEXT"
        const val ACTION_PREVIOUS = "com.bitvibe.app.widget.PREVIOUS"
    }
}

object PlayerWidget {
    private const val PREFS = "player_widget"
    private const val KEY_TITLE = "title"
    private const val KEY_ARTIST = "artist"
    private const val ART_SIZE_PX = 192

    /** Redraws every placed widget for [song]; cheap no-op when none are placed. */
    suspend fun update(context: Context, song: AudioFile?, playing: Boolean) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidgetProvider::class.java))
        if (ids.isEmpty()) return

        val title = song?.title ?: context.getString(R.string.app_name)
        val artist = song?.artist ?: context.getString(R.string.widget_idle)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_TITLE, title)
            .putString(KEY_ARTIST, artist)
            .apply()

        // Text and buttons first, so they never wait on the cover.
        manager.updateAppWidget(ids, views(context, title, artist, playing, art = null))
        val art = song?.albumArtUri?.let { uri ->
            withContext(Dispatchers.IO) {
                try {
                    AlbumArt.load(context, uri, ART_SIZE_PX)
                } catch (e: Exception) {
                    null
                }
            }
        }
        if (art != null) manager.updateAppWidget(ids, views(context, title, artist, playing, art))
    }

    fun lastState(context: Context): Pair<String, String> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return (prefs.getString(KEY_TITLE, null) ?: context.getString(R.string.app_name)) to
            (prefs.getString(KEY_ARTIST, null) ?: context.getString(R.string.widget_idle))
    }

    fun views(context: Context, title: String, artist: String, playing: Boolean, art: Bitmap?): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_player).apply {
            setTextViewText(R.id.widget_title, title)
            setTextViewText(R.id.widget_artist, artist)
            setImageViewResource(R.id.widget_play, if (playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            if (art != null) setImageViewBitmap(R.id.widget_art, art)
            else setImageViewResource(R.id.widget_art, android.R.color.transparent)

            setOnClickPendingIntent(R.id.widget_play, action(context, PlayerWidgetActionReceiver.ACTION_PLAY_PAUSE, 1))
            setOnClickPendingIntent(R.id.widget_next, action(context, PlayerWidgetActionReceiver.ACTION_NEXT, 2))
            setOnClickPendingIntent(R.id.widget_prev, action(context, PlayerWidgetActionReceiver.ACTION_PREVIOUS, 3))
            setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        }

    private fun action(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, PlayerWidgetActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
