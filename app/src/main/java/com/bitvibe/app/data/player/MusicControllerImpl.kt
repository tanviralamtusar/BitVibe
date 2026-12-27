package com.bitvibe.app.data.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.bitvibe.app.data.model.AudioFile
import com.bitvibe.app.data.repository.PlaybackStateStore
import com.bitvibe.app.domain.repository.MediaRepository
import com.bitvibe.app.domain.player.MusicController
import com.bitvibe.app.domain.player.QueueEntry
import com.bitvibe.app.player.service.MusicService
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MusicControllerImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val exoPlayer: ExoPlayer,
    private val stateStore: PlaybackStateStore,
    private val mediaRepository: MediaRepository
) : MusicController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    
    private var mediaControllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    
    private var equalizerInitialized = false

    // Songs in the current queue, keyed by MediaItem id, so metadata (art, URI) survives transitions.
    private val queuedSongs = mutableMapOf<String, AudioFile>()

    // A request made before the MediaController connected; replayed once it is ready.
    private var pendingAction: ((MediaController) -> Unit)? = null

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentSong = MutableStateFlow<AudioFile?>(null)
    override val currentSong: StateFlow<AudioFile?> = _currentSong.asStateFlow()

    init {
        connect()
        
        // Also add listener directly to ExoPlayer for audio session
        exoPlayer.addListener(object : Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // Some files can't be clipped (e.g. not seekable); loop them the old way instead.
                val clip = activeClip ?: return
                Log.w("MusicController", "Clipped loop failed, using seek-based loop", error)
                clipUnsupported += clip.original.mediaId
                restoreClip(clip, clip.startMs)
                exoPlayer.prepare()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // The "end of song" sleep timer paused us; it has done its job.
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && _sleepAtEndOfSong.value) {
                    cancelSleepTimer()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // The queue ran out before the song-end timer could pause anything.
                if (playbackState == Player.STATE_ENDED && _sleepAtEndOfSong.value) {
                    cancelSleepTimer()
                }
                if (playbackState == Player.STATE_READY && !equalizerInitialized) {
                    val sessionId = exoPlayer.audioSessionId
                    if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId != 0) {
                        Log.d("MusicController", "Initializing EQ from ExoPlayer with session: $sessionId")
                        initEqualizer(sessionId)
                        equalizerInitialized = true
                    }
                }
            }
        })
    }

    /**
     * Connects to the playback service (starting it if needed). The service can stop while the
     * app process lives on, e.g. after a pause and a swipe from recents; the connection then
     * drops, and the next command reconnects through here.
     */
    private fun connect() {
        if (mediaControllerFuture != null) return
        val sessionToken = SessionToken(context, ComponentName(context, MusicService::class.java))
        val future = MediaController.Builder(context, sessionToken)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    Log.i("MusicController", "Playback service disconnected; will reconnect on next use")
                    if (mediaController === controller) {
                        mediaController = null
                        mediaControllerFuture = null
                        _isPlaying.value = false
                    }
                    controller.release()
                }
            })
            .buildAsync()
        mediaControllerFuture = future
        future.addListener({
            try {
                mediaController = future.get()
                setupController()
            } catch (e: Exception) {
                Log.e("MusicController", "Error getting media controller", e)
                if (mediaControllerFuture === future) mediaControllerFuture = null
            }
        }, ContextCompat.getMainExecutor(context))
    }

    /** The connected controller, or null while (re)connecting; a null also starts a reconnect. */
    private fun liveController(): MediaController? = mediaController ?: run { connect(); null }

    private fun setupController() {
        val controller = liveController() ?: return
        
        // Listener for events
        controller.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _isPlaying.value = isPlaying
                if (!isPlaying) savePosition()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // A-B points belong to a single track; drop them when the track changes.
                if (mediaItem?.mediaId != _currentSong.value?.id?.toString()) {
                    clearLoop()
                }
                updateCurrentSong(mediaItem)
                _currentPosition.value = absolutePosition()
                updateQueueInfo(controller)
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                updateQueueInfo(controller)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // MediaStore durations can be missing; fill in the real one once known.
                if (playbackState == Player.STATE_READY && activeClip == null) {
                    val song = _currentSong.value ?: return
                    val duration = controller.duration
                    if (duration != C.TIME_UNSET && duration > 0 && duration != song.duration) {
                        _currentSong.value = song.copy(duration = duration)
                    }
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                _shuffleModeEnabled.value = shuffleModeEnabled
                updateQueueInfo(controller)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                // While an A-B clip loops the player is in REPEAT_ONE; keep showing the user's mode.
                if (activeClip == null) _repeatMode.value = repeatMode
            }
            
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                if (audioSessionId != C.AUDIO_SESSION_ID_UNSET && audioSessionId != 0) {
                    initEqualizer(audioSessionId)
                    equalizerInitialized = true
                }
            }
        })
        
        // Initial state
        _isPlaying.value = controller.isPlaying
        _shuffleModeEnabled.value = controller.shuffleModeEnabled
        _repeatMode.value = controller.repeatMode
        updateCurrentSong(controller.currentMediaItem)
        updateQueueInfo(controller)
        
        // Try to init EQ if player is already ready
        val sessionId = exoPlayer.audioSessionId
        if (sessionId != C.AUDIO_SESSION_ID_UNSET && sessionId != 0 && !equalizerInitialized) {
            Log.d("MusicController", "Initializing EQ from setupController with session: $sessionId")
            initEqualizer(sessionId)
            equalizerInitialized = true
        }

        // Run a play request that arrived before the controller finished connecting.
        pendingAction?.invoke(controller)
        pendingAction = null

        restoreState(controller)
    }

    // ── Remembering playback across restarts ─────────────────────

    /** False until the saved state has been restored (or skipped), so it isn't overwritten first. */
    private var restoreDone = false
    private var saveQueueJob: Job? = null
    private var lastPositionSaveAt = 0L
    /** Saved equalizer levels, applied whenever the equalizer is (re)created. */
    private var savedEqLevels: Map<Int, Int> = emptyMap()
    /** Play was pressed before the saved queue was restored; start it once it is. */
    private var playAfterRestore = false

    private fun restoreState(controller: MediaController) {
        scope.launch {
            try {
                val saved = stateStore.load()
                if (saved.speed != 1f) setPlaybackSpeed(saved.speed)
                savedEqLevels = saved.eqLevels
                applySavedEq()
                // Shuffle and repeat come back even if the queue can't (no permission, files gone).
                if (!restoreDone && controller.mediaItemCount == 0) {
                    controller.shuffleModeEnabled = saved.shuffle
                    controller.repeatMode = saved.repeatMode
                }

                // Only refill an empty player: if music is already queued (the service outlived
                // the app, or the user pressed play while we were loading) keep it.
                if (restoreDone || controller.mediaItemCount > 0 || saved.queueIds.isEmpty() || !canReadAudio()) return@launch
                mediaRepository.scanMediaIfNeeded()
                val library = mediaRepository.getAllAudio().first().associateBy { it.id }
                val songs = saved.queueIds.mapNotNull { library[it] } // deleted files drop out
                if (restoreDone || controller.mediaItemCount > 0 || songs.isEmpty()) return@launch

                val start = songs.indexOfFirst { it.id == saved.currentId }
                queuedSongs.clear()
                songs.forEach { queuedSongs[it.id.toString()] = it }
                controller.setMediaItems(
                    songs.map { it.toMediaItem() },
                    start.coerceAtLeast(0),
                    if (start >= 0) saved.positionMs else 0L
                )
                controller.prepare() // ready to resume, but don't start playing on its own
                _currentPosition.value = if (start >= 0) saved.positionMs else 0L
            } catch (e: Exception) {
                Log.e("MusicController", "Couldn't restore playback", e)
            } finally {
                restoreDone = true
                // Play was pressed while (re)connecting: start whatever is queued now.
                if (playAfterRestore && controller.mediaItemCount > 0) {
                    if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
                    controller.play()
                }
                playAfterRestore = false
            }
        }
    }

    private fun canReadAudio(): Boolean {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    /** Saves the queue a moment after it changes, so a burst of edits writes once. */
    private fun scheduleQueueSave() {
        if (!restoreDone) return
        saveQueueJob?.cancel()
        saveQueueJob = scope.launch {
            kotlinx.coroutines.delay(500L)
            val controller = mediaController ?: return@launch
            val ids = (0 until controller.mediaItemCount).mapNotNull {
                controller.getMediaItemAt(it).mediaId.toLongOrNull()
            }
            stateStore.saveQueue(ids, controller.currentMediaItem?.mediaId?.toLongOrNull(), absolutePosition())
        }
    }

    private fun savePosition() {
        if (!restoreDone || mediaController?.mediaItemCount == 0) return
        lastPositionSaveAt = System.currentTimeMillis()
        val position = absolutePosition()
        scope.launch { stateStore.savePosition(position) }
    }

    private fun applySavedEq() {
        val eq = equalizer ?: return
        if (savedEqLevels.isEmpty()) return
        try {
            savedEqLevels.forEach { (band, level) ->
                if (band < eq.numberOfBands) eq.setBandLevel(band.toShort(), level.toShort())
            }
            updateEqualizerBands()
        } catch (e: Exception) {
            Log.e("MusicController", "Error restoring equalizer", e)
        }
    }

    private fun updateQueueInfo(controller: MediaController) {
        _queueIndex.value = controller.currentMediaItemIndex
        _queueSize.value = controller.mediaItemCount

        // Walk the timeline in play order, so the queue screen matches what shuffle will do.
        val timeline = controller.currentTimeline
        val shuffle = controller.shuffleModeEnabled
        val entries = mutableListOf<QueueEntry>()
        var i = timeline.getFirstWindowIndex(shuffle)
        while (i != C.INDEX_UNSET && entries.size < timeline.windowCount) {
            entries += QueueEntry(i, songFor(controller.getMediaItemAt(i)))
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, shuffle)
        }
        _queue.value = entries
        scheduleQueueSave()
    }

    private fun updateCurrentSong(mediaItem: MediaItem?) {
        _currentSong.value = mediaItem?.let { songFor(it, isCurrent = true) }
    }

    private fun songFor(mediaItem: MediaItem, isCurrent: Boolean = false): AudioFile {
        // Prefer the AudioFile we queued ourselves; it carries album art and the real URI.
        queuedSongs[mediaItem.mediaId]?.let { return it }

        // Fallback (e.g. the session was restored without our queue): rebuild from metadata.
        val metadata = mediaItem.mediaMetadata
        val duration = metadata.extras?.getLong(EXTRA_DURATION)?.takeIf { it > 0 }
            // The player only knows the duration of the item it is on.
            ?: mediaController?.duration?.takeIf { isCurrent && it != C.TIME_UNSET && it > 0 }
            ?: 0L

        return AudioFile(
            id = mediaItem.mediaId.toLongOrNull() ?: 0L,
            title = metadata.title?.toString() ?: "Unknown",
            artist = metadata.artist?.toString() ?: "Unknown",
            album = metadata.albumTitle?.toString() ?: "",
            duration = duration,
            path = "",
            albumArtUri = metadata.artworkUri,
            contentUri = mediaItem.localConfiguration?.uri ?: Uri.EMPTY
        )
    }

    private fun AudioFile.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(contentUri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setAlbumTitle(album)
                    .setArtworkUri(albumArtUri)
                    .setExtras(android.os.Bundle().apply {
                        putLong(EXTRA_DURATION, duration)
                    })
                    .build()
            )
            .build()

    override fun play(audioFile: AudioFile, queue: List<AudioFile>) {
        val items = queue.distinctBy { it.id }.takeIf { list -> list.any { it.id == audioFile.id } }
            ?: listOf(audioFile)
        val startIndex = items.indexOfFirst { it.id == audioFile.id }

        val controller = liveController()
        if (controller == null) {
            pendingAction = { play(audioFile, queue) }
            return
        }

        restoreDone = true // the user chose what to play; don't restore over it
        // A loop clip belongs to the old queue; drop it (and restore the user's repeat mode)
        // before replacing the items, so it can't later "restore" into the new queue.
        loopSyncJob?.cancel()
        activeClip?.let { exoPlayer.repeatMode = it.savedRepeatMode }
        activeClip = null

        queuedSongs.clear()
        items.forEach { queuedSongs[it.id.toString()] = it }

        controller.setMediaItems(items.map { it.toMediaItem() }, startIndex, 0L)
        controller.prepare()
        controller.play()
    }

    override fun playNext(audioFile: AudioFile) = enqueue(audioFile, next = true)

    override fun addToQueue(audioFile: AudioFile) = enqueue(audioFile, next = false)

    private fun enqueue(audioFile: AudioFile, next: Boolean) {
        val controller = liveController()
        if (controller == null) {
            pendingAction = { enqueue(audioFile, next) }
            return
        }
        if (controller.mediaItemCount == 0) {
            play(audioFile)
            return
        }
        restoreDone = true
        // Inserting after the current item never shifts it, so an active A-B clip keeps its index.
        queuedSongs[audioFile.id.toString()] = audioFile
        val index = if (next) controller.currentMediaItemIndex + 1 else controller.mediaItemCount
        controller.addMediaItem(index, audioFile.toMediaItem())
    }

    override fun pause() {
        mediaController?.pause()
    }

    override fun stop() {
        mediaController?.stop()
    }

    override fun togglePlayPause() {
        val controller = liveController()
        if (controller == null || (controller.mediaItemCount == 0 && !restoreDone)) {
            // E.g. the widget's play button started the app: play once the saved queue is back.
            playAfterRestore = true
            return
        }
        if (controller.isPlaying) {
            controller.pause()
        } else {
            // After the queue ended the player is idle/ended; restart it instead of doing nothing.
            if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekToDefaultPosition(0)
            } else if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
            }
            controller.play()
        }
    }

    // Speed
    private val _playbackSpeed = MutableStateFlow(1f)
    override val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    override fun setPlaybackSpeed(speed: Float) {
        // Round to avoid float drift (0.9000001x) from repeated +/- 0.1 steps.
        val clamped = (Math.round(speed * 100f) / 100f).coerceIn(MIN_SPEED, MAX_SPEED)
        mediaController?.playbackParameters = androidx.media3.common.PlaybackParameters(clamped, 1f)
        _playbackSpeed.value = clamped
        scope.launch { stateStore.saveSpeed(clamped) }
    }

    // Loop
    private val _loopMode = MutableStateFlow(false)
    override val loopMode: StateFlow<Boolean> = _loopMode.asStateFlow()

    private val _loopStart = MutableStateFlow<Long?>(null)
    override val loopStart: StateFlow<Long?> = _loopStart.asStateFlow()

    private val _loopEnd = MutableStateFlow<Long?>(null)
    override val loopEnd: StateFlow<Long?> = _loopEnd.asStateFlow()
    
    private val _currentPosition = MutableStateFlow(0L)
    override val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    override fun setLoopStart(ms: Long) {
        scheduleLoopSync()
        _loopStart.value = ms
        // A new A at or after B invalidates the old segment.
        val end = _loopEnd.value
        if (end != null && end <= ms) {
            _loopEnd.value = null
            _loopMode.value = false
        }
    }

    override fun setLoopEnd(ms: Long) {
        val start = _loopStart.value ?: 0L
        if (ms <= start) return
        _loopStart.value = start
        _loopEnd.value = ms
        // Setting B completes the segment, so start looping right away.
        _loopMode.value = true
        scheduleLoopSync()
    }

    override fun clearLoop() {
        _loopStart.value = null
        _loopEnd.value = null
        _loopMode.value = false
        // Restore right away (not debounced): the track may be changing.
        loopSyncJob?.cancel()
        syncLoopClip()
    }

    override fun toggleLoopMode() {
        _loopMode.value = !_loopMode.value
        scheduleLoopSync()
    }

    // ── Gapless A-B loop ─────────────────────────────────────────
    //
    // Seeking back to A when the position passes B always leaves an audible gap (the decoder is
    // flushed and re-buffered) and overshoots by up to a polling interval. Instead, while the loop
    // is on, the current queue item is swapped for a copy clipped to [A, B] and the player is put
    // in REPEAT_ONE: ExoPlayer pre-buffers the next pass, so B flows straight into A.
    // Positions from the player are then relative to A; absolutePosition() maps them back.

    private data class ActiveClip(
        val index: Int,
        val original: MediaItem,
        val startMs: Long,
        val endMs: Long,
        val savedRepeatMode: Int
    )

    private var activeClip: ActiveClip? = null
    private var loopSyncJob: Job? = null
    /** Media ids whose files couldn't be clipped; they use the seek-based fallback loop. */
    private val clipUnsupported = mutableSetOf<String>()

    /** Debounced so 0.1 s nudges in quick succession re-buffer once, not every tap. */
    private fun scheduleLoopSync() {
        loopSyncJob?.cancel()
        loopSyncJob = scope.launch {
            kotlinx.coroutines.delay(LOOP_SYNC_DEBOUNCE_MS)
            syncLoopClip()
        }
    }

    private fun syncLoopClip() {
        val start = _loopStart.value
        val end = _loopEnd.value
        val clip = activeClip
        val mediaId = exoPlayer.currentMediaItem?.mediaId
        val wanted = _loopMode.value && start != null && end != null && end - start >= MIN_LOOP_MS &&
            mediaId != null && mediaId !in clipUnsupported

        if (!wanted) {
            if (clip != null) restoreClip(clip, absolutePosition())
            return
        }
        if (clip != null && clip.startMs == start && clip.endMs == end) return

        val index = exoPlayer.currentMediaItemIndex
        if (clip != null && clip.index != index) {
            restoreClip(clip, null)
        }
        val original = activeClip?.original
            ?: queuedSongs[mediaId]?.toMediaItem()
            ?: exoPlayer.currentMediaItem
            ?: return
        val absPos = absolutePosition()
        val clipped = original.buildUpon()
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(start!!)
                    .setEndPositionMs(end!!)
                    .build()
            )
            .build()

        activeClip = ActiveClip(
            index = index,
            original = original,
            startMs = start,
            endMs = end,
            savedRepeatMode = activeClip?.savedRepeatMode ?: exoPlayer.repeatMode
        )
        exoPlayer.replaceMediaItem(index, clipped)
        exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
        // Keep playing from where we are if that's inside the loop, otherwise start at A.
        exoPlayer.seekTo(index, if (absPos in start until end) absPos - start else 0L)
        _currentPosition.value = absolutePosition()
    }

    /** Puts the full track back; [absolutePositionMs] (if given) is where to continue. */
    private fun restoreClip(clip: ActiveClip, absolutePositionMs: Long?) {
        activeClip = null
        if (clip.index >= exoPlayer.mediaItemCount) return
        val wasCurrent = exoPlayer.currentMediaItemIndex == clip.index
        exoPlayer.replaceMediaItem(clip.index, clip.original)
        exoPlayer.repeatMode = clip.savedRepeatMode
        if (wasCurrent && absolutePositionMs != null) {
            exoPlayer.seekTo(clip.index, absolutePositionMs)
        }
        _repeatMode.value = clip.savedRepeatMode
    }

    /** Position in the full track, accounting for an active clip. */
    private fun absolutePosition(): Long {
        val clip = activeClip
        val offset = if (clip != null && clip.index == exoPlayer.currentMediaItemIndex) clip.startMs else 0L
        return exoPlayer.currentPosition + offset
    }
    
    // Polling for Position & Loop Check (Adaptive polling for efficiency)
    init {
        scope.launch {
            while (true) {
                val playing = exoPlayer.isPlaying
                if (mediaController != null) {
                    val currentMs = absolutePosition()
                    _currentPosition.value = currentMs
                    // Save the spot now and then, so a killed app resumes close to where it was.
                    if (playing && System.currentTimeMillis() - lastPositionSaveAt > POSITION_SAVE_INTERVAL_MS) {
                        savePosition()
                    }

                    // Fallback loop for files that can't be clipped (the gapless clip handles the rest).
                    val fallbackLoop = playing && _loopMode.value && activeClip == null
                    if (fallbackLoop) {
                        val start = _loopStart.value
                        val end = _loopEnd.value
                        if (start != null && end != null && end > start && currentMs >= end) {
                            exoPlayer.seekTo(start)
                            _currentPosition.value = start
                        }
                    }
                }
                // Adaptive polling: fast only for the fallback loop, 10x a second while a screen
                // shows the position, and once a second otherwise (app in the background).
                val fallbackLoopArmed = _loopMode.value && activeClip == null && _loopEnd.value != null
                when {
                    // Paused: nothing moves, so just wake up when playback starts (or after a second).
                    !playing -> {
                        kotlinx.coroutines.delay(250L)
                        kotlinx.coroutines.withTimeoutOrNull(750L) { _isPlaying.first { it } }
                    }
                    fallbackLoopArmed -> kotlinx.coroutines.delay(20L)
                    _currentPosition.subscriptionCount.value > 0 -> kotlinx.coroutines.delay(100L)
                    else -> kotlinx.coroutines.delay(1_000L)
                }
            }
        }
    }


    // Player Controls
    override fun seekTo(position: Long) {
        val clip = activeClip
        if (clip != null && clip.index == exoPlayer.currentMediaItemIndex) {
            if (position in clip.startMs until clip.endMs) {
                exoPlayer.seekTo(position - clip.startMs)
            } else {
                // Seeking outside A-B turns the loop off (the points are kept).
                _loopMode.value = false
                loopSyncJob?.cancel()
                restoreClip(clip, position)
            }
        } else {
            mediaController?.seekTo(position)
        }
        // Reflect the seek immediately, even while paused.
        _currentPosition.value = position
    }

    override fun skipToNext() {
        mediaController?.seekToNext()
    }

    override fun skipToPrevious() {
        mediaController?.seekToPrevious()
    }

    private val _queueIndex = MutableStateFlow(0)
    override val queueIndex: StateFlow<Int> = _queueIndex.asStateFlow()

    private val _queueSize = MutableStateFlow(0)
    override val queueSize: StateFlow<Int> = _queueSize.asStateFlow()

    private val _queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    override val queue: StateFlow<List<QueueEntry>> = _queue.asStateFlow()

    override fun skipToQueueItem(index: Int) {
        val controller = liveController() ?: return
        if (index !in 0 until controller.mediaItemCount) return
        controller.seekToDefaultPosition(index)
        if (controller.playbackState == Player.STATE_IDLE) controller.prepare()
        controller.play()
    }

    override fun removeFromQueue(index: Int) {
        val controller = liveController() ?: return
        if (index !in 0 until controller.mediaItemCount) return
        activeClip?.let { clip ->
            activeClip = when {
                index < clip.index -> clip.copy(index = clip.index - 1)
                index > clip.index -> clip
                else -> {
                    // The looping song itself is going away; give the user's repeat mode back.
                    loopSyncJob?.cancel()
                    exoPlayer.repeatMode = clip.savedRepeatMode
                    null
                }
            }
        }
        controller.removeMediaItem(index)
    }

    override fun moveQueueItem(from: Int, to: Int) {
        val controller = liveController() ?: return
        val count = controller.mediaItemCount
        if (from !in 0 until count || to !in 0 until count || from == to) return
        activeClip?.let { clip ->
            val i = clip.index
            val moved = when {
                i == from -> to
                from < i && to >= i -> i - 1
                from > i && to <= i -> i + 1
                else -> i
            }
            activeClip = clip.copy(index = moved)
        }
        controller.moveMediaItem(from, to)
    }

    private val _shuffleModeEnabled = MutableStateFlow(false)
    override val shuffleModeEnabled: StateFlow<Boolean> = _shuffleModeEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    override val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    override fun toggleShuffleMode() {
        val controller = liveController() ?: return
        val newMode = !controller.shuffleModeEnabled
        controller.shuffleModeEnabled = newMode
        _shuffleModeEnabled.value = newMode
        scope.launch { stateStore.saveShuffle(newMode) }
    }

    override fun toggleRepeatMode() {
        val controller = liveController() ?: return
        val clip = activeClip
        val current = clip?.savedRepeatMode ?: controller.repeatMode
        val newMode = when (current) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
            else -> Player.REPEAT_MODE_OFF
        }
        if (clip != null) {
            activeClip = clip.copy(savedRepeatMode = newMode) // applied when the loop ends
        } else {
            controller.repeatMode = newMode
        }
        _repeatMode.value = newMode
        scope.launch { stateStore.saveRepeatMode(newMode) }
    }

    // ── Sleep timer ──────────────────────────────────────────────

    private val _sleepTimerEndsAt = MutableStateFlow<Long?>(null)
    override val sleepTimerEndsAt: StateFlow<Long?> = _sleepTimerEndsAt.asStateFlow()

    private val _sleepAtEndOfSong = MutableStateFlow(false)
    override val sleepAtEndOfSong: StateFlow<Boolean> = _sleepAtEndOfSong.asStateFlow()

    private var sleepJob: Job? = null

    override fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        val endsAt = System.currentTimeMillis() + minutes * 60_000L
        _sleepTimerEndsAt.value = endsAt
        sleepJob = scope.launch {
            while (true) {
                val remaining = endsAt - System.currentTimeMillis()
                if (remaining <= 0) break
                if (remaining < SLEEP_FADE_MS) {
                    // Fade out instead of cutting off mid-phrase.
                    exoPlayer.volume = remaining.toFloat() / SLEEP_FADE_MS
                    kotlinx.coroutines.delay(100L)
                } else {
                    // Wall-clock checks in short steps, so time spent in deep sleep still counts.
                    kotlinx.coroutines.delay((remaining - SLEEP_FADE_MS).coerceIn(100L, 30_000L))
                }
            }
            mediaController?.pause()
            exoPlayer.volume = 1f
            _sleepTimerEndsAt.value = null
            sleepJob = null
        }
    }

    override fun setSleepAtEndOfSong() {
        cancelSleepTimer()
        _sleepAtEndOfSong.value = true
        exoPlayer.pauseAtEndOfMediaItems = true
    }

    override fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        exoPlayer.volume = 1f
        exoPlayer.pauseAtEndOfMediaItems = false
        _sleepTimerEndsAt.value = null
        _sleepAtEndOfSong.value = false
    }

    // Equalizer
    private var equalizer: android.media.audiofx.Equalizer? = null
    private val _equalizerBands = MutableStateFlow<List<com.bitvibe.app.domain.player.EqBand>>(emptyList())
    override val equalizerBands: StateFlow<List<com.bitvibe.app.domain.player.EqBand>> = _equalizerBands.asStateFlow()

    private fun initEqualizer(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return
        
        try {
            equalizer?.release()
            equalizer = android.media.audiofx.Equalizer(0, audioSessionId)
            equalizer?.enabled = true
            updateEqualizerBands()
            applySavedEq()
        } catch (e: Exception) {
            Log.e("MusicController", "Error checking equalizer", e)
        }
    }

    private fun updateEqualizerBands() {
        val eq = equalizer ?: return
        try {
            val numBands = eq.numberOfBands
            val minLevel = eq.bandLevelRange[0].toInt()
            val maxLevel = eq.bandLevelRange[1].toInt()
            val bands = mutableListOf<com.bitvibe.app.domain.player.EqBand>()
            
            for (i in 0 until numBands) {
                val centerFreq = eq.getCenterFreq(i.toShort()) / 1000
                bands.add(
                    com.bitvibe.app.domain.player.EqBand(
                        id = i,
                        name = "$centerFreq Hz",
                        minLevel = minLevel,
                        maxLevel = maxLevel,
                        currentLevel = eq.getBandLevel(i.toShort()).toInt()
                    )
                )
            }
            _equalizerBands.value = bands
        } catch (e: Exception) {
            Log.e("MusicController", "Error reading bands", e)
        }
    }

    override fun setBandLevel(bandId: Int, level: Int) {
        val eq = equalizer ?: return
        try {
            eq.setBandLevel(bandId.toShort(), level.toShort())
            updateEqualizerBands() // Refresh state
            savedEqLevels = _equalizerBands.value.associate { it.id to it.currentLevel }
            val levels = savedEqLevels
            scope.launch { stateStore.saveEqLevels(levels) }
        } catch (e: Exception) {
            Log.e("MusicController", "Error setting band", e)
        }
    }

    private companion object {
        const val EXTRA_DURATION = "DURATION"
        const val MIN_SPEED = 0.25f
        const val MAX_SPEED = 3.0f
        const val MIN_LOOP_MS = 200L
        const val LOOP_SYNC_DEBOUNCE_MS = 150L
        const val SLEEP_FADE_MS = 10_000L
        const val POSITION_SAVE_INTERVAL_MS = 10_000L
    }

    // Declared last: it reads state flows that are initialized further up.
    init {
        // Keep the home-screen widget in step with what's playing.
        scope.launch {
            combine(_currentSong, _isPlaying, _queueIndex, _queueSize, combine(_repeatMode, _shuffleModeEnabled, ::Pair)) {
                song, playing, index, size, modes -> WidgetInputs(song, playing, index, size, modes.first, modes.second)
            }
                .collectLatest { w ->
                    try {
                        com.bitvibe.app.ui.widget.PlayerWidget.update(
                            context, w.song, w.playing, w.queueIndex, w.queueSize, w.repeatMode, w.shuffle
                        )
                    } catch (e: Exception) {
                        Log.w("MusicController", "Widget update failed", e)
                    }
                }
        }
    }
}

private data class WidgetInputs(
    val song: AudioFile?,
    val playing: Boolean,
    val queueIndex: Int,
    val queueSize: Int,
    val repeatMode: Int,
    val shuffle: Boolean
)
