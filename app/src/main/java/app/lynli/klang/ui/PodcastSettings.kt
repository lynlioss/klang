@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.lynli.klang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UtilityIconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Text("Podcasts", Modifier.padding(start = 16.dp), style = MaterialTheme.typography.headlineLarge)
            }
            Spacer(Modifier.height(24.dp))
            PodcastSwitch("Enable podcasts", preferences.enabled, { model.podcastSettings(enabled = it) })
            Spacer(Modifier.height(24.dp))
            Text("Classification", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            PodcastSwitch("Classify long audio as podcasts", preferences.autoClassify, { model.podcastSettings(autoClassify = it) })
            OutlinedTextField(threshold, { threshold = it.filter(Char::isDigit).take(3) }, Modifier.fillMaxWidth().padding(top = 12.dp),
                label = { Text("Longer than (minutes)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true, enabled = preferences.autoClassify, isError = !valid,
                supportingText = { Text(if (valid) "Manual classifications always take priority." else "Choose 1–240 minutes") })
            FilledTonalButton({ model.podcastSettings(thresholdMinutes = threshold.toInt()) },
                enabled = valid && threshold.toIntOrNull() != preferences.thresholdMinutes && preferences.autoClassify) { Text("Apply") }
            Spacer(Modifier.height(24.dp))
            Text("On this device", style = MaterialTheme.typography.titleMedium)
            ListItem(headlineContent = { Text("Podcast files") }, supportingContent = { Text("Podcasts/Klang · audio and video") },
                leadingContent = { Icon(Icons.Rounded.FolderOpen, null) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow))
            FilledTonalButton(addFiles, Modifier.fillMaxWidth().padding(top = 12.dp), enabled = !state.busy) { Text("Add episodes") }
        }
    }
}

@Composable
private fun PodcastSwitch(title: String, checked: Boolean, change: (Boolean) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).padding(end = 16.dp), style = MaterialTheme.typography.titleMedium)
            Switch(checked, change)
        }
    }
}
