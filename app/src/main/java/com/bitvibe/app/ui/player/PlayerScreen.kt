package com.bitvibe.app.ui.player

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.key
import androidx.compose.ui.input.pointer.util.VelocityTracker
import com.bitvibe.app.ui.glass.Haptic
import com.bitvibe.app.ui.glass.Motion
import com.bitvibe.app.ui.glass.pressClick
import com.bitvibe.app.ui.glass.rememberHaptics
import com.bitvibe.app.ui.glass.rememberSmoothPosition
import com.bitvibe.app.ui.glass.sharedCover
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.bitvibe.app.ui.common.shareSong
import com.bitvibe.app.data.model.AudioFile
import com.bitvibe.app.domain.player.MusicController
import com.bitvibe.app.ui.glass.AmbientBackground
import com.bitvibe.app.ui.glass.GlassIconButton
import com.bitvibe.app.ui.glass.glass
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import kotlin.math.abs

private val Secondary = Color.White.copy(alpha = 0.66f)

/** The playing song's cover colour (animated between songs), or the app accent when there is none. */
@Composable
fun rememberSongAccent(song: AudioFile?, viewModel: PlayerViewModel): Color {
    val fallback = MaterialTheme.colorScheme.primary
    val art by produceState<Int?>(initialValue = null, song?.id) {
        value = song?.let { viewModel.accentColor(it) }
    }
    val target = art?.let { Color(it) } ?: fallback
    val animated by animateColorAsState(target, Motion.tween(600), label = "songAccent")
    return animated
}

/**
 * Full-screen player: the cover floats over a blurred, colour-lit copy of itself, and the controls
 * sit on one glass deck. Swipe down anywhere (or tap the chevron / back) to close it.
 * BeatVibe's practice tools are one tap away on labelled glass buttons that show their state.
 */
@Composable
fun PlayerScreen(
    musicController: MusicController,
    onCollapse: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    val song by musicController.currentSong.collectAsStateWithLifecycle()
    val accent = rememberSongAccent(song, viewModel)
    val levels by produceState<FloatArray?>(initialValue = null, song?.id) {
        value = null
        value = song?.let { viewModel.waveform(it) }
    }
    val keepScreenOn by viewModel.keepScreenOn.collectAsStateWithLifecycle()
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    PlayerContent(musicController = musicController, accent = accent, levels = levels, onCollapse = onCollapse)
}

