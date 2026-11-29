package com.bitvibe.app

import com.bitvibe.app.data.youtube.YouTubeMusicClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * Hits the real YouTube Music servers. Skipped unless run with -Dbitvibe.liveTests=true:
 *   ./gradlew :app:testDebugUnitTest --tests '*YouTubeMusicClientSmokeTest*' -Dbitvibe.liveTests=true
 */
class YouTubeMusicClientSmokeTest {

    private val client by lazy {
        YouTubeMusicClient(OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build())
    }

    @Test
    fun extractsUrlFromSharedText() {
        assumeTrue(System.getProperty("bitvibe.liveTests") == "true")
        val text = "Check this out https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=abc"
        assertEquals("https://music.youtube.com/watch?v=dQw4w9WgXcQ&si=abc", client.extractUrl(text))
        assertEquals("dQw4w9WgXcQ", client.videoIdOf("https://youtu.be/dQw4w9WgXcQ"))
    }

    @Test
    fun searchResolveAndDownloadSong() = runBlocking {
        assumeTrue(System.getProperty("bitvibe.liveTests") == "true")

        val results = client.search("Daft Punk Get Lucky")
        println("search -> ${results.size} results; first: ${results.firstOrNull()}")
        assertTrue("no search results", results.isNotEmpty())

        val audio = client.resolve(results.first().url)
        println("resolved -> ${audio.track.artist} - ${audio.track.title} (${audio.extension}, ${audio.bitrate} bps)")
        assertTrue(audio.streamUrl.startsWith("https://"))

        val out = ByteArrayOutputStream()
        var lastTotal = 0L
        client.download(audio, out) { _, total -> lastTotal = total }
        println("downloaded ${out.size()} bytes (expected $lastTotal)")
        assertEquals(lastTotal, out.size().toLong())
        assertTrue("file suspiciously small", out.size() > 500_000)
        if (audio.extension == "m4a") {
            // MP4 container: bytes 4..8 are the "ftyp" box type.
            assertEquals("ftyp", String(out.toByteArray(), 4, 4))
        }
    }
}
