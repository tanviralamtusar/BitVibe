package com.bitvibe.app

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.bitvibe.app.data.youtube.YouTubeDownloadRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Target for "Share → BeatVibe" in YouTube / YouTube Music. It has no UI: it starts the download
 * of the shared track's audio, shows a toast and closes, leaving the user in the sharing app.
 */
@AndroidEntryPoint
class ShareDownloadActivity : ComponentActivity() {

    @Inject
    lateinit var downloads: YouTubeDownloadRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent?.takeIf { it.action == Intent.ACTION_SEND }
            ?.let { it.getStringExtra(Intent.EXTRA_TEXT) ?: it.getStringExtra(Intent.EXTRA_SUBJECT) }
        val started = text != null && downloads.downloadFromSharedText(text)
        Toast.makeText(
            applicationContext,
            if (started) "Downloading to Music/BeatVibe…" else "That isn't a YouTube link",
            Toast.LENGTH_SHORT
        ).show()
        finish()
    }
}
