package com.bitvibe.app.ui

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bitvibe.app.data.model.AudioFile
import com.bitvibe.app.domain.player.EqBand
import com.bitvibe.app.domain.player.MusicController
import com.bitvibe.app.domain.player.QueueEntry
import com.bitvibe.app.ui.glass.LocalBottomBarInset
import com.bitvibe.app.ui.navigation.Screen
import com.bitvibe.app.ui.player.PlayerContent
import com.bitvibe.app.ui.shell.AppShell
import com.bitvibe.app.ui.theme.BitVibeTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

/**
 * Renders the glass UI to PNGs on the JVM so it can be reviewed without a phone:
 *   ./gradlew :app:testDebugUnitTest --tests '*GlassScreenshotTest*'
 * Images land in app/build/screenshots/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = Application::class)
class GlassScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private val cover: Uri? = File("src/testDebug/resources/screenshots/cover.png").takeIf { it.exists() }?.let { Uri.fromFile(it.absoluteFile) }

    private fun song(id: Long, title: String, artist: String, album: String = "Night Drive", art: Uri? = cover) = AudioFile(
        id = id, title = title, artist = artist, album = album, duration = 214_000L,
        path = "/music/$title.flac", albumArtUri = art, contentUri = Uri.parse("content://media/$id")
    )

    private val levels = FloatArray(96) { i -> (0.25f + 0.65f * abs(sin(i * 0.37f) * sin(i * 0.11f + 1f))).coerceIn(0f, 1f) }

    private fun capture(name: String) {
        // Let Coil decode the cover and springs settle.
        repeat(20) {
            compose.mainClock.advanceTimeBy(100)
            Thread.sleep(60)
        }
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    @Test
    fun shell_withMiniPlayer() {
        val controller = FakeController(song(1, "Golden Hour Static", "Lumen Avenue"), playing = true, position = 81_000L)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BitVibeTheme {
                AppShell(
                    musicController = controller,
                    accent = Color(0xFFE8743B),
                    selectedTab = Screen.Library,
                    onSelectTab = {},
                    onExpandPlayer = {}
                ) { SampleLibrary() }
            }
        }
        capture("shell_library")
    }

    @Test
    fun player_playing() {
        val controller = FakeController(song(1, "Golden Hour Static", "Lumen Avenue"), playing = true, position = 81_000L).apply {
            loopStart.value = 64_000L; loopEnd.value = 98_000L; loopMode.value = true
            playbackSpeed.value = 0.75f; queueIndex.value = 2; queueSize.value = 14
            repeatMode.value = 2
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BitVibeTheme {
                PlayerContent(controller, accent = Color(0xFFE8743B), levels = levels, onCollapse = {}, animatedBackdrop = false)
            }
        }
        capture("player_playing")
    }

    @Test
    fun player_paused_noArt() {
        val controller = FakeController(song(2, "Untitled demo 04", "Unknown artist", album = "", art = null), playing = false, position = 12_000L)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BitVibeTheme {
                PlayerContent(controller, accent = Color(0xFF1ED8B4), levels = levels, onCollapse = {}, animatedBackdrop = false)
            }
        }
        capture("player_paused_noart")
    }
}

/** Stand-in for a tab screen: rows of songs scrolling under the glass bars. */
@androidx.compose.runtime.Composable
private fun SampleLibrary() {
    val rows = listOf(
        "Golden Hour Static" to "Lumen Avenue", "Paper Satellites" to "The Quiet Arcade",
        "Low Tide Radio" to "Mara Ellis", "Neon Pilgrim" to "Kites Over Dhaka", "Glass Harbour" to "Oslo Fields",
        "Slow Bloom" to "Ivy & The Static", "Afterglow FM" to "Lumen Avenue", "Telephone Moon" to "Sora Lane",
        "Velvet Freeway" to "North Arcadia", "Saltwater Hymn" to "Mara Ellis", "Copper Skies" to "Oslo Fields",
    )
    val colors = listOf(0xFFE8743B, 0xFF3BA7E8, 0xFFB23BE8, 0xFF3BE89A, 0xFFE8D23B, 0xFFE83B6A)
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp + LocalBottomBarInset.current)) {
        item {
            Text(
                "Library", style = MaterialTheme.typography.headlineLarge, color = Color.White,
                modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 12.dp)
            )
        }
        items(rows.size) { i ->
            val (title, artist) = rows[i]
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val c = Color(colors[i % colors.size])
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(listOf(c, c.copy(alpha = 0.3f))))
                )
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.Center) {
                    Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Text(artist, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

internal class FakeController(song: AudioFile?, playing: Boolean, position: Long) : MusicController {
    override val isPlaying = MutableStateFlow(playing)
    override val currentSong = MutableStateFlow(song)
    override val playbackSpeed = MutableStateFlow(1f)
    override val loopMode = MutableStateFlow(false)
    override val loopStart = MutableStateFlow<Long?>(null)
    override val loopEnd = MutableStateFlow<Long?>(null)
    override val currentPosition = MutableStateFlow(position)
    override val queueIndex = MutableStateFlow(0)
    override val queueSize = MutableStateFlow(1)
    override val shuffleModeEnabled = MutableStateFlow(false)
    override val repeatMode = MutableStateFlow(0)
    override val equalizerBands = MutableStateFlow<List<EqBand>>(emptyList())
    override fun play(audioFile: AudioFile, queue: List<AudioFile>) {}
    override fun playNext(audioFile: AudioFile) {}
    override fun addToQueue(audioFile: AudioFile) {}
    override fun pause() {}
    override fun stop() {}
    override fun togglePlayPause() {}
    override fun setPlaybackSpeed(speed: Float) {}
    override fun setLoopStart(ms: Long) {}
    override fun setLoopEnd(ms: Long) {}
    override fun clearLoop() {}
    override fun toggleLoopMode() {}
    override fun seekTo(position: Long) {}
    override fun skipToNext() {}
    override fun skipToPrevious() {}
    override fun toggleShuffleMode() {}
    override fun toggleRepeatMode() {}
    override fun setBandLevel(bandId: Int, level: Int) {}
    override val sleepTimerEndsAt = MutableStateFlow<Long?>(null)
    override val sleepAtEndOfSong = MutableStateFlow(false)
    override fun setSleepTimer(minutes: Int) {}
    override fun setSleepAtEndOfSong() {}
    override fun cancelSleepTimer() {}
    override val queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    override fun skipToQueueItem(index: Int) {}
    override fun removeFromQueue(index: Int) {}
    override fun moveQueueItem(from: Int, to: Int) {}
}
