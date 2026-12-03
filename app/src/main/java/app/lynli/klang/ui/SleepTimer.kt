@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)
package app.lynli.klang.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lynli.klang.MusicState
import app.lynli.klang.MusicViewModel
import app.lynli.klang.R
import app.lynli.klang.playback.SleepTimerMode
import kotlin.math.roundToInt

private const val MinSleepMinutes = 5
private const val MaxSleepMinutes = 180
private val SleepPresetRows = listOf(
    listOf(15, 30, 45),
    listOf(60, 90, 120),
)

/**
 * Native Material 3 Expressive sleep timer sheet backed by [app.lynli.klang.playback.SleepTimerController]
 * and [app.lynli.klang.playback.PlaybackService].
 */
@Composable
internal fun SleepTimerSheet(state: MusicState, model: MusicViewModel, dismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = MaterialTheme.colorScheme
    val active = state.sleepActive
    val isPodcast = state.current?.isPodcast == true
    val endOfItemLabel = if (isPodcast) "End of current episode" else "End of current track"

    var endOfTrackSelected by remember(state.sleepMode) {
        mutableStateOf(state.sleepMode == SleepTimerMode.END_OF_TRACK)
    }
    var selectedMinutes by remember(state.sleepMode, state.sleepMinutes) {
        val initial = when {
            state.sleepMode == SleepTimerMode.DURATION && state.sleepRemaining > 0L ->
                ((state.sleepRemaining + 59_999L) / 60_000L).toInt().coerceIn(MinSleepMinutes, MaxSleepMinutes)
            state.sleepMinutes > 0 -> state.sleepMinutes.coerceIn(MinSleepMinutes, MaxSleepMinutes)
            else -> 30
        }
        mutableIntStateOf(initial)
    }

    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = sheet,
        containerColor = colors.surfaceContainerLow,
        shape = KlangSheetShape,
        dragHandle = { BottomSheetDefaults.DragHandle(modifier = Modifier.padding(top = 10.dp)) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Header
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("Sleep timer", style = MaterialTheme.typography.headlineSmallEmphasized)
                    Text(
                        if (active) "Audio gently fades out and pauses when time is up."
                        else "Automatically fade out and pause playback.",
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                IconButton(onClick = dismiss, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Close, "Close sleep timer")
                }
            }

            // Live active timer hero card
            AnimatedVisibility(
                visible = active,
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = colors.onPrimaryContainer.copy(alpha = 0.14f),
                                contentColor = colors.onPrimaryContainer,
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(ImageVector.vectorResource(R.drawable.timer), null, Modifier.size(22.dp))
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (state.sleepMode == SleepTimerMode.END_OF_TRACK) "Active" else "Time remaining",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onPrimaryContainer.copy(alpha = 0.78f),
                                )
                                Text(
                                    if (state.sleepMode == SleepTimerMode.END_OF_TRACK) endOfItemLabel
                                    else remainingText(state.sleepRemaining),
                                    style = if (state.sleepMode == SleepTimerMode.END_OF_TRACK)
                                        MaterialTheme.typography.titleLargeEmphasized
                                    else MaterialTheme.typography.headlineMediumEmphasized.copy(fontFeatureSettings = "tnum"),
                                    color = colors.onPrimaryContainer,
                                )
                            }
                        }

                        if (state.sleepMode == SleepTimerMode.DURATION && state.sleepTotalMs > 0L) {
                            LinearWavyProgressIndicator(
                                progress = { (state.sleepRemaining.toFloat() / state.sleepTotalMs.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = colors.onPrimaryContainer,
                                trackColor = colors.onPrimaryContainer.copy(alpha = 0.2f),
                            )
                        }

                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (state.sleepMode == SleepTimerMode.DURATION) {
                                FilledTonalButton(
                                    onClick = { model.extendSleep(5) },
                                    modifier = Modifier.weight(1f),
                                    shapes = ButtonDefaults.shapes(),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = colors.onPrimaryContainer.copy(alpha = 0.14f),
                                        contentColor = colors.onPrimaryContainer,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("5 min")
                                }
                                FilledTonalButton(
                                    onClick = { model.extendSleep(15) },
                                    modifier = Modifier.weight(1f),
                                    shapes = ButtonDefaults.shapes(),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = colors.onPrimaryContainer.copy(alpha = 0.14f),
                                        contentColor = colors.onPrimaryContainer,
                                    ),
                                ) {
                                    Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("15 min")
                                }
                            }
                            Button(
                                onClick = { model.sleep(0); dismiss() },
                                modifier = if (state.sleepMode == SleepTimerMode.DURATION) Modifier.weight(1f) else Modifier.fillMaxWidth(),
                                shapes = ButtonDefaults.shapes(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.onPrimaryContainer,
                                    contentColor = colors.primaryContainer,
                                ),
                            ) {
                                Text("Turn off")
                            }
                        }
                    }
                }
            }

            // Symmetric 2x3 M3 Expressive connected ToggleButton preset grid
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Duration",
                    Modifier.padding(start = 4.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SleepPresetRows.forEach { rowPresets ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            rowPresets.forEachIndexed { index, preset ->
                                val selected = !endOfTrackSelected && selectedMinutes == preset
                                val shapes = when (index) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    rowPresets.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                }
                                ToggleButton(
                                    checked = selected,
                                    onCheckedChange = {
                                        endOfTrackSelected = false
                                        selectedMinutes = preset
                                    },
                                    modifier = Modifier.weight(1f),
                                    shapes = shapes,
                                ) {
                                    Text(
                                        formatSleepPresetCompact(preset),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Fine-grained custom duration slider card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = colors.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Custom length", style = MaterialTheme.typography.titleSmallEmphasized)
                        val fastFade = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                        AnimatedContent(
                            targetState = selectedMinutes,
                            transitionSpec = { fadeIn(fastFade) togetherWith fadeOut(fastFade) },
                            label = "Custom sleep minutes",
                        ) { value ->
                            Surface(
                                shape = CircleShape,
                                color = if (!endOfTrackSelected) colors.secondaryContainer else colors.surfaceContainerHighest,
                                contentColor = if (!endOfTrackSelected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                            ) {
                                Text(
                                    formatSleepPreset(value),
                                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    val durationSlider = remember {
                        SliderState(trackRange = MinSleepMinutes.toFloat()..MaxSleepMinutes.toFloat())
                    }
                    durationSlider.value = selectedMinutes.toFloat()
                    Slider(
                        state = durationSlider,
                        onValueChange = { raw ->
                            endOfTrackSelected = false
                            selectedMinutes = ((raw / 5f).roundToInt() * 5).coerceIn(MinSleepMinutes, MaxSleepMinutes)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Sleep timer duration in minutes" },
                    )
                }
            }

            // End of current episode / track option
            val endContainer = if (endOfTrackSelected) colors.secondaryContainer else colors.surfaceContainerHigh
            val endContent = if (endOfTrackSelected) colors.onSecondaryContainer else colors.onSurface
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .selectable(
                        selected = endOfTrackSelected,
                        role = Role.RadioButton,
                        onClick = { endOfTrackSelected = true },
                    ),
                leadingContent = {
                    Surface(
                        shape = CircleShape,
                        color = if (endOfTrackSelected) colors.onSecondaryContainer.copy(alpha = 0.14f) else colors.surfaceContainerHighest,
                        contentColor = endContent,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.SkipNext, null, Modifier.size(20.dp))
                        }
                    }
                },
                supportingContent = {
                    Text(
                        if (isPodcast) "Pause when this episode finishes" else "Pause when this song finishes",
                        color = endContent.copy(alpha = 0.78f),
                    )
                },
                trailingContent = {
                    RadioButton(
                        selected = endOfTrackSelected,
                        onClick = null,
                        colors = RadioButtonDefaults.colors(
                            selectedColor = endContent,
                            unselectedColor = colors.onSurfaceVariant,
                        ),
                    )
                },
                colors = ListItemDefaults.segmentedColors(
                    containerColor = endContainer,
                    contentColor = endContent,
                ),
            ) {
                Text(endOfItemLabel, style = MaterialTheme.typography.titleMediumEmphasized)
            }

            // Primary action CTA
            Button(
                onClick = {
                    if (endOfTrackSelected) model.sleepEndOfTrack() else model.sleep(selectedMinutes)
                    dismiss()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(ImageVector.vectorResource(R.drawable.timer), null, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    when {
                        endOfTrackSelected && active -> "Switch to ${endOfItemLabel.lowercase()}"
                        endOfTrackSelected -> "Stop at ${endOfItemLabel.lowercase()}"
                        active -> "Update timer · ${formatSleepPreset(selectedMinutes)}"
                        else -> "Start timer · ${formatSleepPreset(selectedMinutes)}"
                    },
                )
            }
        }
    }
}

internal fun sleepTimerMenuLabel(state: MusicState): String = when (state.sleepMode) {
    SleepTimerMode.OFF -> "Sleep timer"
    SleepTimerMode.END_OF_TRACK ->
        if (state.current?.isPodcast == true) "Sleep timer · End of episode" else "Sleep timer · End of track"
    SleepTimerMode.DURATION -> "Sleep timer · ${remainingText(state.sleepRemaining)}"
}

private fun formatSleepPreset(minutes: Int): String = when {
    minutes >= 60 && minutes % 60 == 0 -> "${minutes / 60} hr"
    minutes >= 60 -> "${minutes / 60} hr ${minutes % 60} min"
    else -> "$minutes min"
}

private fun formatSleepPresetCompact(minutes: Int): String = when (minutes) {
    60 -> "1 hr"
    90 -> "1.5 hr"
    120 -> "2 hr"
    else -> "$minutes min"
}

internal fun remainingText(milliseconds: Long): String {
    val total = (milliseconds / 1000).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
