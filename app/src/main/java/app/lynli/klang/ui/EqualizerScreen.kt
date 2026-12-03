@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)
package app.lynli.klang.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lynli.klang.R
import app.lynli.klang.equalizer.*
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun EqualizerScreen(back: () -> Unit, songTitle: String?, songContext: Boolean = true) {
    BackHandler { back() }
    val context = LocalContext.current
    fun hasBluetoothAccess() = listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN).all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
    var bluetoothAccess by remember { mutableStateOf(hasBluetoothAccess()) }
    val bluetoothPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        bluetoothAccess = hasBluetoothAccess()
    }
    val store = rememberEqStore()
    val settings by store.settings.collectAsStateWithLifecycle()
    val route by store.runtime.collectAsStateWithLifecycle()
    val activeSong = if (songContext) route.songId else null
    val curve = settings.resolve(activeSong, route.deviceId)
    fun edit(updated: EqCurve) = store.update { it.editActive(activeSong, route.deviceId, updated) }

    val presets = BUILTIN_PRESETS + settings.presets
    val activePresetName = presets.find { it.id == curve.presetId }?.name
        ?: if (curve.gains == FLAT_GAINS) "Flat" else "Custom"
    val isFlat = curve.gains == FLAT_GAINS && curve.presetId == null

    var save by rememberSaveable { mutableStateOf(false) }
    var manage by rememberSaveable { mutableStateOf(false) }
    var bandPage by rememberSaveable { mutableIntStateOf(0) }

    val songAssigned = songContext && route.songId in settings.songCurves
    val deviceAssigned = route.deviceId in settings.deviceCurves
    val scopeLabel = when {
        songAssigned -> songTitle ?: "This song"
        deviceAssigned -> route.deviceName
        else -> "Default sound"
    }

    val colors = MaterialTheme.colorScheme
    val motion = motionEnabled()
    val effectsSpec = if (motion) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap()
    val spatialIntSpec = if (motion) MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.IntOffset>() else snap()
    val effectsFloatSpec = if (motion) MaterialTheme.motionScheme.fastEffectsSpec<Float>() else snap()

    val bannerContainer by animateColorAsState(
        if (settings.enabled) colors.primaryContainer else colors.surfaceContainerHigh,
        effectsSpec, label = "EQ master container",
    )
    val bannerContent by animateColorAsState(
        if (settings.enabled) colors.onPrimaryContainer else colors.onSurface,
        effectsSpec, label = "EQ master content",
    )
    val heroContainer by animateColorAsState(
        if (settings.enabled) colors.secondaryContainer else colors.surfaceContainerLow,
        effectsSpec, label = "EQ hero container",
    )
    val heroContent by animateColorAsState(
        if (settings.enabled) colors.onSecondaryContainer else colors.onSurfaceVariant,
        effectsSpec, label = "EQ hero content",
    )
    val controlsAlpha by animateFloatAsState(
        if (settings.enabled) 1f else 0.56f,
        effectsFloatSpec, label = "EQ controls alpha",
    )

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.surface,
        topBar = {
            LargeTopAppBar(
                title = { Text("Equalizer", style = MaterialTheme.typography.headlineMediumEmphasized) },
                navigationIcon = {
                    IconButton(onClick = back, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.surface,
                    scrolledContainerColor = colors.surfaceContainer,
                ),
            )
        },
    ) { insets ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // Native Android-style high-contrast master toggle banner (matches Settings & PodcastSettings).
            item(key = "eq-master-banner") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .toggleable(
                            value = settings.enabled,
                            role = Role.Switch,
                            onValueChange = { value -> store.update { it.copy(enabled = value) } },
                        ),
                    shape = RoundedCornerShape(28.dp),
                    color = bannerContainer,
                    contentColor = bannerContent,
                ) {
                    Row(
                        Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Icon(
                            ImageVector.vectorResource(R.drawable.equalizer),
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = bannerContent,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Use Equalizer",
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                color = bannerContent,
                            )
                            Text(
                                if (settings.enabled) "$activePresetName · $scopeLabel"
                                else "Off · Audio plays without EQ processing",
                                Modifier.padding(top = 3.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = bannerContent.copy(alpha = 0.80f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Switch(
                            checked = settings.enabled,
                            onCheckedChange = null,
                            colors = if (settings.enabled) klangBannerSwitchColors() else klangSwitchColors(),
                            thumbContent = {
                                if (settings.enabled) Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize))
                            },
                            modifier = Modifier.semantics { contentDescription = "Enable equalizer" },
                        )
                    }
                }
            }

            // Expressive response curve hero card.
            item(key = "eq-curve-hero") {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = heroContainer,
                    contentColor = heroContent,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(20.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            AnimatedContent(
                                targetState = activePresetName,
                                modifier = Modifier.weight(1f),
                                transitionSpec = {
                                    fadeIn(effectsFloatSpec) togetherWith fadeOut(effectsFloatSpec)
                                },
                                label = "EQ preset name",
                            ) { label ->
                                Column {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.headlineSmallEmphasized,
                                        color = heroContent,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        scopeLabel,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = heroContent.copy(alpha = 0.78f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = if (settings.enabled) heroContent.copy(alpha = 0.14f) else colors.surfaceContainerHigh,
                                contentColor = heroContent,
                            ) {
                                Text(
                                    if (settings.enabled) "Active" else "Bypassed",
                                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        EqCurvePreview(
                            curve = curve,
                            enabled = settings.enabled,
                            ink = heroContent,
                            modifier = Modifier.fillMaxWidth().height(104.dp).padding(top = 16.dp),
                        )
                    }
                }
            }

            // Presets section.
            item(key = "eq-presets") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    EqSectionLabel("Presets")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(presets, key = { it.id }) { preset ->
                            FilterChip(
                                selected = curve.presetId == preset.id,
                                onClick = { edit(preset.curve()) },
                                label = { Text(preset.name) },
                                shapes = klangFilterChipShapes(),
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilledTonalButton(
                            onClick = { save = true },
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save preset")
                        }
                        if (settings.presets.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { manage = true },
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text("Manage (${settings.presets.size})")
                            }
                        }
                    }
                }
            }

            // 10-band tone controls with M3 Expressive connected ToggleButton selector.
            item(key = "eq-bands") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Frequency bands",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                        )
                        Text(
                            "±12 dB",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth().alpha(controlsAlpha),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            val pageLabels = listOf("31–500 Hz", "1–16 kHz")
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                pageLabels.forEachIndexed { i, label ->
                                    val shapes = if (i == 0) ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    else ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    ToggleButton(
                                        checked = bandPage == i,
                                        onCheckedChange = { bandPage = i },
                                        modifier = Modifier.weight(1f),
                                        shapes = shapes,
                                    ) {
                                        Text(label, maxLines = 1, softWrap = false)
                                    }
                                }
                            }

                            AnimatedContent(
                                targetState = bandPage,
                                transitionSpec = {
                                    val forward = targetState > initialState
                                    (slideInHorizontally(spatialIntSpec) { if (forward) it / 4 else -it / 4 } +
                                        fadeIn(effectsFloatSpec)) togetherWith
                                        (slideOutHorizontally(spatialIntSpec) { if (forward) -it / 4 else it / 4 } +
                                            fadeOut(effectsFloatSpec))
                                },
                                label = "EQ band page",
                            ) { page ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                ) {
                                    for (index in page * 5 until page * 5 + 5) {
                                        val frequency = EQ_FREQUENCIES[index]
                                        val value = curve.gains[index]
                                        Column(
                                            Modifier.weight(1f),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(
                                                gainLabel(value),
                                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                                color = if (value != 0f) colors.primary else colors.onSurfaceVariant,
                                                fontWeight = if (value != 0f) FontWeight.SemiBold else FontWeight.Normal,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                            val slider = remember(index) { SliderState(trackRange = -12f..12f) }
                                            slider.value = value
                                            VerticalSlider(
                                                state = slider,
                                                topToBottom = false,
                                                onValueChange = { edit(curve.withBand(index, (it * 2).roundToInt() / 2f)) },
                                                modifier = Modifier
                                                    .height(204.dp)
                                                    .semantics {
                                                        contentDescription = "${frequencyLabel(frequency)}, gain in decibels"
                                                    },
                                                track = { SliderDefaults.CenteredTrack(sliderState = it) },
                                            )
                                            Text(
                                                frequencyLabel(frequency).removeSuffix(" Hz"),
                                                style = MaterialTheme.typography.labelMedium,
                                                color = colors.onSurfaceVariant,
                                                maxLines = 1,
                                                softWrap = false,
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    "Frequency (Hz)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                                TextButton(
                                    onClick = { edit(EqCurve()) },
                                    enabled = !isFlat,
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text("Reset to flat")
                                }
                            }
                        }
                    }
                }
            }

            // Remember this sound — native SegmentedListItem group matching SettingsScreen.
            item(key = "eq-assignments") {
                val rowCount = (if (songContext) 1 else 0) + (if (!bluetoothAccess) 1 else 0) + 1
                var rowIndex = 0
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EqSectionLabel("Remember this sound")
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        if (songContext) {
                            EqSwitchRow(
                                index = rowIndex++,
                                count = rowCount,
                                icon = Icons.Rounded.MusicNote,
                                title = "This song",
                                subtitle = songTitle ?: "Play a song to save its own sound",
                                checked = songAssigned,
                                enabled = route.songId != null,
                                onCheckedChange = { checked ->
                                    route.songId?.let { id ->
                                        store.update {
                                            it.copy(songCurves = if (checked) it.songCurves + (id to curve) else it.songCurves - id)
                                        }
                                    }
                                },
                            )
                        }
                        if (!bluetoothAccess) {
                            SegmentedListItem(
                                shapes = ListItemDefaults.segmentedShapes(rowIndex++, rowCount),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        bluetoothPermission.launch(
                                            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN),
                                        )
                                    },
                                leadingContent = {
                                    EqIconBadge(
                                        Icons.Rounded.Headphones,
                                        containerColor = colors.tertiaryContainer,
                                        contentColor = colors.onTertiaryContainer,
                                    )
                                },
                                supportingContent = {
                                    Text("Allow nearby devices to save a sound per pair of headphones")
                                },
                                trailingContent = {
                                    Text(
                                        "Allow",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.primary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                },
                                colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerLow),
                            ) {
                                Text("Enable headphone presets", style = MaterialTheme.typography.titleMediumEmphasized)
                            }
                        }
                        EqSwitchRow(
                            index = rowIndex,
                            count = rowCount,
                            icon = Icons.Rounded.Headphones,
                            title = "Bluetooth headphones",
                            subtitle = if (route.deviceId != null) route.deviceName else "Connect headphones to save their sound",
                            checked = deviceAssigned,
                            enabled = route.deviceId != null,
                            onCheckedChange = { checked ->
                                route.deviceId?.let { id ->
                                    store.update {
                                        it.copy(deviceCurves = if (checked) it.deviceCurves + (id to curve) else it.deviceCurves - id)
                                    }
                                }
                            },
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.surfaceContainerLow,
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(Icons.Rounded.Info, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                            Text(
                                if (songContext) "Song presets take priority over headphones. Everything else uses your default sound."
                                else "Connected headphones can use their own preset. Everything else uses your default sound.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Output headroom / trim card.
            item(key = "eq-trim") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    EqSectionLabel("Output headroom")
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth().alpha(controlsAlpha),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Output trim", style = MaterialTheme.typography.titleMediumEmphasized)
                                    Text(
                                        "Automatic headroom protects boosted bands. Lower output further if needed.",
                                        Modifier.padding(top = 2.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = colors.surfaceContainerHigh,
                                    contentColor = colors.onSurface,
                                ) {
                                    Text(
                                        dbLabel(settings.outputTrimDb),
                                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                            val trimSlider = remember { SliderState(trackRange = -12f..0f) }
                            trimSlider.value = settings.outputTrimDb
                            Slider(
                                state = trimSlider,
                                onValueChange = { value -> store.update { it.copy(outputTrimDb = value) } },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { contentDescription = "Output trim in decibels" },
                            )
                        }
                    }
                }
            }

            item(key = "eq-bottom-spacer") { Spacer(Modifier.height(12.dp)) }
        }
    }

    if (save) PresetNameDialog({ save = false }) { entered ->
        val preset = settings.savePreset(entered, curve)
        store.update { it.copy(presets = it.presets + preset) }
        edit(preset.curve())
        save = false
    }

    if (manage) {
        AlertDialog(
            onDismissRequest = { manage = false },
            shape = MaterialTheme.shapes.extraLarge,
            title = { Text("Your presets", style = MaterialTheme.typography.headlineSmallEmphasized) },
            text = {
                LazyColumn(
                    Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    items(settings.presets.size, key = { settings.presets[it].id }) { index ->
                        val preset = settings.presets[index]
                        SegmentedListItem(
                            shapes = ListItemDefaults.segmentedShapes(index, settings.presets.size),
                            trailingContent = {
                                IconButton(
                                    onClick = {
                                        store.update { value ->
                                            fun unlabel(c: EqCurve) = if (c.presetId == preset.id) c.copy(presetId = null) else c
                                            value.copy(
                                                presets = value.presets.filterNot { it.id == preset.id },
                                                defaultCurve = unlabel(value.defaultCurve),
                                                songCurves = value.songCurves.mapValues { unlabel(it.value) },
                                                deviceCurves = value.deviceCurves.mapValues { unlabel(it.value) },
                                            )
                                        }
                                    },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(Icons.Rounded.Delete, "Delete ${preset.name}")
                                }
                            },
                            colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerHigh),
                        ) {
                            Text(preset.name, style = MaterialTheme.typography.titleMediumEmphasized)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { manage = false }, shapes = ButtonDefaults.shapes()) { Text("Done") }
            },
        )
    }
}

