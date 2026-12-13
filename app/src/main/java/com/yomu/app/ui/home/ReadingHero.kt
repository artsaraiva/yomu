package com.yomu.app.ui.home

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.yomu.app.R
import com.yomu.app.ui.inlineLabel
import com.yomu.app.ui.theme.LocalYomuColors
import com.yomu.app.ui.theme.PaperAction
import com.yomu.app.ui.theme.PaperButton
import com.yomu.app.ui.theme.PaperSurface

private val STEPS = listOf(R.string.home_step_start, R.string.home_step_open_app, R.string.home_step_tap_mark)

/** The glyph of Yomu's floating button, which no language translates. */
private const val MARK = "読"

/**
 * Home's reading control. While reading is off it is the one accent action on Home, over the three steps to a first
 * page; while on it teaches the overlay's gestures, which the overlay itself can't explain, and stopping is a quiet
 * button; before setup is done it leads to setup. Start and stop are one switch to TalkBack.
 */
@Composable
internal fun ReadingHero(state: HomeUiState, onStart: () -> Unit, onStop: () -> Unit, onFinishSetup: () -> Unit) {
    PaperSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when (state.readingStatus) {
                ReadingStatus.Off -> ReadingOff(stringResource(state.targetLanguage.inlineLabel), onStart)
                ReadingStatus.On -> ReadingOn(onStop)
                ReadingStatus.NotReady -> NotReady(state.readiness, onFinishSetup)
            }
        }
    }
}

@Composable
private fun ReadingOff(language: String, onStart: () -> Unit) {
    val status = stringResource(R.string.home_reading_off)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Overline(status)
        Text(stringResource(R.string.home_read_any_app, language), style = MaterialTheme.typography.headlineMedium)
    }
    PaperAction(
        onClick = onStart, accented = true,
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics { role = Role.Switch; stateDescription = status }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.PlayArrow, contentDescription = null)
            Text(stringResource(R.string.home_start_reading), style = MaterialTheme.typography.titleLarge)
        }
    }
    // Three columns of caption text don't fit once the reader's font is large, so the steps stack.
    if (LocalDensity.current.fontScale > 1.3f) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            STEPS.forEachIndexed { index, step ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StepNumber(index + 1)
                    Caption(stringResource(step))
                }
            }
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            STEPS.forEachIndexed { index, step ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StepNumber(index + 1)
                    Caption(stringResource(step), TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun ReadingOn(onStop: () -> Unit) {
    val colors = LocalYomuColors.current
    val status = stringResource(R.string.home_reading_on)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Check, contentDescription = null, tint = Color(colors.success), modifier = Modifier.size(20.dp))
            Overline(status, Color(colors.success))
        }
        Text(stringResource(R.string.home_open_manga_app), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.home_button_waiting), style = MaterialTheme.typography.bodyMedium)
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Gesture(R.string.home_gesture_tap, R.string.home_gesture_tap_effect, R.string.home_gesture_tap_spoken) { YomuMark(32.dp) }
        Gesture(R.string.home_gesture_hold, R.string.home_gesture_hold_effect, R.string.home_gesture_hold_spoken) {
            Box(Modifier.border(2.dp, Color(colors.inkMuted), CircleShape).padding(4.dp)) { YomuMark(32.dp) }
        }
        Gesture(R.string.home_gesture_bubble, R.string.home_gesture_bubble_effect, R.string.home_gesture_bubble_spoken) {
            val bubble = RoundedCornerShape(50)
            Box(Modifier.size(32.dp, 26.dp).background(Color.White, bubble).border(2.dp, Color(colors.ink), bubble))
        }
    }
    PaperAction(onClick = onStop, modifier = Modifier.fillMaxWidth().semantics { role = Role.Switch; stateDescription = status }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(StopSquare, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(R.string.home_stop_reading), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun NotReady(readiness: Readiness, onFinishSetup: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Overline(stringResource(R.string.home_needs_setup))
        Text(stringResource(R.string.home_finish_setup_to_read), style = MaterialTheme.typography.headlineMedium)
    }
    Text(stringResource(when (readiness) {
        Readiness.NeedsModels -> R.string.home_needs_models
        Readiness.NeedsPermission -> R.string.home_needs_permission
        Readiness.NeedsBoth -> R.string.home_needs_both
        Readiness.Ready -> R.string.home_needs_short_setup
    }))
    PaperButton(stringResource(R.string.home_finish_setup), onFinishSetup, Modifier.fillMaxWidth())
}

/**
 * One overlay gesture: its picture in a column as wide as the widest one, then what it does, [effect] with [action]
 * in bold where its `%1$s` stands. TalkBack reads [spoken], which names what the picture shows.
 */
@Composable
private fun Gesture(@StringRes action: Int, @StringRes effect: Int, @StringRes spoken: Int, picture: @Composable () -> Unit) {
    val actionText = stringResource(action)
    val line = stringResource(effect, actionText)
    val start = line.indexOf(actionText)
    val spokenText = stringResource(spoken)
    Row(
        Modifier.clearAndSetSemantics { contentDescription = spokenText },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) { picture() }
        Text(
            buildAnnotatedString {
                if (start < 0) append(line) else {
                    append(line.substring(0, start))
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(actionText) }
                    append(line.substring(start + actionText.length))
                }
            },
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun Overline(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text.uppercase(), color = color,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.07.em)
    )
}

@Composable
private fun Caption(text: String, align: TextAlign = TextAlign.Start) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = align)
}

@Composable
private fun StepNumber(number: Int) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val size = 28.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Box(Modifier.size(size).border(2.dp, muted, CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        Text(number.toString(), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = muted)
    }
}

/** Yomu's mark, the 読 of the floating button; it keeps its size whatever the reader's font scale. */
@Composable
internal fun YomuMark(size: Dp) {
    val colors = LocalYomuColors.current
    Box(Modifier.size(size).background(Color(colors.accent), CircleShape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        val fontSize = with(LocalDensity.current) { (size * 0.55f).toSp() }
        Text(MARK, color = Color(colors.onAccent), fontSize = fontSize, fontWeight = FontWeight.Bold)
    }
}
