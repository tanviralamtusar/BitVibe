package com.bitvibe.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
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
            BitVibeTheme(amoled = themeMode == SettingsRepository.THEME_BLACK) {
                com.bitvibe.app.ui.common.PermissionWrapper {
                    MainApp(musicController)
                }
                com.bitvibe.app.ui.common.UpdatePrompt(updateManager)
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

@Composable
fun MainApp(musicController: com.bitvibe.app.domain.player.MusicController) {
    val navController = rememberNavController()
    var showPlayerScreen by rememberSaveable { mutableStateOf(false) }
    val playerViewModel: PlayerViewModel = hiltViewModel()
    val song by musicController.currentSong.collectAsStateWithLifecycle()
    val accent = rememberSongAccent(song, playerViewModel)
    val entry by navController.currentBackStackEntryAsState()

    Box(modifier = Modifier.fillMaxSize()) {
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
            onExpandPlayer = { showPlayerScreen = true }
        ) {
            NavHost(
                navController = navController,
                startDestination = Screen.Home.route,
                modifier = Modifier.fillMaxSize()
            ) {
                composable(Screen.Home.route) {
                    com.bitvibe.app.ui.screens.home.HomeScreen(
                        onSettingsClick = {
                            navController.navigate(Screen.Settings.route)
                        }
                    )
                }
                composable(Screen.Explore.route) {
                    com.bitvibe.app.ui.screens.explore.ExploreScreen()
                }
                composable(Screen.YouTube.route) {
                    com.bitvibe.app.ui.screens.youtube.YouTubeScreen()
                }
                composable(Screen.Library.route) {
                    com.bitvibe.app.ui.screens.library.LibraryScreen(
                        onPlaylistClick = { playlistId ->
                            navController.navigate(Screen.PlaylistDetail.createRoute(playlistId))
                        }
                    )
                }
                composable(
                    route = Screen.PlaylistDetail.route,
                    arguments = listOf(navArgument(Screen.PlaylistDetail.ARG_ID) { type = NavType.LongType })
                ) { navEntry ->
                    com.bitvibe.app.ui.screens.playlists.PlaylistDetailScreen(
                        playlistId = navEntry.arguments?.getLong(Screen.PlaylistDetail.ARG_ID) ?: 0L,
                        onBack = { navController.popBackStack() }
                    )
                }
                composable(Screen.Settings.route) {
                    com.bitvibe.app.ui.screens.settings.SettingsScreen()
                }
            }
        }

        // The full player slides up over the shell like a card and is swiped (or backed) away.
        AnimatedVisibility(
            visible = showPlayerScreen && song != null,
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = 380f)) { it } + fadeIn(),
            exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = 500f)) { it } + fadeOut()
        ) {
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
