package com.bitvibe.app.ui.screens.youtube

import com.bitvibe.app.ui.glass.LocalBottomBarInset
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.bitvibe.app.data.youtube.DownloadEntry
import com.bitvibe.app.data.youtube.DownloadStatus
import com.bitvibe.app.data.youtube.YouTubeVideo
import com.bitvibe.app.ui.player.PillButton
import com.bitvibe.app.ui.theme.BitVibeCyan
import com.bitvibe.app.ui.theme.TextGrey
import com.bitvibe.app.ui.theme.TextMuted
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.options.IFramePlayerOptions
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView

private enum class YouTubeTab(val label: String) {
    Results("Results"), Channel("Channel"), Favorites("Favorites"), Downloads("Downloads")
}

/**
 * YouTube search and playback through YouTube's official embedded player. Per YouTube's terms the
 * player stays visible, keeps YouTube's ads and controls, and stops when you leave the app or the
 * tab. The download button saves a track's audio to Music/BeatVibe (via NewPipeExtractor), after
 * which it plays in BeatVibe's own player like any other song.
 */
@Composable
fun YouTubeScreen(viewModel: YouTubeViewModel = hiltViewModel()) {
    val search by viewModel.search.collectAsStateWithLifecycle()
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val channelVideos by viewModel.channelVideos.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val downloads by viewModel.downloads.collectAsStateWithLifecycle()
    val withStoragePermission = rememberStoragePermissionGate()
    val onDownload: (YouTubeVideo) -> Unit = { video -> withStoragePermission { viewModel.download(video) } }
    var query by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(YouTubeTab.Results) }
    val focusManager = LocalFocusManager.current

    // Show the channel's other videos as soon as one is picked; fall back when the player closes.
    LaunchedEffect(selected?.id) {
        if (selected == null && tab == YouTubeTab.Channel) tab = YouTubeTab.Results
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        // ── Header ──────────────────────────────────
        Row(
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.OndemandVideo, contentDescription = null, tint = BitVibeCyan, modifier = Modifier.size(30.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text("YouTube", style = MaterialTheme.typography.headlineLarge, color = BitVibeCyan)
        }

        // ── Player (official embed, always visible while playing) ──
        selected?.let { video ->
            Box(
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
            ) {
                YouTubeEmbed(
                    videoId = video.id,
                    onPlaying = viewModel::onYouTubePlaybackStarted,
                    modifier = Modifier.fillMaxSize()
                )
            }
            val isFavorite = favorites.any { it.id == video.id }
            Row(
                modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        video.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(video.channelTitle, style = MaterialTheme.typography.bodySmall, color = TextGrey, maxLines = 1)
                }
                DownloadButton(
                    status = downloads[video.id]?.status,
                    onDownload = { onDownload(video) },
                    onCancel = { viewModel.cancelDownload(video.id) }
                )
                IconButton(onClick = { viewModel.toggleFavorite(video, isFavorite) }) {
                    Icon(
                        if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = if (isFavorite) "Remove from favorites" else "Add to favorites",
                        tint = if (isFavorite) BitVibeCyan else TextGrey
                    )
                }
                IconButton(onClick = viewModel::closePlayer) {
                    Icon(Icons.Filled.Close, contentDescription = "Close video", tint = TextGrey)
                }
            }
        }

        // ── Search / paste a link ───────────────────
        val isLink = remember(query) { viewModel.isYouTubeLink(query) }
        val submit: () -> Unit = {
            if (isLink) {
                val link = query
                withStoragePermission { viewModel.downloadLink(link) }
                query = ""
                tab = YouTubeTab.Downloads
            } else if (viewModel.isConfigured) {
                viewModel.search(query)
                tab = YouTubeTab.Results
            }
            focusManager.clearFocus()
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = {
                Text(
                    if (viewModel.isConfigured) "Search YouTube or paste a link" else "Paste a YouTube link to download",
                    color = TextMuted
                )
            },
            leadingIcon = {
                Icon(
                    if (isLink) Icons.Outlined.Link else Icons.Outlined.Search,
                    contentDescription = null,
                    tint = if (isLink) BitVibeCyan else TextGrey
                )
            },
            trailingIcon = {
                if (isLink) {
                    IconButton(onClick = submit) {
                        Icon(Icons.Outlined.Download, contentDescription = "Download this link", tint = BitVibeCyan)
                    }
                }
            },
            supportingText = if (isLink) {
                { Text("Press enter or ⬇ to download this song's audio", color = TextGrey) }
            } else {
                null
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = if (isLink) ImeAction.Done else ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit() }, onDone = { submit() }),
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedBorderColor = BitVibeCyan,
                unfocusedBorderColor = Color.Transparent,
                cursorColor = BitVibeCyan
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        )

        // ── Tabs ────────────────────────────────────
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            YouTubeTab.entries
                .filter { it != YouTubeTab.Channel || selected != null }
                .forEach { t ->
                    PillButton(
                        text = t.label,
                        active = t == tab,
                        accent = BitVibeCyan,
                        modifier = Modifier.weight(1f),
                        onClick = { tab = t }
                    )
                }
        }

        // ── List ────────────────────────────────────
        val videos = when (tab) {
            YouTubeTab.Results -> search.videos
            YouTubeTab.Channel -> channelVideos
            YouTubeTab.Favorites -> favorites
            YouTubeTab.Downloads -> emptyList()
        }
        LazyColumn(
            contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp + LocalBottomBarInset.current),
            modifier = Modifier.weight(1f)
        ) {
            if (tab == YouTubeTab.Downloads) {
                downloadsList(
                    entries = downloads.values.reversed(),
                    onPlay = viewModel::playDownloaded,
                    onRetry = { entry -> withStoragePermission { viewModel.downloadLink("https://music.youtube.com/watch?v=${entry.id}") } },
                    onRemove = { entry -> viewModel.cancelDownload(entry.id) },
                    onClearFinished = viewModel::clearFinishedDownloads
                )
            } else if (!viewModel.isConfigured) {
                item { NotConfiguredNotice() }
            } else if (videos.isEmpty()) {
                item {
                    EmptyText(
                        when {
                            tab == YouTubeTab.Results && search.loading -> null
                            tab == YouTubeTab.Results && search.error != null -> search.error
                            tab == YouTubeTab.Results && !search.searched -> "Search for a song, artist or album."
                            tab == YouTubeTab.Results -> "No results for \"${search.query}\"."
                            tab == YouTubeTab.Channel -> "Loading more from this channel…"
                            else -> "Tap ♡ on a video to save it here."
                        }
                    )
                }
            }
            items(videos, key = { "${tab.name}:${it.id}" }) { video ->
                VideoRow(
                    video = video,
                    playing = video.id == selected?.id,
                    downloadStatus = downloads[video.id]?.status,
                    onClick = { viewModel.select(video) },
                    onDownload = { onDownload(video) },
                    onCancelDownload = { viewModel.cancelDownload(video.id) }
                )
            }
            if (tab == YouTubeTab.Results && search.videos.isNotEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        when {
                            search.loading -> CircularProgressIndicator(color = BitVibeCyan, modifier = Modifier.size(28.dp))
                            search.error != null -> Text(search.error!!, color = TextGrey, style = MaterialTheme.typography.bodySmall)
                            search.nextPageToken != null -> TextButton(onClick = viewModel::loadMore) {
                                Text("Load more", color = BitVibeCyan)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * YouTube's IFrame player. Pauses when the app goes to the background and is released with the
 * screen. If YouTube refuses to play a video here, says why and offers to open it in YouTube.
 */
@Composable
private fun YouTubeEmbed(videoId: String, onPlaying: () -> Unit, modifier: Modifier = Modifier) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    var player by remember { mutableStateOf<YouTubePlayer?>(null) }
    val currentOnPlaying by rememberUpdatedState(onPlaying)
    val playerError = remember { mutableStateOf<PlayerConstants.PlayerError?>(null) }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                YouTubePlayerView(viewContext).apply {
                    enableAutomaticInitialization = false
                    // Ties the player to the activity: it pauses on stop (no background play).
                    lifecycleOwner.lifecycle.addObserver(this)
                    initialize(
                        object : AbstractYouTubePlayerListener() {
                            override fun onReady(youTubePlayer: YouTubePlayer) {
                                player = youTubePlayer
                            }

                            override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                                if (state == PlayerConstants.PlayerState.PLAYING) {
                                    playerError.value = null
                                    currentOnPlaying()
                                }
                            }

                            override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
                                playerError.value = error
                            }
                        },
                        // The builder sends the app's package name as the embed origin; YouTube
                        // rejects embeds without one ("Video player configuration error").
                        IFramePlayerOptions.Builder(viewContext).controls(1).fullscreen(0).build()
                    )
                }
            },
            onRelease = { view ->
                lifecycleOwner.lifecycle.removeObserver(view)
                view.release()
            }
        )

        playerError.value?.let { e ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    when (e) {
                        PlayerConstants.PlayerError.VIDEO_NOT_PLAYABLE_IN_EMBEDDED_PLAYER ->
                            "The owner doesn't allow this video to play outside YouTube."
                        PlayerConstants.PlayerError.VIDEO_NOT_FOUND -> "This video is private or was removed."
                        PlayerConstants.PlayerError.REQUEST_MISSING_HTTP_REFERER ->
                            "YouTube rejected the player (configuration error)."
                        else -> "YouTube couldn't play this video."
                    },
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium
                )
                TextButton(onClick = {
                    val intent = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse("https://www.youtube.com/watch?v=$videoId")
                    )
                    runCatching { context.startActivity(intent) }
                }) {
                    Text("Open in YouTube", color = BitVibeCyan)
                }
            }
        }
    }

    LaunchedEffect(videoId) { playerError.value = null }

    // Load (and autoplay) whenever the selected video changes, once the player is ready.
    LaunchedEffect(videoId, player) {
        player?.loadVideo(videoId, 0f)
    }
}

