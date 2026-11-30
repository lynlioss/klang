package app.lynli.klang.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lynli.klang.BuildConfig
import app.lynli.klang.MusicViewModel
import app.lynli.klang.data.Track
import kotlinx.coroutines.delay

@Composable
internal fun PlaybackDiagnosticsMenuItem(track: Track, model: MusicViewModel, closeMenu: () -> Unit) {
    DropdownMenuItem(text = { Text("Playback diagnostics") }, onClick = {
        closeMenu()
        model.showPlaybackDiagnostics(track)
    }, leadingIcon = { Icon(Icons.Rounded.Info, null) })
}

@Composable
internal fun PlaybackDiagnosticsDialog(track: Track, model: MusicViewModel) {
    val attempts by model.playbackDiagnostics.attempts.collectAsStateWithLifecycle()
    val attempt = attempts[track.id]
    val context = LocalContext.current
    key(attempt) {
        val timeline = attempt?.timeline?.collectAsStateWithLifecycle()?.value
        var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
        LaunchedEffect(timeline?.finishedAt) {
            if (timeline != null && timeline.finishedAt == null) {
                while (true) {
                    now = SystemClock.elapsedRealtime()
                    delay(200)
                }
            }
        }

        val elapsed = timeline?.let { ((it.finishedAt ?: now) - it.startedAt).coerceAtLeast(0) }
        val status = timeline?.outcome ?: "Playback in progress"
        val steps = timeline?.steps?.sortedBy { it.startMs }.orEmpty()
        fun stepTiming(start: Long, duration: Long?) = when (duration) {
            null -> "+$start ms · running ${((elapsed ?: 0) - start).coerceAtLeast(0)} ms"
            0L -> "+$start ms"
            else -> "+$start ms · ${duration} ms"
        }
        AlertDialog(
            onDismissRequest = { model.showPlaybackDiagnostics(null) },
            title = { Text("Playback diagnostics") },
            text = {
                Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium)
                    if (timeline == null) {
                        Text("Play this song with Developer mode enabled to record a trace.")
                    } else {
                        Text("$status · $elapsed ms", style = MaterialTheme.typography.titleSmall)
                        SelectionContainer {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                steps.forEach { step ->
                                    Column {
                                        Text(step.label, style = MaterialTheme.typography.bodyMedium)
                                        Text(listOfNotNull(stepTiming(step.startMs, step.durationMs), step.result).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Row {
                    if (timeline != null) TextButton(onClick = {
                        val report = buildString {
                            appendLine("Klang ${BuildConfig.VERSION_NAME} playback diagnostics")
                            appendLine("$status · $elapsed ms")
                            steps.forEach { step ->
                                appendLine(listOfNotNull(stepTiming(step.startMs, step.durationMs), step.label, step.result).joinToString(" · "))
                            }
                        }
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Playback diagnostics", report))
                    }) { Text("Copy trace") }
                    TextButton(onClick = { model.showPlaybackDiagnostics(null) }) { Text("Close") }
                }
            },
        )
    }
}
