package com.bitvibe.app.ui.common

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bitvibe.app.ui.theme.TextMuted

/** The letters of the fast-scroll bar; '#' collects digits, symbols and non-Latin titles. */
val ALPHABET: List<Char> = listOf('#') + ('A'..'Z')

/** The index letter for [title]: its first letter A–Z, or '#'. */
fun indexLetter(title: String): Char {
    val c = title.trimStart().firstOrNull()?.uppercaseChar() ?: return '#'
    return if (c in 'A'..'Z') c else '#'
}

/**
 * A–Z bar for the side of a long list. Tap or drag along it; [onLetter] gets each letter the
 * finger passes over (only letters in [available] are bright, but every letter can be picked so
 * the list jumps to the nearest one). [onDragging] reports when a touch starts and ends.
 */
@Composable
fun AlphabetScroller(
    available: Set<Char>,
    accent: Color,
    onLetter: (Char) -> Unit,
    onDragging: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    var barHeight by remember { mutableFloatStateOf(1f) }
    var lastLetter by remember { mutableIntStateOf(-1) }
    // The gesture handlers outlive recompositions; always call the latest callbacks.
    val latestOnLetter by rememberUpdatedState(onLetter)
    val latestOnDragging by rememberUpdatedState(onDragging)

    fun pick(y: Float) {
        val i = (y / barHeight * ALPHABET.size).toInt().coerceIn(0, ALPHABET.lastIndex)
        if (i != lastLetter) {
            lastLetter = i
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            latestOnLetter(ALPHABET[i])
        }
    }

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(24.dp)
            .padding(vertical = 8.dp)
            .pointerInput(Unit) {
                barHeight = size.height.toFloat().coerceAtLeast(1f)
                detectTapGestures(
                    onPress = { offset ->
                        latestOnDragging(true)
                        lastLetter = -1
                        pick(offset.y)
                        tryAwaitRelease()
                        latestOnDragging(false)
                    }
                )
            }
            .pointerInput(Unit) {
                barHeight = size.height.toFloat().coerceAtLeast(1f)
                detectVerticalDragGestures(
                    onDragStart = { offset -> latestOnDragging(true); pick(offset.y) },
                    onDragEnd = { latestOnDragging(false) },
                    onDragCancel = { latestOnDragging(false) }
                ) { change, _ ->
                    change.consume()
                    pick(change.position.y)
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly
    ) {
        ALPHABET.forEach { letter ->
            val has = letter in available
            Text(
                letter.toString(),
                fontSize = 10.sp,
                fontWeight = if (has) FontWeight.Bold else FontWeight.Normal,
                color = if (has) accent else TextMuted.copy(alpha = 0.5f),
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

/**
 * Where the list should jump for [letter]: the first item at that letter, or failing that the
 * next letter that has items (else the last one before it). [firstIndex] maps letters to item indexes.
 */
fun jumpIndex(letter: Char, firstIndex: Map<Char, Int>): Int? {
    firstIndex[letter]?.let { return it }
    val pos = ALPHABET.indexOf(letter)
    ALPHABET.drop(pos + 1).firstNotNullOfOrNull { firstIndex[it] }?.let { return it }
    return ALPHABET.take(pos).reversed().firstNotNullOfOrNull { firstIndex[it] }
}
