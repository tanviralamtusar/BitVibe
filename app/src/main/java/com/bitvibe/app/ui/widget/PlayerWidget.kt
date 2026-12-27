package com.bitvibe.app.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import androidx.media3.common.Player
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
 * The 4×1 home-screen player: round cover, title, a "12/340" queue chip with artist and album,
 * and repeat / previous / back 10 s / play-pause / forward 10 s / next / shuffle.
 * The player pushes new state through [PlayerWidget.update]; a freshly placed widget shows the
 * last song it knew about (kept in SharedPreferences) until playback starts.
 */
class PlayerWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        manager.updateAppWidget(appWidgetIds, PlayerWidget.views(context, PlayerWidget.lastState(context), art = null))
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
            ACTION_REPEAT -> controller.toggleRepeatMode()
            ACTION_SHUFFLE -> controller.toggleShuffleMode()
            ACTION_REWIND -> controller.seekTo((controller.currentPosition.value - SEEK_STEP_MS).coerceAtLeast(0L))
            ACTION_FORWARD -> {
                val duration = controller.currentSong.value?.duration ?: 0L
                val target = controller.currentPosition.value + SEEK_STEP_MS
                if (duration <= 0L || target < duration) controller.seekTo(target) else controller.skipToNext()
            }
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
        const val ACTION_REPEAT = "com.bitvibe.app.widget.REPEAT"
        const val ACTION_SHUFFLE = "com.bitvibe.app.widget.SHUFFLE"
        const val ACTION_REWIND = "com.bitvibe.app.widget.REWIND"
        const val ACTION_FORWARD = "com.bitvibe.app.widget.FORWARD"
        private const val SEEK_STEP_MS = 10_000L
    }
}

/** Everything the widget shows apart from the cover. */
data class WidgetState(
    val title: String,
    val subtitle: String,
    /** "12/340", or null when there's no queue. */
    val position: String?,
    val playing: Boolean,
    val repeatMode: Int,
    val shuffle: Boolean
)

object PlayerWidget {
    private const val PREFS = "player_widget"
    private const val KEY_TITLE = "title"
    private const val KEY_ARTIST = "artist"
    private const val ART_SIZE_PX = 192
    private const val ALPHA_ON = 255
    private const val ALPHA_OFF = 115

    // The cover of the current song, so a shuffle or repeat tap doesn't decode it again.
    @Volatile private var cachedArt: Pair<Long, Bitmap?>? = null

    /** Redraws every placed widget; cheap no-op when none are placed. */
    suspend fun update(
        context: Context,
        song: AudioFile?,
        playing: Boolean,
        queueIndex: Int,
        queueSize: Int,
        repeatMode: Int,
        shuffle: Boolean
    ) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, PlayerWidgetProvider::class.java))
        if (ids.isEmpty()) return

        val title = song?.title ?: context.getString(R.string.app_name)
        val subtitle = song?.let { s -> listOf(s.artist, s.album).filter { it.isNotBlank() }.joinToString(" – ") }
            ?: context.getString(R.string.widget_idle)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_TITLE, title)
            .putString(KEY_ARTIST, subtitle)
            .apply()
        val state = WidgetState(
            title = title,
            subtitle = subtitle,
            position = if (song != null && queueSize > 0) "${queueIndex + 1}/$queueSize" else null,
            playing = playing,
            repeatMode = repeatMode,
            shuffle = shuffle
        )

        val songId = song?.id
        val artUri = song?.albumArtUri
        val cached = cachedArt?.takeIf { songId != null && it.first == songId }
        if (cached != null || songId == null || artUri == null) {
            manager.updateAppWidget(ids, views(context, state, cached?.second))
            return
        }
        // Text and buttons first, so they never wait on the cover.
        manager.updateAppWidget(ids, views(context, state, art = null))
        val art = withContext(Dispatchers.IO) {
            try {
                AlbumArt.load(context, artUri, ART_SIZE_PX)?.let(::circleCrop)
            } catch (e: Exception) {
                null
            }
        }
        cachedArt = songId to art
        if (art != null) manager.updateAppWidget(ids, views(context, state, art))
    }

    fun lastState(context: Context): WidgetState {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WidgetState(
            title = prefs.getString(KEY_TITLE, null) ?: context.getString(R.string.app_name),
            subtitle = prefs.getString(KEY_ARTIST, null) ?: context.getString(R.string.widget_idle),
            position = null,
            playing = false,
            repeatMode = Player.REPEAT_MODE_OFF,
            shuffle = false
        )
    }

    fun views(context: Context, state: WidgetState, art: Bitmap?): RemoteViews =
        RemoteViews(context.packageName, R.layout.widget_player).apply {
            setTextViewText(R.id.widget_title, state.title)
            setTextViewText(R.id.widget_artist, state.subtitle)
            if (state.position != null) {
                setTextViewText(R.id.widget_position, state.position)
                setViewVisibility(R.id.widget_position, View.VISIBLE)
            } else {
                setViewVisibility(R.id.widget_position, View.GONE)
            }
            setImageViewResource(R.id.widget_play, if (state.playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            setImageViewResource(
                R.id.widget_repeat,
                if (state.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_widget_repeat_one else R.drawable.ic_widget_repeat
            )
            setInt(R.id.widget_repeat, "setImageAlpha", if (state.repeatMode == Player.REPEAT_MODE_OFF) ALPHA_OFF else ALPHA_ON)
            setInt(R.id.widget_shuffle, "setImageAlpha", if (state.shuffle) ALPHA_ON else ALPHA_OFF)
            if (art != null) setImageViewBitmap(R.id.widget_art, art)
            else setImageViewResource(R.id.widget_art, android.R.color.transparent)

            setOnClickPendingIntent(R.id.widget_play, action(context, PlayerWidgetActionReceiver.ACTION_PLAY_PAUSE, 1))
            setOnClickPendingIntent(R.id.widget_next, action(context, PlayerWidgetActionReceiver.ACTION_NEXT, 2))
            setOnClickPendingIntent(R.id.widget_prev, action(context, PlayerWidgetActionReceiver.ACTION_PREVIOUS, 3))
            setOnClickPendingIntent(R.id.widget_repeat, action(context, PlayerWidgetActionReceiver.ACTION_REPEAT, 4))
            setOnClickPendingIntent(R.id.widget_shuffle, action(context, PlayerWidgetActionReceiver.ACTION_SHUFFLE, 5))
            setOnClickPendingIntent(R.id.widget_rewind, action(context, PlayerWidgetActionReceiver.ACTION_REWIND, 6))
            setOnClickPendingIntent(R.id.widget_forward, action(context, PlayerWidgetActionReceiver.ACTION_FORWARD, 7))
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

    /** Widgets can't clip views to a circle on every Android version, so the cover is made round. */
    private fun circleCrop(source: Bitmap): Bitmap {
        val size = minOf(source.width, source.height)
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(android.graphics.Matrix().apply {
                    setTranslate(-(source.width - size) / 2f, -(source.height - size) / 2f)
                })
            }
        }
        Canvas(out).drawCircle(size / 2f, size / 2f, size / 2f, paint)
        return out
    }

    private fun action(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, PlayerWidgetActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
}
