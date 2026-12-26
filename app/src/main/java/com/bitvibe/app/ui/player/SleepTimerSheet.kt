package com.bitvibe.app.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bitvibe.app.domain.player.MusicController
import com.bitvibe.app.ui.theme.TextGrey
import kotlinx.coroutines.delay

private val SLEEP_PRESETS = listOf(5, 10, 15, 30, 45, 60, 90)

/** Pick when playback should stop: after a number of minutes, or when the current song ends. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(
    musicController: MusicController,
    accent: Color,
    onDismiss: () -> Unit
) {
    val remaining = rememberSleepRemaining(musicController)
    val endOfSong by musicController.sleepAtEndOfSong.collectAsStateWithLifecycle()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        com.bitvibe.app.ui.theme.UiScaled {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
        ) {
            Text("Sleep timer", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                when {
                    remaining != null -> "Music stops in ${formatCountdown(remaining)}"
                    endOfSong -> "Music stops when this song ends"
                    else -> "Music fades out and pauses when the time is up."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (remaining != null || endOfSong) accent else TextGrey
            )
            Spacer(modifier = Modifier.height(16.dp))

            SLEEP_PRESETS.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    row.forEach { minutes ->
                        PillButton(
                            text = if (minutes < 60 || minutes % 60 != 0) "$minutes min" else "${minutes / 60} h",
                            active = false,
                            accent = accent,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                musicController.setSleepTimer(minutes)
                                onDismiss()
                            }
                        )
                    }
                    // Keep the last row's buttons the same width as the others.
                    repeat(4 - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PillButton(
                    text = "End of song",
                    active = endOfSong,
                    accent = accent,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        musicController.setSleepAtEndOfSong()
                        onDismiss()
                    }
                )
                if (remaining != null || endOfSong) {
                    PillButton(
                        text = "Turn off",
                        active = false,
                        accent = accent,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            musicController.cancelSleepTimer()
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
    }
}

/** Milliseconds left on the sleep timer, ticking every second; null when no countdown runs. */
@Composable
fun rememberSleepRemaining(musicController: MusicController): Long? {
    val endsAt by musicController.sleepTimerEndsAt.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endsAt) {
        while (endsAt != null) {
            now = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    return endsAt?.let { (it - now).coerceAtLeast(0L) }
}

/** 1:05:09 or 12:34. */
fun formatCountdown(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
