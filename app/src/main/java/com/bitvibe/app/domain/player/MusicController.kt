package com.bitvibe.app.domain.player

import com.bitvibe.app.data.model.AudioFile
import kotlinx.coroutines.flow.StateFlow

interface MusicController {
    val isPlaying: StateFlow<Boolean>
    val currentSong: StateFlow<AudioFile?>

    /**
     * Plays [audioFile]. When [queue] is given (and contains [audioFile]) the whole list is
     * loaded so next/previous, shuffle and repeat-all work across it.
     */
    fun play(audioFile: AudioFile, queue: List<AudioFile> = listOf(audioFile))

    /** Inserts [audioFile] right after the current song. Starts playing it if nothing is queued. */
    fun playNext(audioFile: AudioFile)

    /** Appends [audioFile] to the end of the queue. Starts playing it if nothing is queued. */
    fun addToQueue(audioFile: AudioFile)
    fun pause()
    fun stop()
    fun togglePlayPause()

    // Speed Control
    val playbackSpeed: StateFlow<Float>
    fun setPlaybackSpeed(speed: Float)

    // A-B Loop
    val loopMode: StateFlow<Boolean>
    val loopStart: StateFlow<Long?>
    val loopEnd: StateFlow<Long?>
    val currentPosition: StateFlow<Long> // Exposed for UI progress/looping

    fun setLoopStart(ms: Long)
    fun setLoopEnd(ms: Long)
    fun clearLoop()
    fun toggleLoopMode()

    // Player Controls
    fun seekTo(position: Long)
    fun skipToNext()
    fun skipToPrevious()

    /** Position of the current song in the queue (0-based) and the queue length. */
    val queueIndex: StateFlow<Int>
    val queueSize: StateFlow<Int>

    /**
     * The queue in the order it will play (shuffle order when shuffle is on). Each entry's
     * [QueueEntry.index] is its position in the underlying list, used by the queue actions below.
     */
    val queue: StateFlow<List<QueueEntry>>

    /** Jumps to the queue item at list position [index] and plays it. */
    fun skipToQueueItem(index: Int)

    /** Removes the queue item at list position [index]. */
    fun removeFromQueue(index: Int)

    /** Moves the queue item at list position [from] to [to]. */
    fun moveQueueItem(from: Int, to: Int)

    val shuffleModeEnabled: StateFlow<Boolean>
    val repeatMode: StateFlow<Int> // Player.REPEAT_MODE_OFF, ONE, ALL


    fun toggleShuffleMode()
    fun toggleRepeatMode()

    // Sleep timer
    /** Wall-clock time (ms) when the timer will pause playback, or null when no countdown is running. */
    val sleepTimerEndsAt: StateFlow<Long?>
    /** True when playback will pause as soon as the current song ends. */
    val sleepAtEndOfSong: StateFlow<Boolean>
    /** Pauses playback after [minutes], fading out over the last few seconds. Replaces any timer. */
    fun setSleepTimer(minutes: Int)
    /** Pauses playback when the current song finishes. Replaces any timer. */
    fun setSleepAtEndOfSong()
    fun cancelSleepTimer()

    // Equalizer
    val equalizerBands: StateFlow<List<EqBand>>
    fun setBandLevel(bandId: Int, level: Int)
}

data class QueueEntry(val index: Int, val song: AudioFile)

data class EqBand(
    val id: Int,
    val name: String,
    val minLevel: Int,
    val maxLevel: Int,
    val currentLevel: Int
)