@Composable
private fun VideoRow(
    video: YouTubeVideo,
    playing: Boolean,
    downloadStatus: DownloadStatus?,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(if (playing) BitVibeCyan.copy(alpha = 0.08f) else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = video.thumbnailUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(128.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                video.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (playing) FontWeight.Bold else FontWeight.Medium,
                color = if (playing) BitVibeCyan else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(video.channelTitle, style = MaterialTheme.typography.bodySmall, color = TextGrey, maxLines = 1)
            if (downloadStatus is DownloadStatus.Failed) {
                Text(
                    downloadStatus.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        DownloadButton(status = downloadStatus, onDownload = onDownload, onCancel = onCancelDownload)
    }
}

/**
 * Runs an action that saves into Music/. Android 9 and older need the storage write permission
 * for that; it's requested first (granted silently when read access already is).
 */
@Composable
private fun rememberStoragePermissionGate(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) pending?.invoke()
        pending = null
    }
    return remember(launcher) {
        { action: () -> Unit ->
            val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                PackageManager.PERMISSION_GRANTED
            if (needsPermission) {
                pending = action
                launcher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                action()
            }
        }
    }
}

/** The Downloads tab: newest first, with play / retry / remove. */
private fun LazyListScope.downloadsList(
    entries: List<DownloadEntry>,
    onPlay: (Long) -> Unit,
    onRetry: (DownloadEntry) -> Unit,
    onRemove: (DownloadEntry) -> Unit,
    onClearFinished: () -> Unit
) {
    if (entries.isEmpty()) {
        item {
            EmptyText(
                "Nothing downloaded yet.\n\nTap ⬇ on a search result, paste a YouTube Music link above, " +
                    "or use Share → Download with BeatVibe in the YouTube Music app."
            )
        }
        return
    }
    if (entries.any { it.status is DownloadStatus.Done || it.status is DownloadStatus.Failed }) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onClearFinished) { Text("Clear finished", color = BitVibeCyan) }
            }
        }
    }
    items(entries, key = { "download:${it.id}" }) { entry ->
        DownloadRow(
            entry = entry,
            onPlay = onPlay,
            onRetry = { onRetry(entry) },
            onRemove = { onRemove(entry) }
        )
    }
}

