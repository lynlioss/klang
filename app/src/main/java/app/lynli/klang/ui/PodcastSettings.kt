@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.lynli.klang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import app.lynli.klang.MusicState
import app.lynli.klang.MusicViewModel

@Composable
internal fun PodcastSettingsScreen(state: MusicState, model: MusicViewModel, addFiles: () -> Unit, back: () -> Unit) {
    BackHandler(onBack = back)
    val preferences = state.podcastPreferences
    var threshold by rememberSaveable(preferences.thresholdMinutes) { mutableStateOf(preferences.thresholdMinutes.toString()) }
    val valid = threshold.toIntOrNull()?.let { it in 1..240 } == true
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Podcasts", style = MaterialTheme.typography.titleLargeEmphasized) },
                navigationIcon = {
                    IconButton(onClick = back, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        }
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Surface(
                modifier = Modifier.fillMaxWidth().toggleable(
                    value = preferences.enabled,
                    role = Role.Switch,
                    onValueChange = { model.podcastSettings(enabled = it) },
                ),
                shape = MaterialTheme.shapes.extraLarge,
                color = if (preferences.enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = if (preferences.enabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            ) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Headphones, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).padding(start = 16.dp, end = 12.dp)) {
                        Text("Enable podcasts", style = MaterialTheme.typography.titleLargeEmphasized)
                        Text("Keep podcasts in their own space in Klang", Modifier.padding(top = 4.dp),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = preferences.enabled, onCheckedChange = null)
                }
            }

            Text("Classification", Modifier.padding(start = 4.dp, top = 28.dp, bottom = 12.dp),
                style = MaterialTheme.typography.titleLargeEmphasized)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                        .toggleable(
                            value = preferences.autoClassify,
                            role = Role.Switch,
                            onValueChange = { model.podcastSettings(autoClassify = it) },
                        )
                        .padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = 16.dp, end = 12.dp)) {
                            Text("Classify long audio", style = MaterialTheme.typography.titleMediumEmphasized)
                            Text("Add longer recordings to Podcasts automatically", Modifier.padding(top = 3.dp),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = preferences.autoClassify, onCheckedChange = null)
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(end = 16.dp)) {
                            Text("Duration threshold", style = MaterialTheme.typography.titleSmallEmphasized)
                            Text("Manual classifications take priority", Modifier.padding(top = 3.dp),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedTextField(
                            value = threshold,
                            onValueChange = { threshold = it.filter(Char::isDigit).take(3) },
                            modifier = Modifier.width(112.dp),
                            label = { Text("Minutes") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            enabled = preferences.autoClassify,
                            isError = threshold.isNotEmpty() && !valid,
                            shape = MaterialTheme.shapes.large,
                        )
                    }
                    if (threshold.isNotEmpty() && !valid) {
                        Text("Choose 1–240 minutes", Modifier.padding(start = 4.dp, top = 6.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    FilledTonalButton(
                        onClick = { model.podcastSettings(thresholdMinutes = threshold.toInt()) },
                        modifier = Modifier.align(Alignment.End).padding(top = 12.dp),
                        enabled = valid && threshold.toIntOrNull() != preferences.thresholdMinutes && preferences.autoClassify,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Check, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Apply")
                    }
                }
            }

            Text("On this device", Modifier.padding(start = 4.dp, top = 28.dp, bottom = 12.dp),
                style = MaterialTheme.typography.titleLargeEmphasized)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            Text("Podcast files", style = MaterialTheme.typography.titleMediumEmphasized)
                            Text("Podcasts/Klang · audio and video", Modifier.padding(top = 4.dp),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    FilledTonalButton(
                        onClick = addFiles,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 52.dp),
                        enabled = !state.busy,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Add episodes")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}