@Composable
fun PlayerContent(
    musicController: MusicController,
    accent: Color,
    levels: FloatArray?,
    onCollapse: () -> Unit,
    animatedBackdrop: Boolean = true,
) {
    val song by musicController.currentSong.collectAsStateWithLifecycle()
    val isPlaying by musicController.isPlaying.collectAsStateWithLifecycle()
    val loopStart by musicController.loopStart.collectAsStateWithLifecycle()
    val loopEnd by musicController.loopEnd.collectAsStateWithLifecycle()
    val loopMode by musicController.loopMode.collectAsStateWithLifecycle()
    val speed by musicController.playbackSpeed.collectAsStateWithLifecycle()
    val shuffleEnabled by musicController.shuffleModeEnabled.collectAsStateWithLifecycle()
    val repeatMode by musicController.repeatMode.collectAsStateWithLifecycle()
    val queueIndex by musicController.queueIndex.collectAsStateWithLifecycle()
    val queueSize by musicController.queueSize.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var openTool by remember { mutableStateOf<PlayerTool?>(null) }
    var showAddToPlaylist by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    val sleepRemaining = rememberSleepRemaining(musicController)
    val sleepAtEndOfSong by musicController.sleepAtEndOfSong.collectAsStateWithLifecycle()

    val haze = remember { HazeState() }
    val dragY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    // Read only by the seek bar, so the rest of the player doesn't recompose every frame.
    val smoothPosition = rememberSmoothPosition(musicController.currentPosition, isPlaying, speed, song?.duration ?: 0L)
    // Which way the last song change went, so the title slides the same way as the swipe/skip.
    val lastIndex = remember { intArrayOf(queueIndex) }
    val direction = remember(queueIndex) {
        val d = if (queueIndex >= lastIndex[0]) 1 else -1
        lastIndex[0] = queueIndex
        d
    }

    // Swipe down to close, like an iOS card: the card tracks the finger 1:1 (with rubber-band
    // resistance upwards), and on release either keeps the finger's speed into the close, or
    // settles back with that same speed. The gesture lives on an untransformed outer box so the
    // moving card doesn't skew the finger's coordinates.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                var raw = 0f
                detectVerticalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        raw = dragY.value
                        scope.launch { dragY.stop() }
                    },
                    onDragEnd = {
                        val velocity = tracker.calculateVelocity().y
                        scope.launch {
                            val far = dragY.value > 140.dp.toPx()
                            val flick = velocity > 1100.dp.toPx() && dragY.value > 12.dp.toPx()
                            if ((far && velocity > -300f) || flick) {
                                haptics(Haptic.Tick)
                                onCollapse()
                            } else {
                                dragY.animateTo(0f, spring(dampingRatio = 1f, stiffness = 420f), initialVelocity = velocity)
                            }
                        }
                    },
                    onDragCancel = { scope.launch { dragY.animateTo(0f, Motion.settle()) } }
                ) { change, amount ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    raw += amount
                    // Rubber band past the top: progressively harder to pull up.
                    val shown = if (raw >= 0f) raw else -(1f - 1f / (1f + -raw / 600f)) * 120f
                    scope.launch { dragY.snapTo(shown) }
                }
            }
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = dragY.value
                val pull = (dragY.value / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)
                scaleX = 1f - pull * 0.10f
                scaleY = 1f - pull * 0.10f
                shape = RoundedCornerShape((pull * 180).dp)
                clip = pull > 0f
            }
    ) {
        // ── Backdrop (what the glass deck blurs) ──
        Box(modifier = Modifier.fillMaxSize().hazeSource(haze)) {
            AmbientBackground(accent = accent, animated = animatedBackdrop && isPlaying, modifier = Modifier.fillMaxSize())
            // A huge blurred copy of the cover fills the screen with its colours (needs Android 12+).
            // It's blurred beyond recognition, so a small copy looks the same and saves ~10 MB of
            // memory over a full-screen one; battery saver skips the blur pass entirely.
            val lowPower = com.bitvibe.app.ui.glass.LocalLowPower.current
            song?.albumArtUri?.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !lowPower }?.let { art ->
                AsyncImage(
                    model = remember(art) {
                        coil.request.ImageRequest.Builder(context).data(art).size(BACKDROP_ART_PX).build()
                    },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(90.dp)
                        .graphicsLayer { alpha = 0.55f }
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.10f),
                            0.55f to Color.Black.copy(alpha = 0.18f),
                            1f to Color.Black.copy(alpha = 0.55f)
                        )
                    )
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Grab handle: shows the card can be swiped down.
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(width = 40.dp, height = 5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.35f))
            )

            // ── Top bar ─────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(
                    icon = Icons.Filled.KeyboardArrowDown,
                    contentDescription = "Close player",
                    onClick = onCollapse,
                    state = haze,
                    iconSize = 28.dp
                )
                // Balances the two buttons on the right so the title stays centred.
                Spacer(modifier = Modifier.width(52.dp))
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Now Playing",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White
                    )
                    if (queueSize > 1) {
                        Text(
                            "${queueIndex + 1} of $queueSize",
                            style = MaterialTheme.typography.labelMedium,
                            color = Secondary
                        )
                    }
                    val sleepStatus = when {
                        sleepRemaining != null -> "Sleep in ${formatCountdown(sleepRemaining)}"
                        sleepAtEndOfSong -> "Stops after this song"
                        else -> null
                    }
                    if (sleepStatus != null) {
                        Text(sleepStatus, style = MaterialTheme.typography.labelMedium, color = accent)
                    }
                }
                GlassIconButton(
                    icon = Icons.Filled.Bedtime,
                    contentDescription = "Sleep timer",
                    onClick = { showSleepTimer = true },
                    state = haze,
                    tint = if (sleepRemaining != null || sleepAtEndOfSong) accent else Color.White,
                    iconSize = 20.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                GlassIconButton(
                    icon = Icons.Filled.Share,
                    contentDescription = "Share song",
                    onClick = { song?.let { shareSong(context, it) } },
                    state = haze,
                    enabled = song != null,
                    iconSize = 20.dp
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // ── Cover: swipe for previous/next, double-tap to play/pause ──
            CoverArt(
                song = song,
                accent = accent,
                isPlaying = isPlaying,
                onNext = { musicController.skipToNext() },
                onPrevious = { musicController.skipToPrevious() },
                onTogglePlay = { musicController.togglePlayPause() },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            // ── Glass deck: info, seek, transport ──
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glass(RoundedCornerShape(30.dp), haze)
                    .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TrackInfo(song = song, direction = direction, speed = speed, loopMode = loopMode, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(12.dp))
                    GlassIconButton(
                        icon = Icons.AutoMirrored.Filled.QueueMusic,
                        contentDescription = "Queue",
                        onClick = { showQueue = true },
                        state = haze,
                        enabled = song != null,
                        size = 42.dp,
                        iconSize = 22.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    GlassIconButton(
                        icon = Icons.AutoMirrored.Filled.PlaylistAdd,
                        contentDescription = "Add to playlist",
                        onClick = { showAddToPlaylist = true },
                        state = haze,
                        enabled = song != null,
                        size = 42.dp,
                        iconSize = 22.dp
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                WaveSeekBar(
                    levels = levels,
                    positionMs = { smoothPosition.value },
                    durationMs = song?.duration ?: 0L,
                    loopStartMs = loopStart,
                    loopEndMs = loopEnd,
                    loopActive = loopMode,
                    accent = accent,
                    enabled = song != null,
                    onSeek = { musicController.seekTo(it) },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ToggleIcon(
                        icon = Icons.Filled.Shuffle,
                        label = "Shuffle",
                        on = shuffleEnabled,
                        accent = accent,
                        onClick = { musicController.toggleShuffleMode() }
                    )
                    TransportButton(Icons.Filled.SkipPrevious, "Previous song", nudge = -1) { musicController.skipToPrevious() }
                    PlayButton(isPlaying = isPlaying) { musicController.togglePlayPause() }
                    TransportButton(Icons.Filled.SkipNext, "Next song", nudge = 1) { musicController.skipToNext() }
                    ToggleIcon(
                        icon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                        label = when (repeatMode) {
                            Player.REPEAT_MODE_ONE -> "Repeat one"
                            Player.REPEAT_MODE_ALL -> "Repeat all"
                            else -> "Repeat"
                        },
                        on = repeatMode != Player.REPEAT_MODE_OFF,
                        accent = accent,
                        onClick = { musicController.toggleRepeatMode() }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // ── Practice tools: labelled, showing their current state ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val loopStatus = when {
                    loopStart != null && loopEnd != null ->
                        "${formatTime(loopStart!!)}–${formatTime(loopEnd!!)}" + if (loopMode) "" else " · off"
                    loopStart != null -> "A set · tap B"
                    else -> "Off"
                }
                ToolButton(
                    icon = Icons.Filled.Loop,
                    title = "A-B Loop",
                    status = loopStatus,
                    active = loopMode,
                    accent = accent,
                    haze = haze,
                    modifier = Modifier.weight(1f)
                ) { openTool = PlayerTool.Loop }
                ToolButton(
                    icon = Icons.Filled.Speed,
                    title = "Speed",
                    status = if (speed == 1f) "Normal" else "%.2f×".format(speed),
                    active = speed != 1f,
                    accent = accent,
                    haze = haze,
                    modifier = Modifier.weight(1f)
                ) { openTool = PlayerTool.Speed }
                ToolButton(
                    icon = Icons.Filled.GraphicEq,
                    title = "Equalizer",
                    status = "Adjust sound",
                    active = false,
                    accent = accent,
                    haze = haze,
                    modifier = Modifier.weight(1f)
                ) { openTool = PlayerTool.Equalizer }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
    }

    openTool?.let { tool ->
        PlayerToolsSheet(
            musicController = musicController,
            tool = tool,
            accent = accent,
            onToolChange = { openTool = it },
            onDismiss = { openTool = null }
        )
    }

    if (showQueue) {
        QueueSheet(musicController = musicController, accent = accent, onDismiss = { showQueue = false })
    }

    if (showSleepTimer) {
        SleepTimerSheet(musicController = musicController, accent = accent, onDismiss = { showSleepTimer = false })
    }

    val current = song
    if (showAddToPlaylist && current != null) {
        AddToPlaylistDialog(song = current, onDismiss = { showAddToPlaylist = false })
    }
}

@Composable
private fun CoverArt(
    song: AudioFile?,
    accent: Color,
    isPlaying: Boolean,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    // The cover sits back a little while paused and eases forward when playback starts.
    val scale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.86f,
        animationSpec = Motion.tween(520),
        label = "coverScale"
    )
    val shadow by animateDpAsState(if (isPlaying) 36.dp else 16.dp, Motion.tween(520), label = "coverShadow")
    val shape = RoundedCornerShape(26.dp)

    // Gestures sit on the untransformed container, so the moving cover never skews the finger.
    Box(
        modifier = modifier
            .pointerInput(song?.id) {
                val tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = {
                        tracker.resetTracking()
                        scope.launch { offsetX.stop() }
                    },
                    onDragEnd = {
                        val velocity = tracker.calculateVelocity().x
                        scope.launch {
                            val width = size.width.toFloat()
                            val flick = 900.dp.toPx()
                            val goNext = offsetX.value <= -width * 0.25f || (velocity < -flick && offsetX.value < 0f)
                            val goPrev = offsetX.value >= width * 0.25f || (velocity > flick && offsetX.value > 0f)
                            if (goNext || goPrev) {
                                haptics(Haptic.Tick)
                                val out = if (goNext) -width else width
                                // Leave at (at least) the finger's speed, come back in from the far side.
                                offsetX.animateTo(out, tween(170, easing = LinearOutSlowInEasing), initialVelocity = velocity)
                                if (goNext) onNext() else onPrevious()
                                offsetX.snapTo(-out * 0.6f)
                                offsetX.animateTo(0f, Motion.tween(Motion.Standard))
                            } else {
                                offsetX.animateTo(0f, Motion.settle(stiffness = 500f), initialVelocity = velocity)
                            }
                        }
                    },
                    onDragCancel = { scope.launch { offsetX.animateTo(0f, Motion.settle()) } }
                ) { change, dragAmount ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    scope.launch { offsetX.snapTo(offsetX.value + dragAmount) }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    haptics(Haptic.Click)
                    onTogglePlay()
                })
            }
            .semantics { contentDescription = "Album cover. Swipe left or right to change song, double-tap to play or pause" },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                // Square, as large as the free space allows (height-limited on short screens).
                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                .sharedCover(song?.id)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX.value
                    rotationZ = offsetX.value / 90f
                    alpha = 1f - (abs(offsetX.value) / size.width.coerceAtLeast(1f)).coerceIn(0f, 0.7f)
                }
                .shadow(shadow, shape, ambientColor = Color.Black, spotColor = Color.Black)
                .clip(shape)
                // Opaque, so the shadow never shows through the placeholder.
                .background(Color(0xFF1C1C22)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.55f), accent.copy(alpha = 0.12f))))
            )
            Icon(
                Icons.Filled.MusicNote,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.size(96.dp)
            )
            Crossfade(targetState = song?.albumArtUri, animationSpec = Motion.tween(), label = "cover") { art ->
                if (art != null) {
                    AsyncImage(
                        model = art,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackInfo(song: AudioFile?, direction: Int, speed: Float, loopMode: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        // Title + artist slide in from the side the song came from (next: from the right).
        AnimatedContent(
            targetState = song,
            contentKey = { it?.id },
            transitionSpec = {
                (slideInHorizontally(Motion.tween()) { direction * it / 3 } + fadeIn(Motion.tween())) togetherWith
                    (slideOutHorizontally(Motion.tween()) { -direction * it / 3 } + fadeOut(Motion.tween(Motion.Quick))) using
                    SizeTransform(clip = false)
            },
            label = "trackInfo"
        ) { s ->
            Column {
                Text(
                    text = s?.title ?: "Nothing playing",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    color = Color.White,
                    maxLines = 1,
                    // Long titles scroll instead of being cut off.
                    modifier = Modifier.basicMarquee()
                )
                Text(
                    text = s?.let { listOf(it.artist, it.album).filter { t -> t.isNotBlank() }.joinToString(" · ") }
                        ?: "Pick a song from your library",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val tags = buildList {
            song?.path?.substringAfterLast('.', "")?.takeIf { it.isNotBlank() && it.length <= 5 }?.let { add("fmt" to it.uppercase()) }
            if (speed != 1f) add("speed" to "%.2f×".format(speed))
            if (loopMode) add("loop" to "A-B LOOP")
        }
        AnimatedVisibility(
            visible = tags.isNotEmpty(),
            enter = fadeIn(Motion.tween()) + expandVertically(Motion.tween()),
            exit = fadeOut(Motion.tween(Motion.Quick)) + shrinkVertically(Motion.tween())
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .padding(top = 6.dp)
                    .animateContentSize(Motion.tween())
            ) {
                tags.forEach { (id, tag) ->
                    key(id) {
                        Text(
                            tag,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayButton(isPlaying: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .pressClick(pressedScale = 0.88f, haptic = Haptic.Click, onClick = onClick)
            .size(72.dp)
            .shadow(16.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(CircleShape)
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                (fadeIn(Motion.tween(240)) + scaleIn(Motion.tween(240), initialScale = 0.55f)) togetherWith
                    (fadeOut(Motion.tween(150)) + scaleOut(Motion.tween(150), targetScale = 0.55f))
            },
            label = "play"
        ) { playing ->
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Pause" else "Play",
                tint = Color(0xFF111114),
                modifier = Modifier.size(40.dp)
            )
        }
    }
}

/** Previous / next: sinks on press and the arrow nudges the way it skips. */
@Composable
private fun TransportButton(icon: ImageVector, label: String, nudge: Int, onClick: () -> Unit) {
    val scope = rememberCoroutineScope()
    val shift = remember { Animatable(0f) }
    Box(
        modifier = Modifier
            .pressClick(pressedScale = 0.86f, haptic = Haptic.Tick) {
                scope.launch {
                    shift.animateTo(nudge * 8f, Motion.tween(140))
                    shift.animateTo(0f, Motion.tween(320))
                }
                onClick()
            }
            .size(60.dp)
            .clip(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier
                .size(42.dp)
                .graphicsLayer { translationX = shift.value.dp.toPx() }
        )
    }
}

/** Shuffle / repeat: tinted with a dot underneath when on, so the state reads without colour alone. */
@Composable
private fun ToggleIcon(icon: ImageVector, label: String, on: Boolean, accent: Color, onClick: () -> Unit) {
    val tint by animateColorAsState(if (on) accent else Secondary, Motion.tween(), label = "toggleTint")
    val dot by animateFloatAsState(if (on) 1f else 0f, Motion.tween(), label = "toggleDot")
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .pressClick(pressedScale = 0.85f, role = Role.Switch, haptic = Haptic.Tick, onClick = onClick)
            .size(48.dp)
            .clip(CircleShape)
            .semantics { stateDescription = if (on) "On" else "Off" },
        verticalArrangement = Arrangement.Center
    ) {
        Crossfade(targetState = icon, animationSpec = Motion.tween(), label = "toggleIcon") { i ->
            Icon(i, contentDescription = label, tint = tint, modifier = Modifier.size(24.dp))
        }
        Spacer(modifier = Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .size(4.dp)
                .graphicsLayer {
                    scaleX = dot
                    scaleY = dot
                    alpha = dot
                }
                .clip(CircleShape)
                .background(accent)
        )
    }
}

@Composable
private fun ToolButton(
    icon: ImageVector,
    title: String,
    status: String,
    active: Boolean,
    accent: Color,
    haze: HazeState,
    modifier: Modifier = Modifier,
    height: Dp = 62.dp,
    onClick: () -> Unit,
) {
    val tint by animateColorAsState(
        if (active) accent.copy(alpha = 0.32f) else Color(0xFF14141A).copy(alpha = 0.42f),
        Motion.tween(),
        label = "toolTint"
    )
    val iconTint by animateColorAsState(if (active) Color.White else accent, Motion.tween(), label = "toolIcon")
    Row(
        modifier = modifier
            .pressClick(pressedScale = 0.95f, onClick = onClick)
            .height(height)
            .glass(RoundedCornerShape(20.dp), haze, tint = tint)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Column {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // The status rolls up when it changes (e.g. "Off" to "1:04–1:38").
            AnimatedContent(
                targetState = status,
                transitionSpec = {
                    (slideInVertically(Motion.tween()) { it } + fadeIn(Motion.tween())) togetherWith
                        (slideOutVertically(Motion.tween()) { -it } + fadeOut(Motion.tween(Motion.Quick)))
                },
                label = "toolStatus"
            ) { text ->
                Text(
                    text,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) Color.White.copy(alpha = 0.9f) else Secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Size of the cover copy behind the player's blur; more detail is lost in the blur anyway. */
private const val BACKDROP_ART_PX = 160
