package com.bitvibe.app.data.repository

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.bitvibe.app.data.art.AlbumArt
import com.bitvibe.app.data.model.AudioFile
import com.bitvibe.app.domain.repository.MediaRepository
import com.bitvibe.app.domain.repository.MusicFolder
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlin.coroutines.resume

class MediaRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository
) : MediaRepository {

    /** One MediaStore row, before the user's library filters are applied. */
    private class ScannedTrack(val file: AudioFile, val mimeType: String, val folder: String)

    private data class Filters(val minSeconds: Int, val ignoreVideo: Boolean, val excluded: Set<String>)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _audioFiles = MutableStateFlow<List<AudioFile>>(emptyList())
    private val _folders = MutableStateFlow<List<MusicFolder>>(emptyList())
    private val _scanning = MutableStateFlow(false)

    @Volatile
    private var scanned: List<ScannedTrack> = emptyList()

    @Volatile
    private var hasScanned = false

    private val filters: Flow<Filters> = combine(
        settings.minTrackSeconds,
        settings.ignoreVideo,
        settings.excludedFolders
    ) { minSeconds, ignoreVideo, excluded -> Filters(minSeconds, ignoreVideo, excluded) }

    init {
        // Changing a library setting re-filters what was already scanned; no new scan needed.
        scope.launch {
            filters.drop(1).collect { if (hasScanned) applyFilters(it) }
        }
    }

    override fun getAllAudio(): Flow<List<AudioFile>> = _audioFiles.asStateFlow()

    override fun getFolders(): Flow<List<MusicFolder>> = _folders.asStateFlow()

    override fun isScanning(): Flow<Boolean> = _scanning.asStateFlow()

    override suspend fun scanMediaIfNeeded() {
        if (!hasScanned) scanMedia()
    }

    override suspend fun scanMedia() = withContext(Dispatchers.IO) {
        _scanning.value = true
        try {
            scanned = queryMediaStore()
            hasScanned = true
            applyFilters(filters.first())
        } finally {
            _scanning.value = false
        }
    }

    override suspend fun fullRescan() {
        _scanning.value = true
        try {
            withContext(Dispatchers.IO) { askAndroidToRescan() }
        } finally {
            _scanning.value = false
        }
        scanMedia()
    }

    private fun applyFilters(f: Filters) {
        val passing = scanned.filter { track ->
            track.file.duration >= f.minSeconds * 1000L &&
                !(f.ignoreVideo && track.mimeType.startsWith("video/"))
        }
        _folders.value = passing
            .groupBy { it.folder }
            .filterKeys { it.isNotEmpty() }
            .map { (path, tracks) ->
                MusicFolder(
                    path = path,
                    name = File(path).name.ifEmpty { path },
                    songCount = tracks.size,
                    included = path !in f.excluded
                )
            }
            .sortedBy { it.name.lowercase() }
        _audioFiles.value = passing.filter { it.folder !in f.excluded }.map { it.file }
    }

    private fun queryMediaStore(): List<ScannedTrack> {
        val result = mutableListOf<ScannedTrack>()

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.MIME_TYPE
        )

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} ASC"

        try {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val pathColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                val albumIdColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val mimeColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idColumn)
                    val path = cursor.getString(pathColumn) ?: ""
                    val title = cleanTitle(
                        cursor.getString(titleColumn)?.takeIf { it.isNotBlank() }
                            ?: File(path).nameWithoutExtension
                    )
                    // MediaStore reports missing tags as null or "<unknown>".
                    val artist = cursor.getString(artistColumn)
                        ?.takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING } ?: "Unknown artist"
                    val album = cursor.getString(albumColumn)
                        ?.takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING } ?: ""
                    val duration = cursor.getLong(durationColumn)
                    val albumId = cursor.getLong(albumIdColumn)

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                        id
                    )

                    val audioFile = AudioFile(
                        id = id,
                        title = title,
                        artist = artist,
                        album = album,
                        duration = duration,
                        path = path,
                        albumArtUri = AlbumArt.uriFor(id, albumId),
                        contentUri = contentUri
                    )
                    result.add(
                        ScannedTrack(
                            file = audioFile,
                            mimeType = cursor.getString(mimeColumn)?.lowercase() ?: "",
                            folder = File(path).parent ?: ""
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e("MediaRepository", "Error scanning media", e)
        }
        return result
    }

    /**
     * Has Android's media scanner re-read the folders music lives in, plus the usual Music and
     * Download folders, so new, moved and re-tagged files show up. On Android 10+ the scanner
     * walks a folder itself; on older versions each audio file is handed over one by one.
     */
    private suspend fun askAndroidToRescan() {
        val roots = buildSet {
            scanned.mapTo(this) { it.folder }
            add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).absolutePath)
            add(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath)
        }.filter { it.isNotEmpty() && File(it).isDirectory }

        val paths = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            roots
        } else {
            roots.flatMap { root ->
                File(root).walkTopDown().maxDepth(4)
                    .filter { it.isFile && it.extension.lowercase() in AUDIO_EXTENSIONS }
                    .map { it.absolutePath }
                    .toList()
            }.distinct()
        }
        if (paths.isEmpty()) return

        // Wait for the scanner to report back on every path, but never hang the screen on it.
        withTimeoutOrNull(FULL_RESCAN_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val left = AtomicInteger(paths.size)
                MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
                    if (left.decrementAndGet() == 0 && cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    /** Untagged files get their file name as title; "1_A.M_Study_Session" reads better with spaces. */
    private fun cleanTitle(raw: String): String =
        if (raw.contains('_') && !raw.contains(' ')) raw.replace('_', ' ').trim() else raw.trim()

    private companion object {
        const val FULL_RESCAN_TIMEOUT_MS = 60_000L
        val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma", "webm", "amr", "mka")
    }
}
