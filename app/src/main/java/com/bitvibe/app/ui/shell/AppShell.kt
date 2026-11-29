package com.bitvibe.app.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitvibe.app.domain.player.MusicController
import com.bitvibe.app.ui.glass.AmbientBackground
import com.bitvibe.app.ui.glass.LocalBottomBarInset
import com.bitvibe.app.ui.glass.LocalHazeState
import com.bitvibe.app.ui.glass.LocalVisibilityScope
import com.bitvibe.app.ui.glass.Motion
import com.bitvibe.app.ui.navigation.GlassTabBar
import com.bitvibe.app.ui.navigation.Screen
import com.bitvibe.app.ui.player.MiniPlayer
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

private val BarHeight = 64.dp
private val BarGap = 8.dp
private val BarBottomMargin = 10.dp

/**
 * The tab screens drawn over the ambient colour field, with the mini player and tab bar floating
 * on top as glass. Content scrolls underneath the bars (screens pad by [LocalBottomBarInset]).
 */
@Composable
fun AppShell(
    musicController: MusicController,
    accent: Color,
    selectedTab: Screen?,
    onSelectTab: (Screen) -> Unit,
    onExpandPlayer: () -> Unit,
    playerOpen: Boolean = false,
    content: @Composable () -> Unit,
) {
    val haze = remember { HazeState() }
    val song by musicController.currentSong.collectAsStateWithLifecycle()
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val barsHeight = BarHeight + BarBottomMargin + (if (song != null) BarHeight + BarGap else 0.dp)

    Box(modifier = Modifier.fillMaxSize()) {
        AmbientBackground(
            accent = accent,
            intensity = 0.75f,
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(haze)
        ) {
            // Glass inside the screens must not sample the layer it is drawn into.
            CompositionLocalProvider(
                LocalHazeState provides null,
                LocalBottomBarInset provides barsHeight + navBar + 12.dp,
            ) {
                Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) { content() }
            }
        }

        // Soft fade so text scrolling down to the bars dims before it slides under the glass.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(barsHeight + navBar + 24.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f))
                    )
                )
        )

        CompositionLocalProvider(LocalHazeState provides haze) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = BarBottomMargin),
                verticalArrangement = Arrangement.spacedBy(BarGap)
            ) {
                // Stays in the layout while the full player is open (only fades), so the cover can
                // fly between the two and the tab bar never jumps.
                AnimatedVisibility(
                    visible = song != null,
                    enter = fadeIn(Motion.tween()) + expandVertically(Motion.tween(), expandFrom = Alignment.Bottom),
                    exit = fadeOut(Motion.tween(Motion.Quick)) + shrinkVertically(Motion.tween(), shrinkTowards = Alignment.Bottom)
                ) {
                    AnimatedVisibility(
                        visible = !playerOpen,
                        enter = fadeIn(Motion.tween(Motion.Standard, delayMillis = 120)),
                        exit = fadeOut(Motion.tween(Motion.Quick))
                    ) {
                        CompositionLocalProvider(LocalVisibilityScope provides this) {
                            MiniPlayer(musicController = musicController, onExpand = onExpandPlayer, accent = accent)
                        }
                    }
                }
                GlassTabBar(selected = selectedTab, onSelect = onSelectTab)
            }
        }
    }
}
