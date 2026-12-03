@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.lynli.klang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.lynli.klang.MusicState
import app.lynli.klang.MusicViewModel
import app.lynli.klang.R

private enum class PodcastSettingsPage { Main, Playback, Classification, Storage }

@Composable
internal fun PodcastSettingsScreen(state: MusicState, model: MusicViewModel, addFiles: () -> Unit, back: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(PodcastSettingsPage.Main) }
    val motion = motionEnabled()
    val scheme = MaterialTheme.motionScheme
    BackHandler {
        if (page != PodcastSettingsPage.Main) page = PodcastSettingsPage.Main else back()
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState != PodcastSettingsPage.Main
                (slideInHorizontally(if (motion) scheme.defaultSpatialSpec() else snap()) { if (forward) it / 4 else -it / 4 } +
                    fadeIn(if (motion) scheme.defaultEffectsSpec() else snap())) togetherWith
                    (slideOutHorizontally(if (motion) scheme.defaultSpatialSpec() else snap()) { if (forward) -it / 4 else it / 4 } +
                        fadeOut(if (motion) scheme.defaultEffectsSpec() else snap()))
            },
            label = "Podcast settings page",
        ) { currentPage ->
            when (currentPage) {
                PodcastSettingsPage.Main -> PodcastSettingsMain(
                    state = state,
                    model = model,
                    onBack = back,
                    onOpenPlayback = { page = PodcastSettingsPage.Playback },
                    onOpenClassification = { page = PodcastSettingsPage.Classification },
                    onOpenStorage = { page = PodcastSettingsPage.Storage },
                )
                PodcastSettingsPage.Playback -> PodcastPlaybackSubPage(
                    state = state,
                    model = model,
                    onBack = { page = PodcastSettingsPage.Main },
                )
                PodcastSettingsPage.Classification -> PodcastClassificationSubPage(
                    state = state,
                    model = model,
                    onBack = { page = PodcastSettingsPage.Main },
                )
                PodcastSettingsPage.Storage -> PodcastStorageSubPage(
                    state = state,
                    addFiles = addFiles,
                    onBack = { page = PodcastSettingsPage.Main },
                )
            }
        }
    }
}

