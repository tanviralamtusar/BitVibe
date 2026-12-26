package com.bitvibe.app.ui.common

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import coil.compose.AsyncImage
import com.bitvibe.app.data.model.AudioFile
import com.bitvibe.app.domain.player.MusicController
import com.bitvibe.app.ui.player.AddToPlaylistDialog
import com.bitvibe.app.ui.theme.BitVibeCyan
import com.bitvibe.app.ui.theme.TextGrey
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject

/** An extra row a screen adds to the song menu, such as "Remove from playlist". */
data class SongAction(
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

@HiltViewModel
class SongActionsViewModel @Inject constructor(
    private val musicController: MusicController
) : ViewModel() {
    fun playNext(song: AudioFile) = musicController.playNext(song)
    fun addToQueue(song: AudioFile) = musicController.addToQueue(song)
}

/** The "⋮" button at the end of a song row. */
@Composable
fun SongMenuButton(song: AudioFile, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(Icons.Filled.MoreVert, contentDescription = "More options for ${song.title}", tint = TextGrey)
    }
}

private enum class SongPanel { Menu, AddToPlaylist, Info }

/**
 * What you can do with one song: play it next, queue it, add it to a playlist, share it, or see
 * its details. Opened from a row's "⋮" button or by long-pressing the row.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongActionsSheet(
    song: AudioFile,
    onDismiss: () -> Unit,
    extraActions: List<SongAction> = emptyList(),
    viewModel: SongActionsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    // The playlist and info dialogs replace the sheet, so closing either closes the whole menu.
    var panel by remember(song.id) { mutableStateOf(SongPanel.Menu) }

    when (panel) {
        SongPanel.AddToPlaylist -> AddToPlaylistDialog(song = song, onDismiss = onDismiss)
        SongPanel.Info -> SongInfoDialog(song = song, onDismiss = onDismiss)
        SongPanel.Menu -> ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
        com.bitvibe.app.ui.theme.UiScaled {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
                    .navigationBarsPadding()
            ) {
                SongHeader(song)
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                ActionRow(Icons.Filled.SkipNext, "Play next") {
                    viewModel.playNext(song)
                    Toast.makeText(context, "Playing next", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
                ActionRow(Icons.Outlined.QueueMusic, "Add to queue") {
                    viewModel.addToQueue(song)
                    Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                    onDismiss()
                }
                ActionRow(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") {
                    panel = SongPanel.AddToPlaylist
                }
                ActionRow(Icons.Filled.Share, "Share") {
                    shareSong(context, song)
                    onDismiss()
                }
                ActionRow(Icons.Outlined.Info, "Song info") {
                    panel = SongPanel.Info
                }
                extraActions.forEach { action ->
                    ActionRow(action.icon, action.label, action.destructive) {
                        action.onClick()
                        onDismiss()
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun SongHeader(song: AudioFile) {
    Row(
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.MusicNote, null, tint = TextGrey, modifier = Modifier.size(22.dp))
            if (song.albumArtUri != null) {
                AsyncImage(
                    model = song.albumArtUri,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                song.artist,
                style = MaterialTheme.typography.bodyMedium,
                color = TextGrey,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (destructive) color else TextGrey)
        Spacer(modifier = Modifier.width(20.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

@Composable
private fun SongInfoDialog(song: AudioFile, onDismiss: () -> Unit) {
    val file = song.path.takeIf { it.isNotBlank() }?.let { File(it) }
    val details = listOfNotNull(
        "Title" to song.title,
        "Artist" to song.artist,
        song.album.takeIf { it.isNotBlank() }?.let { "Album" to it },
        "Length" to formatDuration(song.duration),
        file?.extension?.takeIf { it.isNotBlank() }?.let { "Format" to it.uppercase() },
        file?.takeIf { it.exists() }?.let { "Size" to formatSize(it.length()) },
        file?.let { "Location" to it.path }
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        title = { Text("Song info", color = MaterialTheme.colorScheme.onSurface) },
        text = {
            Column {
                details.forEach { (label, value) ->
                    Text(label, style = MaterialTheme.typography.labelMedium, color = TextGrey)
                    Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", color = BitVibeCyan) }
        }
    )
}

private fun formatDuration(ms: Long): String {
    if (ms <= 0) return "Unknown"
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

private fun formatSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1) "%.1f MB".format(mb) else "${bytes / 1024} KB"
}

/** Shares the audio file itself, with "Title — Artist" as text for apps that only take text. */
fun shareSong(context: Context, song: AudioFile) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "audio/*"
        putExtra(Intent.EXTRA_STREAM, song.contentUri)
        putExtra(Intent.EXTRA_TEXT, "${song.title} — ${song.artist}")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(intent, "Share song"))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No app available to share", Toast.LENGTH_SHORT).show()
    }
}