@Composable
private fun DownloadRow(entry: DownloadEntry, onPlay: (Long) -> Unit, onRetry: () -> Unit, onRemove: () -> Unit) {
    val status = entry.status
    val mediaId = (status as? DownloadStatus.Done)?.mediaId
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = mediaId != null) { mediaId?.let(onPlay) }
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (entry.thumbnailUrl != null) {
                AsyncImage(
                    model = entry.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = TextGrey)
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(entry.artist, style = MaterialTheme.typography.bodySmall, color = TextGrey, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(4.dp))
            when (status) {
                DownloadStatus.Queued -> StatusText("Waiting…")
                DownloadStatus.Preparing -> StatusText("Getting track info…")
                is DownloadStatus.Downloading -> {
                    val progress = status.progress
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            color = BitVibeCyan,
                            modifier = Modifier.fillMaxWidth().padding(end = 8.dp)
                        )
                    } else {
                        LinearProgressIndicator(color = BitVibeCyan, modifier = Modifier.fillMaxWidth().padding(end = 8.dp))
                    }
                }
                is DownloadStatus.Done -> StatusText("Saved to Music/BeatVibe · tap to play", BitVibeCyan)
                is DownloadStatus.Failed -> StatusText(status.message, MaterialTheme.colorScheme.error)
            }
        }
        when (status) {
            is DownloadStatus.Done -> {
                if (mediaId != null) {
                    IconButton(onClick = { onPlay(mediaId) }) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = BitVibeCyan)
                    }
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove from list", tint = TextGrey)
                }
            }
            is DownloadStatus.Failed -> {
                IconButton(onClick = onRetry) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Retry", tint = BitVibeCyan)
                }
                IconButton(onClick = onRemove) {
                    Icon(Icons.Filled.Close, contentDescription = "Remove from list", tint = TextGrey)
                }
            }
            else -> IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Close, contentDescription = "Cancel download", tint = TextGrey)
            }
        }
    }
}

