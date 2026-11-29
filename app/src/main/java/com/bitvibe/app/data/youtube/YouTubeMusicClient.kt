package com.bitvibe.app.data.youtube

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.io.OutputStream

/** A song found on YouTube Music. */
data class YtTrack(
    val id: String,
    val url: String,
    val title: String,
    val artist: String,
    val durationSeconds: Long,
    val thumbnailUrl: String?
)

/** A track plus the direct audio stream picked for download. */
data class ResolvedAudio(
    val track: YtTrack,
    val streamUrl: String,
    val extension: String,
    val mimeType: String,
    val bitrate: Int
)

/**
 * Plain-JVM YouTube Music access: search, stream resolution and chunked download.
 * Everything here blocks, so call it from [kotlinx.coroutines.Dispatchers.IO].
 */
class YouTubeMusicClient(private val http: OkHttpClient) {

    private val youtube = ServiceList.YouTube

    init {
        NewPipe.init(NewPipeDownloader(http))
    }

    /** Searches YouTube Music, songs only. */
    fun search(query: String): List<YtTrack> {
        val handler = youtube.searchQHFactory.fromQuery(
            query,
            listOf(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
            ""
        )
        return SearchInfo.getInfo(youtube, handler).relatedItems
            .filterIsInstance<StreamInfoItem>()
            .mapNotNull { item ->
                val id = videoIdOf(item.url) ?: return@mapNotNull null
                YtTrack(
                    id = id,
                    url = item.url,
                    title = item.name,
                    artist = cleanArtist(item.uploaderName),
                    durationSeconds = item.duration,
                    thumbnailUrl = item.thumbnails.maxByOrNull { it.height }?.url
                )
            }
    }

    /** Fetches stream info for a YouTube / YouTube Music link and picks the best audio stream. */
    fun resolve(url: String): ResolvedAudio {
        val info = StreamInfo.getInfo(youtube, url)
        val stream = pickAudioStream(info.audioStreams)
            ?: throw IOException("No downloadable audio stream for this track")
        val format = stream.format ?: MediaFormat.M4A
        val track = YtTrack(
            id = info.id,
            url = info.url,
            title = info.name,
            artist = cleanArtist(info.uploaderName),
            durationSeconds = info.duration,
            thumbnailUrl = info.thumbnails.maxByOrNull { it.height }?.url
        )
        return ResolvedAudio(
            track = track,
            streamUrl = stream.content,
            extension = format.suffix,
            mimeType = format.mimeType,
            bitrate = stream.averageBitrate
        )
    }

    /**
     * Downloads [audio] into [out] using HTTP range requests. googlevideo throttles or cuts off
     * long single requests, so the file is fetched in [CHUNK_SIZE] pieces.
     */
    suspend fun download(
        audio: ResolvedAudio,
        out: OutputStream,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ) {
        var position = 0L
        var total = -1L
        var failures = 0
        val buffer = ByteArray(64 * 1024)

        while (total < 0 || position < total) {
            currentCoroutineContext().ensureActive()
            val request = streamRequest(audio.streamUrl)
                .header("Range", "bytes=$position-${position + CHUNK_SIZE - 1}")
                .build()
            try {
                http.newCall(request).execute().use { response ->
                    val body = response.body
                    if ((response.code != 206 && response.code != 200) || body == null) {
                        throw IOException("HTTP ${response.code} while downloading")
                    }
                    if (response.code == 200 && position > 0) {
                        throw IOException("Server ignored the range request")
                    }
                    total = if (response.code == 206) {
                        response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                            ?: throw IOException("Missing Content-Range")
                    } else {
                        body.contentLength()
                    }
                    body.byteStream().use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            position += read
                            onProgress(position, total)
                        }
                    }
                    // Whole file in one 200 response, possibly without a Content-Length.
                    if (response.code == 200) total = position
                }
                failures = 0
            } catch (e: IOException) {
                // Partial bytes already written are kept; the next request resumes at `position`.
                if (++failures >= MAX_RETRIES) throw e
                delay(1_000L * failures)
            }
            if (total == 0L) throw IOException("Empty audio stream")
        }
        out.flush()
    }

    /** Pulls a YouTube / YouTube Music video link out of arbitrary shared text. */
    fun extractUrl(text: String): String? =
        URL_REGEX.findAll(text).map { it.value }.firstOrNull { videoIdOf(it) != null }

    fun videoIdOf(url: String): String? = try {
        youtube.streamLHFactory.getId(url)
    } catch (e: Exception) {
        null
    }

    private fun streamRequest(url: String): okhttp3.Request.Builder {
        val builder = okhttp3.Request.Builder().url(url)
        return when {
            YoutubeParsingHelper.isVisionOsStreamingUrl(url) ->
                builder.header("User-Agent", YoutubeParsingHelper.getVisionOsUserAgent(null))
            else -> builder
                .header("User-Agent", NewPipeDownloader.BROWSER_USER_AGENT)
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/")
        }
    }

    private fun pickAudioStream(streams: List<AudioStream>): AudioStream? {
        val candidates = streams.filter {
            it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !it.content.isNullOrEmpty()
        }
        // Skip dubbed / descriptive tracks when an original one exists.
        val originals = candidates.filter {
            it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL
        }.ifEmpty { candidates }
        // M4A first: MediaStore reads its duration reliably, which the library query needs.
        return originals.maxWithOrNull(
            compareBy<AudioStream> { it.format == MediaFormat.M4A }.thenBy { it.averageBitrate }
        )
    }

    private fun cleanArtist(name: String?): String =
        name.orEmpty().removeSuffix(" - Topic").ifBlank { "Unknown artist" }

    companion object {
        private const val CHUNK_SIZE = 1L * 1024 * 1024
        private const val MAX_RETRIES = 3
        private val URL_REGEX = Regex("""https?://\S+""")
    }
}