@Composable
private fun PodcastSettingsMain(
    state: MusicState,
    model: MusicViewModel,
    onBack: () -> Unit,
    onOpenPlayback: () -> Unit,
    onOpenClassification: () -> Unit,
    onOpenStorage: () -> Unit,
) {
    val preferences = state.podcastPreferences
    val colors = MaterialTheme.colorScheme
    val motion = motionEnabled()
    val effects = if (motion) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap()
    val bannerContainer by animateColorAsState(
        if (preferences.enabled) colors.primaryContainer else colors.surfaceContainerHigh,
        effects, label = "Podcast master container",
    )
    val bannerContent by animateColorAsState(
        if (preferences.enabled) colors.onPrimaryContainer else colors.onSurface,
        effects, label = "Podcast master content",
    )
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.surface,
        topBar = {
            LargeTopAppBar(
                title = { Text("Podcasts", style = MaterialTheme.typography.headlineMediumEmphasized) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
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
        Column(
            Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            // Native Android-style high-contrast master toggle banner.
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .toggleable(
                        value = preferences.enabled,
                        role = Role.Switch,
                        onValueChange = { model.podcastSettings(enabled = it) },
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
                    Icon(PodcastIcon, null, Modifier.size(28.dp), tint = bannerContent)
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Use Podcasts",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            color = bannerContent,
                        )
                        Text(
                            if (preferences.enabled) "Podcasts have their own tab, queue and bookmarks"
                            else "Keep shows and episodes separate from music",
                            Modifier.padding(top = 3.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = bannerContent.copy(alpha = 0.80f),
                        )
                    }
                    Switch(
                        checked = preferences.enabled,
                        onCheckedChange = null,
                        colors = if (preferences.enabled) klangBannerSwitchColors() else klangSwitchColors(),
                        thumbContent = {
                            if (preferences.enabled) Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize))
                        },
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PodcastSettingsSectionLabel("Experience")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    PodcastSettingsNavItem(
                        index = 0, count = 2,
                        icon = Icons.Rounded.Headphones,
                        title = "Playback & video",
                        subtitle = "${formatSpeed(state.podcastSpeed)} speed · ${qualityBadgeLabel(state.podcastVideoQuality, defaultPodcastQualities())} · ${if (state.podcastCinemaMode) "Cinema on" else "Cinema off"}",
                        onClick = onOpenPlayback,
                    )
                    PodcastSettingsNavItem(
                        index = 1, count = 2,
                        icon = Icons.Rounded.GraphicEq,
                        title = "Auto-classification",
                        subtitle = if (preferences.autoClassify) "On · Audio over ${preferences.thresholdMinutes} min" else "Off · Manual classification only",
                        onClick = onOpenClassification,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PodcastSettingsSectionLabel("On this device")
                val localCount = state.podcasts.count { it.providerId == null }
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    PodcastSettingsNavItem(
                        index = 0, count = 1,
                        icon = Icons.Rounded.FolderOpen,
                        title = "Local podcast files",
                        subtitle = if (localCount == 0) "Podcasts/Klang · No imported files yet"
                        else "Podcasts/Klang · $localCount ${if (localCount == 1) "episode" else "episodes"}",
                        onClick = onOpenStorage,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PodcastPlaybackSubPage(state: MusicState, model: MusicViewModel, onBack: () -> Unit) {
    var showQuality by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Playback & video", style = MaterialTheme.typography.titleLargeEmphasized) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { insets ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PodcastSettingsSectionLabel("Audio & speed")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    PodcastSettingsNavItem(
                        index = 0, count = 1,
                        icon = ImageVector.vectorResource(R.drawable.timer),
                        title = "Default playback speed",
                        subtitle = formatSpeed(state.podcastSpeed),
                        onClick = { showSpeed = true },
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PodcastSettingsSectionLabel("Video podcasts")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    PodcastSettingsNavItem(
                        index = 0, count = 2,
                        icon = Icons.Rounded.PlayArrow,
                        title = "Default video quality",
                        subtitle = qualityBadgeLabel(state.podcastVideoQuality, defaultPodcastQualities()),
                        onClick = { showQuality = true },
                    )
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(1, 2),
                        modifier = Modifier.fillMaxWidth().toggleable(
                            value = state.podcastCinemaMode,
                            role = Role.Switch,
                            onValueChange = model::setPodcastCinemaMode,
                        ),
                        leadingContent = {
                            Icon(ImageVector.vectorResource(R.drawable.movie_mode), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        },
                        supportingContent = {
                            Text("Radiate live adaptive colors around playing video")
                        },
                        trailingContent = {
                            Switch(
                                checked = state.podcastCinemaMode,
                                onCheckedChange = null,
                                colors = klangSwitchColors(),
                                thumbContent = {
                                    if (state.podcastCinemaMode) Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize))
                                },
                            )
                        },
                        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Text("Cinema mode", style = MaterialTheme.typography.titleMediumEmphasized)
                    }
                }
            }
        }
    }

    if (showQuality) VideoQualitySheet(
        selectedId = state.podcastVideoQuality,
        options = defaultPodcastQualities(),
        onSelect = { showQuality = false; model.setPodcastVideoQuality(it) },
        onDismiss = { showQuality = false },
    )
    if (showSpeed) PlaybackSpeedSheet(
        current = state.podcastSpeed,
        onSelect = { showSpeed = false; model.podcastSpeed(it) },
        onDismiss = { showSpeed = false },
    )
}

