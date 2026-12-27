package com.bitvibe.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.CompositionLocalProvider
import com.bitvibe.app.ui.glass.LocalRevealClock
import com.bitvibe.app.ui.glass.LocalSharedTransitionScope
import com.bitvibe.app.ui.glass.LocalVisibilityScope
import com.bitvibe.app.ui.glass.Motion
import com.bitvibe.app.ui.glass.rememberRevealClock
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.currentBackStackEntryAsState
import com.bitvibe.app.ui.navigation.tabFor
import com.bitvibe.app.ui.player.PlayerScreen
import com.bitvibe.app.ui.player.PlayerViewModel
import com.bitvibe.app.ui.player.rememberSongAccent
import com.bitvibe.app.ui.shell.AppShell
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bitvibe.app.data.repository.SettingsRepository
import com.bitvibe.app.data.update.UpdateManager
import com.bitvibe.app.ui.navigation.Screen
import com.bitvibe.app.ui.theme.BitVibeTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var musicController: com.bitvibe.app.domain.player.MusicController

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var updateManager: UpdateManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val themeMode by settingsRepository.themeMode
                .collectAsStateWithLifecycle(initialValue = SettingsRepository.THEME_DARK)
            val uiScale by settingsRepository.uiScale.collectAsStateWithLifecycle(initialValue = 1f)
            val batterySaver by settingsRepository.batterySaver.collectAsStateWithLifecycle(initialValue = false)
            val systemPowerSave = com.bitvibe.app.ui.glass.rememberSystemPowerSave()
            val baseDensity = androidx.compose.ui.platform.LocalDensity.current
            // Display size setting: scaling density grows text, icons and spacing together.
            val scaledDensity = androidx.compose.ui.unit.Density(
                density = baseDensity.density * uiScale,
                fontScale = baseDensity.fontScale
            )
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides scaledDensity,
                com.bitvibe.app.ui.theme.LocalScaledDensity provides scaledDensity.takeIf { uiScale != 1f },
                com.bitvibe.app.ui.glass.LocalLowPower provides (batterySaver || systemPowerSave)
            ) {
                BitVibeTheme(amoled = themeMode == SettingsRepository.THEME_BLACK) {
                    com.bitvibe.app.ui.common.PermissionWrapper {
                        MainApp(musicController)
                    }
                    com.bitvibe.app.ui.common.UpdatePrompt(updateManager)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Checks GitHub for a newer release (at most every 30 minutes).
        updateManager.onAppForeground()
    }

    override fun onStop() {
        // A downloaded update that can install silently is applied while the app is in the background.
        updateManager.onAppBackground()
        super.onStop()
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MainApp(musicController: com.bitvibe.app.domain.player.MusicController) {
    val navController = rememberNavController()
    var showPlayerScreen by rememberSaveable { mutableStateOf(false) }
    val playerViewModel: PlayerViewModel = hiltViewModel()
    val song by musicController.currentSong.collectAsStateWithLifecycle()
    val accent = rememberSongAccent(song, playerViewModel)
    val entry by navController.currentBackStackEntryAsState()

    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
      CompositionLocalProvider(LocalSharedTransitionScope provides this) {
        AppShell(
            musicController = musicController,
            accent = accent,
            selectedTab = tabFor(entry?.destination?.route),
            onSelectTab = { screen ->
                navController.navigate(screen.route) {
                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            onExpandPlayer = { showPlayerScreen = true },
            playerOpen = showPlayerScreen
        ) {
            NavHost(
                navController = navController,
                startDestination = Screen.Home.route,
                modifier = Modifier.fillMaxSize(),
                // Tabs: a quick cross-fade with a hint of depth. Pushed pages (Settings, a playlist)
                // slide in from the right and back out the same way.
                enterTransition = {
                    if (isPush(targetState.destination.route)) {
                        slideInHorizontally(Motion.tween(Motion.Emphasized)) { it / 3 } + fadeIn(Motion.tween(Motion.Standard))
                    } else {
                        fadeIn(Motion.tween(Motion.Standard, delayMillis = 60)) + scaleIn(Motion.tween(Motion.Standard), initialScale = 0.985f)
                    }
                },
                exitTransition = {
                    if (isPush(targetState.destination.route)) {
                        slideOutHorizontally(Motion.tween(Motion.Emphasized)) { -it / 8 } + fadeOut(Motion.tween(Motion.Standard))
                    } else {
                        fadeOut(Motion.tween(Motion.Quick))
                    }
                },
                popEnterTransition = {
                    if (isPush(initialState.destination.route)) {
                        slideInHorizontally(Motion.tween(Motion.Emphasized)) { -it / 8 } + fadeIn(Motion.tween(Motion.Standard))
                    } else {
                        fadeIn(Motion.tween(Motion.Standard, delayMillis = 60))
                    }
                },
                popExitTransition = {
                    if (isPush(initialState.destination.route)) {
                        slideOutHorizontally(Motion.tween(Motion.Emphasized)) { it / 3 } + fadeOut(Motion.tween(Motion.Standard))
                    } else {
                        fadeOut(Motion.tween(Motion.Quick))
                    }
                }
            ) {
                composable(Screen.Home.route) {
                  RevealScope {
                    com.bitvibe.app.ui.screens.home.HomeScreen(
                        onSettingsClick = {
                            navController.navigate(Screen.Settings.route)
                        }
                    )
                  }
                }
                composable(Screen.Explore.route) {
                  RevealScope {
                    com.bitvibe.app.ui.screens.explore.ExploreScreen()
                  }
                }
                composable(Screen.YouTube.route) {
                  RevealScope {
                    com.bitvibe.app.ui.screens.youtube.YouTubeScreen()
                  }
                }
                composable(Screen.Library.route) {
                  RevealScope {
                    com.bitvibe.app.ui.screens.library.LibraryScreen(
                        onPlaylistClick = { playlistId ->
                            navController.navigate(Screen.PlaylistDetail.createRoute(playlistId))
                        }
                    )
                  }
                }
                composable(
                    route = Screen.PlaylistDetail.route,
                    arguments = listOf(navArgument(Screen.PlaylistDetail.ARG_ID) { type = NavType.LongType })
                ) { navEntry ->
                  RevealScope {
                    com.bitvibe.app.ui.screens.playlists.PlaylistDetailScreen(
                        playlistId = navEntry.arguments?.getLong(Screen.PlaylistDetail.ARG_ID) ?: 0L,
                        onBack = { navController.popBackStack() }
                    )
                  }
                }
                composable(Screen.Settings.route) {
                  RevealScope {
                    com.bitvibe.app.ui.screens.settings.SettingsScreen()
                  }
                }
            }
        }

        // The full player rises over the shell while the mini player's artwork flies into the
        // big cover (and back on close). Swiped or backed away, it sinks the same way it came.
        AnimatedVisibility(
            visible = showPlayerScreen && song != null,
            enter = slideInVertically(Motion.tween(Motion.Emphasized)) { it / 5 } + fadeIn(Motion.tween(Motion.Standard)),
            exit = slideOutVertically(Motion.tween(Motion.Emphasized)) { it / 4 } + fadeOut(Motion.tween(Motion.Standard))
        ) {
            CompositionLocalProvider(LocalVisibilityScope provides this) {
                // System back collapses the full player instead of leaving the app.
                BackHandler { showPlayerScreen = false }
                PlayerScreen(
                    musicController = musicController,
                    onCollapse = { showPlayerScreen = false },
                    viewModel = playerViewModel
                )
            }
        }
      }
    }
}

private fun isPush(route: String?) = route == Screen.Settings.route || route == Screen.PlaylistDetail.route

/** Gives a screen its own reveal clock, so its rows rise in one after another when it opens. */
@Composable
private fun RevealScope(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalRevealClock provides rememberRevealClock(), content = content)
}
