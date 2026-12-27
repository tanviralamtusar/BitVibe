package com.bitvibe.app.di

import android.content.Context
import com.bitvibe.app.BitVibeApp
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {

    @Binds
    @Singleton
    abstract fun bindMediaRepository(
        mediaRepositoryImpl: com.bitvibe.app.data.repository.MediaRepositoryImpl
    ): com.bitvibe.app.domain.repository.MediaRepository

    @Binds
    @Singleton
    abstract fun bindMusicController(
        musicControllerImpl: com.bitvibe.app.data.player.MusicControllerImpl
    ): com.bitvibe.app.domain.player.MusicController

    companion object {
        @Provides
        @Singleton
        fun provideApplication(@ApplicationContext app: Context): BitVibeApp {
            return app as BitVibeApp
        }
        
        @Provides
        @Singleton
        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        fun provideExoPlayer(@ApplicationContext context: Context): androidx.media3.exoplayer.ExoPlayer {
            val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
                .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
                .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                .build()
                
            return androidx.media3.exoplayer.ExoPlayer.Builder(context)
                .setAudioAttributes(audioAttributes, true)
                .setHandleAudioBecomingNoisy(true)
                // Keeps the CPU awake while playing with the screen off (also lets the sleep timer fire on time).
                .setWakeMode(androidx.media3.common.C.WAKE_MODE_LOCAL)
                // Music is local files, so a big read-ahead buys nothing: buffer up to 30 s or
                // 4 MB instead of the default 50 s / ~13 MB.
                .setLoadControl(
                    androidx.media3.exoplayer.DefaultLoadControl.Builder()
                        .setBufferDurationsMs(15_000, 30_000, 1_000, 2_000)
                        .setTargetBufferBytes(4 * 1024 * 1024)
                        .setPrioritizeTimeOverSizeThresholds(false)
                        .build()
                )
                .build()
        }

        @Provides
        @Singleton
        fun provideAppDatabase(@ApplicationContext context: Context): com.bitvibe.app.data.local.AppDatabase {
            return androidx.room.Room.databaseBuilder(
                context,
                com.bitvibe.app.data.local.AppDatabase::class.java,
                "bitvibe_db"
            ).addMigrations(com.bitvibe.app.data.youtube.MIGRATION_1_2).build()
        }

        @Provides
        @Singleton
        fun providePlaylistDao(db: com.bitvibe.app.data.local.AppDatabase): com.bitvibe.app.data.local.PlaylistDao {
            return db.playlistDao()
        }

        @Provides
        @Singleton
        fun provideYouTubeFavoriteDao(db: com.bitvibe.app.data.local.AppDatabase): com.bitvibe.app.data.youtube.YouTubeFavoriteDao {
            return db.youTubeFavoriteDao()
        }
    }
}
