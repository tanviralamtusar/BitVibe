package com.bitvibe.app.data.youtube

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.bitvibe.app.domain.repository.MediaRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import android.media.MediaFormat as AndroidMediaFormat

sealed interface DownloadStatus {
    data object Queued : DownloadStatus
    data object Preparing : DownloadStatus
    /** [progress] is 0..1, or null while the size is still unknown. */
    data class Downloading(val progress: Float?) : DownloadStatus
    /** [mediaId] is the song's MediaStore id, used to play it from the library. */
    data class Done(val mediaId: Long?) : DownloadStatus
    data class Failed(val message: String) : DownloadStatus
}

/** One download, with what's known about the track (filled in once its info is fetched). */
data class DownloadEntry(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val status: DownloadStatus
)

/**
 * Downloads a YouTube / YouTube Music track's audio into Music/BeatVibe so it shows up in the
 * library like any other song. Downloads run in an app-wide scope, so they keep going when the
 * user leaves the YouTube tab (but not if Android kills the app).
 */
@Singleton
class YouTubeDownloadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaRepository: MediaRepository
) {
    private val client by lazy {
        YouTubeMusicClient(
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        )
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val parallel = Semaphore(MAX_PARALLEL)
    private val jobs = mutableMapOf<String, Job>()

    /** Downloads by YouTube video id, oldest first. */
    private val _downloads = MutableStateFlow<Map<String, DownloadEntry>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadEntry>> = _downloads.asStateFlow()

    /** Downloads a video by id. Does nothing if it's already queued, running or finished. */
    fun download(videoId: String, title: String? = null, artist: String? = null, thumbnailUrl: String? = null) {
        enqueue(videoId, "https://music.youtube.com/watch?v=$videoId", title, artist, thumbnailUrl)
    }

    /** True when [text] contains a YouTube / YouTube Music video link. */
    fun isYouTubeLink(text: String): Boolean = client.extractUrl(text) != null

    /**
     * Starts a download from a pasted link or text shared by another app (e.g. YouTube Music's
     * Share button). Returns false when the text has no YouTube link.
     */
    fun downloadFromSharedText(text: String): Boolean {
        val url = client.extractUrl(text) ?: return false
        val id = client.videoIdOf(url) ?: return false
        enqueue(id, url, null, null, null)
        return true
    }

    /** Stops a running download, or removes a finished / failed one from the list. */
    fun cancel(videoId: String) {
        synchronized(jobs) { jobs.remove(videoId) }?.cancel()
        _downloads.update { it - videoId }
    }

    /** Removes finished and failed downloads from the list (saved songs stay in the library). */
    fun clearFinished() {
        _downloads.update { map ->
            map.filterValues { it.status !is DownloadStatus.Done && it.status !is DownloadStatus.Failed }
        }
    }

    private fun enqueue(videoId: String, url: String, title: String?, artist: String?, thumbnailUrl: String?) {
        synchronized(jobs) {
            val current = _downloads.value[videoId]
            if (current != null && current.status !is DownloadStatus.Failed) return
            _downloads.update {
                // Re-inserted so a retried download moves to the end (newest).
                (it - videoId) + (videoId to DownloadEntry(
                    id = videoId,
                    title = title ?: current?.title ?: "YouTube link",
                    artist = artist ?: current?.artist ?: "Fetching info…",
                    thumbnailUrl = thumbnailUrl ?: current?.thumbnailUrl,
                    status = DownloadStatus.Queued
                ))
            }
            val job = scope.launch {
                parallel.withPermit { run(videoId, url) }
            }
            jobs[videoId] = job
            job.invokeOnCompletion {
                synchronized(jobs) { if (jobs[videoId] === job) jobs.remove(videoId) }
            }
        }
    }

    private suspend fun run(videoId: String, url: String) {
        try {
            setStatus(videoId, DownloadStatus.Preparing)
            val audio = client.resolve(url)
            _downloads.update { map ->
                val entry = map[videoId] ?: return@update map
                map + (videoId to entry.copy(
                    title = audio.track.title,
                    artist = audio.track.artist,
                    thumbnailUrl = entry.thumbnailUrl ?: audio.track.thumbnailUrl,
                    status = DownloadStatus.Downloading(null)
                ))
            }

            // Download to a temp file first: YouTube serves fragmented (DASH) MP4, which gets
            // rewritten as a regular MP4 on save so MediaStore can read its duration.
            var saved: Uri? = null
            val temp = File.createTempFile("yt_", ".${audio.extension}", context.cacheDir)
            try {
                var lastReported = -1
                temp.outputStream().buffered().use { out ->
                    client.download(audio, out) { done, total ->
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                setStatus(videoId, DownloadStatus.Downloading(percent / 100f))
                            }
                        }
                    }
                }
                saved = save(audio, temp)
            } finally {
                temp.delete()
            }
            mediaRepository.scanMedia()
            setStatus(videoId, DownloadStatus.Done(saved?.let { runCatching { ContentUris.parseId(it) }.getOrNull() }))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Download failed for $videoId", e)
            setStatus(videoId, DownloadStatus.Failed(describe(e)))
        }
    }

    /**
     * Saves [temp] into Music/BeatVibe, remuxing M4A into a regular MP4. If remuxing fails the
     * original bytes are copied as-is (ExoPlayer still plays them). A failed save leaves no file.
     */
    private suspend fun save(audio: ResolvedAudio, temp: File): Uri? {
        val fileName = safeFileName("${audio.track.title} - ${audio.track.artist}") + "." + audio.extension
        val remux = audio.extension == "m4a"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, audio.mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$FOLDER")
                put(MediaStore.Audio.Media.TITLE, audio.track.title)
                put(MediaStore.Audio.Media.ARTIST, audio.track.artist)
                put(MediaStore.Audio.Media.IS_MUSIC, 1)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri: Uri = resolver.insert(collection, values)
                ?: throw IOException("Couldn't create the file in Music/$FOLDER")
            try {
                val remuxed = remux && resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
                    remuxToMp4(temp) { MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4) }
                } == true
                if (!remuxed) {
                    resolver.openOutputStream(uri, "wt")?.use { out -> temp.inputStream().use { it.copyTo(out) } }
                        ?: throw IOException("Couldn't open the file for writing")
                }
                resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Throwable) {
                resolver.delete(uri, null, null)
                throw e
            }
            return uri
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), FOLDER)
            if (!dir.exists() && !dir.mkdirs()) throw IOException("Couldn't create Music/$FOLDER")
            val file = uniqueFile(dir, fileName)
            try {
                val remuxed = remux && remuxToMp4(temp) {
                    MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                }
                if (!remuxed) temp.copyTo(file, overwrite = true)
            } catch (e: Throwable) {
                file.delete()
                throw e
            }
            // Make MediaStore pick the file up before the library rescans.
            return suspendCancellableCoroutine<Uri?> { cont ->
                MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(audio.mimeType)) { _, uri ->
                    if (cont.isActive) cont.resume(uri)
                }
            }
        }
    }

    /** Copies the audio track of [input] into a fresh MP4 container. Returns false on any failure. */
    private fun remuxToMp4(input: File, openMuxer: () -> MediaMuxer): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        return try {
            extractor.setDataSource(input.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(AndroidMediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return false
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            val bufferSize = if (format.containsKey(AndroidMediaFormat.KEY_MAX_INPUT_SIZE)) {
                maxOf(format.getInteger(AndroidMediaFormat.KEY_MAX_INPUT_SIZE), 64 * 1024)
            } else {
                1024 * 1024
            }
            val m = openMuxer().also { muxer = it }
            val outTrack = m.addTrack(format)
            m.start()
            val buffer = ByteBuffer.allocate(bufferSize)
            val info = MediaCodec.BufferInfo()
            var samples = 0
            while (true) {
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }
                info.set(0, size, extractor.sampleTime, flags)
                m.writeSampleData(outTrack, buffer, info)
                samples++
                extractor.advance()
            }
            m.stop()
            samples > 0
        } catch (e: Exception) {
            Log.w(TAG, "Remux failed, saving the original stream", e)
            false
        } finally {
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
            extractor.release()
        }
    }

    /** Ignored when the download was cancelled (its entry is gone). */
    private fun setStatus(videoId: String, status: DownloadStatus) {
        _downloads.update { map ->
            val entry = map[videoId] ?: return@update map
            map + (videoId to entry.copy(status = status))
        }
    }

    private fun describe(e: Exception): String = when (e) {
        is AgeRestrictedContentException -> "Age-restricted, can't download"
        is GeographicRestrictionException -> "Not available in your country"
        is ContentNotAvailableException -> "This track isn't available"
        is ReCaptchaException -> "YouTube is rate-limiting, try again later"
        is IOException -> e.message?.takeIf { it.isNotBlank() } ?: "Network error"
        else -> "Couldn't download this track"
    }

    private fun safeFileName(name: String): String =
        name.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").trim().take(120).ifBlank { "track" }

    private fun uniqueFile(dir: File, name: String): File {
        var file = File(dir, name)
        var n = 1
        while (file.exists()) {
            file = File(dir, "${name.substringBeforeLast('.')} ($n).${name.substringAfterLast('.')}")
            n++
        }
        return file
    }

    companion object {
        private const val TAG = "YouTubeDownload"
        private const val FOLDER = "BeatVibe"
        private const val MAX_PARALLEL = 2
    }
}
