package com.bitvibe.app.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.bitvibe.app.data.model.AudioFile
import com.bitvibe.app.domain.player.MusicController
import com.bitvibe.app.ui.theme.TextGrey
import kotlin.math.roundToInt

private val ROW_HEIGHT = 64.dp

/**
 * The play queue, in the order it will play. Tap a song to jump to it, ✕ to remove it, and drag
 * the handle to reorder (only with shuffle off, since shuffle decides its own order).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    musicController: MusicController,
    accent: Color,
    onDismiss: () -> Unit
) {
    val queue by musicController.queue.collectAsStateWithLifecycle()
    val currentIndex by musicController.queueIndex.collectAsStateWithLifecycle()
    val shuffle by musicController.shuffleModeEnabled.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val rowPx = with(LocalDensity.current) { ROW_HEIGHT.toPx() }

    // Drag state: the row being dragged (its position in the list) and how far it has moved.
    var dragFrom by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val dragTarget = dragFrom?.let { from ->
        (from + (dragOffset / rowPx).roundToInt()).coerceIn(0, (queue.size - 1).coerceAtLeast(0))
    }

    // Open with the playing song near the top.
    LaunchedEffect(Unit) {
        val pos = queue.indexOfFirst { it.index == currentIndex }
        if (pos > 0) listState.scrollToItem((pos - 1).coerceAtLeast(0))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        com.bitvibe.app.ui.theme.UiScaled {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text("Queue", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    when {
                        queue.isEmpty() -> "Nothing is queued"
                        shuffle -> "${queue.size} songs · shuffled order · turn shuffle off to reorder"
                        else -> "${queue.size} songs · drag ≡ to reorder"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextGrey
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                state = listState,
                userScrollEnabled = dragFrom == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.7f).dp)
            ) {
                itemsIndexed(queue, key = { _, entry -> entry.index }) { pos, entry ->
                    val from = dragFrom
                    val shift = when {
                        from == null || dragTarget == null || pos == from -> 0f
                        pos in (from + 1)..dragTarget -> -rowPx
                        pos in dragTarget until from -> rowPx
                        else -> 0f
                    }
                    QueueRow(
                        song = entry.song,
                        playing = entry.index == currentIndex,
                        accent = accent,
                        canReorder = !shuffle && queue.size > 1,
                        dragging = pos == from,
                        modifier = Modifier
                            .zIndex(if (pos == from) 1f else 0f)
                            .graphicsLayer { translationY = if (pos == from) dragOffset else shift },
                        onClick = { musicController.skipToQueueItem(entry.index) },
                        onRemove = { musicController.removeFromQueue(entry.index) },
                        dragHandle = Modifier.pointerInput(entry.index, pos, queue.size) {
                            detectDragGestures(
                                onDragStart = { dragFrom = pos; dragOffset = 0f },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragOffset += amount.y
                                },
                                onDragEnd = {
                                    // Read the live offset: this handler was created before the drag began.
                                    val target = (pos + (dragOffset / rowPx).roundToInt()).coerceIn(0, queue.size - 1)
                                    // Shuffle is off here, so list positions are queue indexes.
                                    if (target != pos) musicController.moveQueueItem(pos, target)
                                    dragFrom = null
                                    dragOffset = 0f
                                },
                                onDragCancel = {
                                    dragFrom = null
                                    dragOffset = 0f
                                }
                            )
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
    }
}

@Composable
private fun QueueRow(
    song: AudioFile,
    playing: Boolean,
    accent: Color,
    canReorder: Boolean,
    dragging: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    dragHandle: Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .background(
                when {
                    dragging -> MaterialTheme.colorScheme.surfaceVariant
                    playing -> accent.copy(alpha = 0.12f)
                    else -> Color.Transparent
                }
            )
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.MusicNote, null, tint = TextGrey, modifier = Modifier.size(20.dp))
            if (song.albumArtUri != null) {
                AsyncImage(
                    model = song.albumArtUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            if (playing) {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.GraphicEq, "Playing", tint = accent, modifier = Modifier.size(22.dp))
                }
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (playing) FontWeight.Bold else FontWeight.Normal,
                color = if (playing) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = TextGrey,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Filled.Close, "Remove ${song.title} from the queue", tint = TextGrey)
        }
        if (canReorder) {
            Box(modifier = dragHandle.size(44.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.DragHandle, "Drag to reorder", tint = TextGrey)
            }
        }
    }
}