@Composable
private fun PodcastClassificationSubPage(state: MusicState, model: MusicViewModel, onBack: () -> Unit) {
    val preferences = state.podcastPreferences
    var showCustomDialog by remember { mutableStateOf(false) }
    val presets = listOf(5, 10, 15, 30, 60)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Auto-classification", style = MaterialTheme.typography.titleLargeEmphasized) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { insets ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                modifier = Modifier.fillMaxWidth().toggleable(
                    value = preferences.autoClassify,
                    role = Role.Switch,
                    onValueChange = { model.podcastSettings(autoClassify = it) },
                ),
                leadingContent = { Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary) },
                supportingContent = { Text("Move longer local recordings into Podcasts automatically") },
                trailingContent = {
                    Switch(
                        checked = preferences.autoClassify,
                        onCheckedChange = null,
                        colors = klangSwitchColors(),
                        thumbContent = {
                            if (preferences.autoClassify) Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize))
                        },
                    )
                },
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Text("Classify long audio", style = MaterialTheme.typography.titleMediumEmphasized)
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PodcastSettingsSectionLabel("Duration threshold")
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Treat audio longer than", style = MaterialTheme.typography.titleMediumEmphasized)
                                Text(
                                    "Currently ${preferences.thresholdMinutes} minutes",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(
                                onClick = { showCustomDialog = true },
                                enabled = preferences.autoClassify,
                            ) { Text("Custom") }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            presets.forEach { minutes ->
                                FilterChip(
                                    selected = preferences.thresholdMinutes == minutes,
                                    onClick = { model.podcastSettings(thresholdMinutes = minutes) },
                                    enabled = preferences.autoClassify,
                                    label = { Text("$minutes min") },
                                    shapes = klangFilterChipShapes(),
                                )
                            }
                            if (preferences.thresholdMinutes !in presets) {
                                FilterChip(
                                    selected = true,
                                    onClick = { showCustomDialog = true },
                                    enabled = preferences.autoClassify,
                                    label = { Text("${preferences.thresholdMinutes} min") },
                                    shapes = klangFilterChipShapes(),
                                )
                            }
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.Info, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "You can always override any track manually in Properties → Edit. Manual choices take priority over this threshold.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showCustomDialog) {
        var input by remember { mutableStateOf(preferences.thresholdMinutes.toString()) }
        val parsed = input.toIntOrNull()
        val valid = parsed != null && parsed in 1..240
        AlertDialog(
            onDismissRequest = { showCustomDialog = false },
            shape = MaterialTheme.shapes.extraLarge,
            title = { Text("Custom duration threshold") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Choose between 1 and 240 minutes.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.filter(Char::isDigit).take(3) },
                        label = { Text("Minutes") },
                        singleLine = true,
                        isError = input.isNotEmpty() && !valid,
                        shape = KlangFieldShape,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { model.podcastSettings(thresholdMinutes = parsed!!); showCustomDialog = false },
                    enabled = valid,
                ) { Text("Save") }
            },
            dismissButton = { TextButton({ showCustomDialog = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PodcastStorageSubPage(state: MusicState, addFiles: () -> Unit, onBack: () -> Unit) {
    val localEpisodes = remember(state.podcasts) { state.podcasts.filter { it.providerId == null } }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text("Local podcast files", style = MaterialTheme.typography.titleLargeEmphasized) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { insets ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.FolderOpen, null, Modifier.size(24.dp))
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Podcasts/Klang", style = MaterialTheme.typography.titleMediumEmphasized)
                            Text(
                                "${localEpisodes.size} local ${if (localEpisodes.size == 1) "episode" else "episodes"} · Audio and video",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Button(
                        onClick = addFiles,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                        enabled = !state.busy,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Import audio or video files")
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.Info, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "Imported episodes are copied into Klang's private podcast folder without requesting broad access to your video library.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PodcastSettingsSectionLabel(title: String) {
    Text(
        title,
        Modifier.padding(start = 6.dp),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun PodcastSettingsNavItem(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        supportingContent = { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        },
        colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
    }
}
