package com.bitvibe.app.ui

import android.app.Application
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.bitvibe.app.data.model.AudioFile
import com.bitvibe.app.ui.glass.LocalSharedTransitionScope
import com.bitvibe.app.ui.glass.LocalVisibilityScope
import com.bitvibe.app.ui.glass.Motion
import com.bitvibe.app.ui.navigation.Screen
import com.bitvibe.app.ui.player.PlayerContent
import com.bitvibe.app.ui.shell.AppShell
import com.bitvibe.app.ui.theme.BitVibeTheme
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Frame strips of the main transitions, for checking motion frame by frame:
 *   ./gradlew :app:testDebugUnitTest --tests '*MotionFramesTest*'
 * Frames land in app/build/motion/<name>/<ms>.png.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = Application::class)
class MotionFramesTest {

    @get:Rule
    val compose = createComposeRule()

    private val cover = File("src/testDebug/resources/screenshots/cover.png").takeIf { it.exists() }?.let { Uri.fromFile(it.absoluteFile) }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun openPlayer() {
        val song = AudioFile(1, "Golden Hour Static", "Lumen Avenue", "Night Drive", 214_000L, "/m/a.flac", cover, Uri.parse("content://m/1"))
        val controller = FakeController(song, playing = true, position = 81_000L)
        var open by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BitVibeTheme {
                // Mirrors MainApp: shell + player overlay inside one shared-transition layout.
                SharedTransitionLayout(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                        AppShell(controller, Color(0xFFE8743B), Screen.Library, {}, { open = true }, playerOpen = open) {
                            Box(Modifier.fillMaxSize()) { SampleLibraryForMotion() }
                        }
                        AnimatedVisibility(
                            visible = open,
                            enter = slideInVertically(Motion.tween(Motion.Emphasized)) { it / 5 } + fadeIn(Motion.tween(Motion.Standard)),
                            exit = slideOutVertically(Motion.tween(Motion.Emphasized)) { it / 4 } + fadeOut(Motion.tween(Motion.Standard))
                        ) {
                            CompositionLocalProvider(LocalVisibilityScope provides this) {
                                PlayerContent(controller, Color(0xFFE8743B), null, onCollapse = { open = false }, animatedBackdrop = false)
                            }
                        }
                    }
                }
            }
        }
        // Let the cover image load before anything moves.
        repeat(15) { compose.mainClock.advanceTimeBy(100); Thread.sleep(60) }
        open = true
        strip("open_player")
        open = false
        strip("close_player")
    }

    private fun strip(name: String) {
        var t = 0
        while (t <= 560) {
            compose.onRoot().captureRoboImage("build/motion/$name/${"%03d".format(t)}.png")
            compose.mainClock.advanceTimeBy(40)
            t += 40
        }
        compose.mainClock.advanceTimeBy(600)
    }
}

@androidx.compose.runtime.Composable
private fun SampleLibraryForMotion() {
    androidx.compose.material3.Text(
        "Library",
        style = androidx.compose.material3.MaterialTheme.typography.headlineLarge,
        color = Color.White,
        modifier = Modifier.fillMaxSize()
    )
}
