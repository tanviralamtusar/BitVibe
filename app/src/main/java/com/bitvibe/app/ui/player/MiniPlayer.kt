package com.bitvibe.app.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.bitvibe.app.domain.player.MusicController
import com.bitvibe.app.ui.glass.Haptic
import com.bitvibe.app.ui.glass.Motion
import com.bitvibe.app.ui.glass.glass
import com.bitvibe.app.ui.glass.pressClick
import com.bitvibe.app.ui.glass.rememberSmoothPosition
import com.bitvibe.app.ui.glass.sharedCover

/**
 * Floating glass "now playing" capsule above the tab bar. Tap it (or swipe it up) to open the
 * full player: its artwork flies up into the big cover. Play/pause and next work in place.
 * A new song slides up into place; the progress hairline glides at display rate.
 */
@Composable
fun MiniPlayer(
    musicController: MusicController,
    onExpand: () -> Unit,
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    val currentSong by musicController.currentSong.collectAsStateWithLifecycle()
    val isPlaying by musicController.isPlaying.collectAsStateWithLifecycle()
    val reported by musicController.currentPosition.collectAsStateWithLifecycle()
    val speed by musicController.playbackSpeed.collectAsStateWithLifecycle()

    val song = currentSong ?: return
    val position by rememberSmoothPosition(reported, isPlaying, speed, song.duration)
    val shape = RoundedCornerShape(24.dp)

    Row(
        modifier = modifier
            .pressClick(pressedScale = 0.97f, role = null, onClickLabel = "Open player", onClick = onExpand)
            .fillMaxWidth()
            .height(64.dp)
            .glass(shape)
            .drawWithContent {
                drawContent()
                // Progress hairline along the bottom, inset to follow the rounded corners.
                val progress = (position.toFloat() / song.duration.coerceAtLeast(1L)).coerceIn(0f, 1f)
                val y = size.height - 2.dp.toPx()
                val start = 22.dp.toPx()
                val end = size.width - 22.dp.toPx()
                drawLine(Color.White.copy(alpha = 0.12f), Offset(start, y), Offset(end, y), 2.5.dp.toPx(), StrokeCap.Round)
                drawLine(accent, Offset(start, y), Offset(start + (end - start) * progress, y), 2.5.dp.toPx(), StrokeCap.Round)
            }
            .semantics { onClick(label = "Open player") { onExpand(); true } }
            .pointerInput(Unit) {
                var dragged = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = { if (dragged < -24.dp.toPx()) onExpand() }
                ) { change, amount ->
                    change.consume()
                    dragged += amount
                }
            }
            .padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .sharedCover(song.id)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF1C1C22)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(22.dp))
            AnimatedContent(
                targetState = song.albumArtUri,
                transitionSpec = { fadeIn(Motion.tween()) togetherWith fadeOut(Motion.tween()) },
                label = "miniArt"
            ) { art ->
                if (art != null) {
                    AsyncImage(
                        model = art,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Box(Modifier.fillMaxSize())
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Title and artist slide up together when the song changes.
        AnimatedContent(
            targetState = song,
            contentKey = { it.id },
            transitionSpec = {
                (slideInVertically(Motion.tween()) { it / 2 } + fadeIn(Motion.tween())) togetherWith
                    (slideOutVertically(Motion.tween()) { -it / 2 } + fadeOut(Motion.tween(Motion.Quick))) using
                    SizeTransform(clip = false)
            },
            modifier = Modifier.weight(1f),
            label = "miniText"
        ) { s ->
            Column {
                Text(
                    text = s.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = s.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 48dp touch targets for the two inline controls.
        Box(
            modifier = Modifier
                .pressClick(pressedScale = 0.82f, haptic = Haptic.Click) { musicController.togglePlayPause() }
                .size(48.dp)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (fadeIn(Motion.tween(220)) + scaleIn(Motion.tween(220), initialScale = 0.7f)) togetherWith
                        (fadeOut(Motion.tween(140)) + scaleOut(Motion.tween(140), targetScale = 0.7f))
                },
                label = "miniPlay"
            ) { playing ->
                Icon(
                    if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = if (playing) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .pressClick(pressedScale = 0.82f, haptic = Haptic.Tick) { musicController.skipToNext() }
                .size(48.dp)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.SkipNext, contentDescription = "Next song", tint = Color.White, modifier = Modifier.size(28.dp))
        }
    }
}