@Composable
internal fun rememberEqStore(): EqStore {
    val context = LocalContext.current
    return remember(context) { EqStore.get(context) }
}

@Composable
private fun EqSectionLabel(title: String) {
    Text(
        title,
        Modifier.padding(start = 6.dp),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun EqIconBadge(
    icon: ImageVector,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = Modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun EqSwitchRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
        leadingContent = { EqIconBadge(icon) },
        supportingContent = {
            Text(subtitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors = klangSwitchColors(),
                thumbContent = {
                    if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize))
                },
                modifier = Modifier.semantics { contentDescription = "Remember equalizer for $title" },
            )
        },
        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerLow),
    ) {
        Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
    }
}

@Composable
private fun EqCurvePreview(curve: EqCurve, enabled: Boolean, ink: Color, modifier: Modifier) {
    val values = curve.gains.map {
        animateFloatAsState(if (enabled) it else 0f, spring(dampingRatio = 0.72f, stiffness = 700f), label = "EQ curve").value
    }
    Canvas(modifier) {
        val center = size.height / 2f
        val padY = 6.dp.toPx()
        val usableHalf = (center - padY).coerceAtLeast(1f)
        drawLine(ink.copy(alpha = 0.18f), Offset(0f, center), Offset(size.width, center), 1.dp.toPx())
        val points = values.mapIndexed { i, db ->
            Offset(size.width * i / (values.size - 1).coerceAtLeast(1), center - (db / 12f) * usableHalf)
        }
        val strokePath = Path().apply {
            moveTo(points[0].x, points[0].y)
            points.zipWithNext().forEach { (a, b) ->
                val mid = (a.x + b.x) / 2f
                cubicTo(mid, a.y, mid, b.y, b.x, b.y)
            }
        }
        val fillPath = Path().apply {
            addPath(strokePath)
            lineTo(points.last().x, center)
            lineTo(points.first().x, center)
            close()
        }
        drawPath(
            fillPath,
            brush = Brush.verticalGradient(
                listOf(ink.copy(alpha = 0.22f), ink.copy(alpha = 0.03f)),
            ),
        )
        drawPath(strokePath, ink, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun PresetNameDialog(dismiss: () -> Unit, save: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = dismiss,
        shape = MaterialTheme.shapes.extraLarge,
        title = { Text("Save preset", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(60) },
                label = { Text("Preset name") },
                singleLine = true,
                shape = KlangFieldShape,
            )
        },
        confirmButton = {
            Button(
                onClick = { save(name.trim()) },
                enabled = name.trim().isNotEmpty(),
                shapes = ButtonDefaults.shapes(),
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = dismiss, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
        },
    )
}

private fun frequencyLabel(hz: Double) = if (hz >= 1000) "${(hz / 1000).roundToInt()}k Hz" else "${hz.roundToInt()} Hz"
private fun dbLabel(value: Float): String = (if (value > 0) "+" else "") + String.format(Locale.ROOT, "%.1f", value) + " dB"
private fun gainLabel(value: Float) = (if (value > 0) "+" else "") + String.format(Locale.ROOT, "%.1f", value)
