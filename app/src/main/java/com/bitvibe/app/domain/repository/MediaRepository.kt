package com.bitvibe.app.domain.repository

import com.bitvibe.app.data.model.AudioFile
import kotlinx.coroutines.flow.Flow

interface MediaRepository {
    fun getAllAudio(): Flow<List<AudioFile>>
    suspend fun scanMedia()
    /** Scans only if no scan has completed yet in this process. */
    suspend fun scanMediaIfNeeded()
}