@Composable
private fun StatusText(text: String, color: Color = TextGrey) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Download → progress (tap to cancel) → saved check; a failed download shows retry. */
@Composable
private fun DownloadButton(status: DownloadStatus?, onDownload: () -> Unit, onCancel: () -> Unit) {
    when (status) {
        null -> IconButton(onClick = onDownload) {
            Icon(Icons.Outlined.Download, contentDescription = "Download audio", tint = TextGrey)
        }
        is DownloadStatus.Failed -> IconButton(onClick = onDownload) {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = "Download failed, tap to retry", tint = MaterialTheme.colorScheme.error)
        }
        is DownloadStatus.Done -> IconButton(onClick = {}, enabled = false) {
            Icon(Icons.Filled.CheckCircle, contentDescription = "Downloaded to your library", tint = BitVibeCyan)
        }
        else -> IconButton(onClick = onCancel) {
            Box(contentAlignment = Alignment.Center) {
                val progress = (status as? DownloadStatus.Downloading)?.progress
                if (progress != null) {
                    CircularProgressIndicator(
                        progress = { progress },
                        color = BitVibeCyan,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(26.dp)
                    )
                } else {
                    CircularProgressIndicator(color = BitVibeCyan, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
                }
                Icon(Icons.Filled.Close, contentDescription = "Cancel download", tint = TextGrey, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun EmptyText(text: String?) {
    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        if (text == null) {
            CircularProgressIndicator(color = BitVibeCyan, modifier = Modifier.size(28.dp))
        } else {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = TextGrey)
        }
    }
}

@Composable
private fun NotConfiguredNotice() {
    Column(modifier = Modifier.padding(24.dp)) {
        Text(
            "YouTube search isn't set up in this build",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            "It needs a free YouTube Data API key. See \"YouTube\" in the README for the two-minute setup.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextGrey
        )
    }
}
