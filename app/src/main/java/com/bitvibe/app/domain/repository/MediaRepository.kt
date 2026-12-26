package com.bitvibe.app.domain.repository

import com.bitvibe.app.data.model.AudioFile
import kotlinx.coroutines.flow.Flow

interface MediaRepository {
    fun getAllAudio(): Flow<List<AudioFile>>
    /** Every folder that holds songs (after the short/video filters), including the ones the user turned off. */
    fun getFolders(): Flow<List<MusicFolder>>
    /** True while a scan is running. */
    fun isScanning(): Flow<Boolean>
    suspend fun scanMedia()
    /** Scans only if no scan has completed yet in this process. */
    suspend fun scanMediaIfNeeded()
    /** Asks Android to re-read the music files on storage (new, moved or re-tagged files), then scans. */
    suspend fun fullRescan()
}

data class MusicFolder(
    val path: String,
    val name: String,
    val songCount: Int,
    val included: Boolean
)
