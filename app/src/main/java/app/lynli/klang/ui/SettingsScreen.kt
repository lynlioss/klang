@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)
package app.lynli.klang.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lynli.klang.BuildConfig
import app.lynli.klang.MusicState
import app.lynli.klang.MusicViewModel
import app.lynli.klang.R
import app.lynli.klang.analytics.AnalyticsConsent

private enum class AppSettingsPage { Main, Appearance, Library, Privacy, About }

@Composable
internal fun SettingsScreen(
    state: MusicState,
    model: MusicViewModel,
    permission: () -> Unit,
    import: () -> Unit,
    plugins: () -> Unit,
    equalizer: () -> Unit,
    hidden: () -> Unit,
    appIcon: () -> Unit,
    podcasts: () -> Unit,
    back: () -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(AppSettingsPage.Main) }
    val motion = motionEnabled()
    val scheme = MaterialTheme.motionScheme
    val pluginConfig by model.plugins.collectAsStateWithLifecycle()
    val pluginCatalog by model.pluginCatalog.collectAsStateWithLifecycle()

    BackHandler {
        if (page != AppSettingsPage.Main) page = AppSettingsPage.Main else back()
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState != AppSettingsPage.Main
                (slideInHorizontally(if (motion) scheme.defaultSpatialSpec() else snap()) { if (forward) it / 4 else -it / 4 } +
                    fadeIn(if (motion) scheme.defaultEffectsSpec() else snap())) togetherWith
                    (slideOutHorizontally(if (motion) scheme.defaultSpatialSpec() else snap()) { if (forward) -it / 4 else it / 4 } +
                        fadeOut(if (motion) scheme.defaultEffectsSpec() else snap()))
            },
            label = "App settings page",
        ) { current ->
            when (current) {
                AppSettingsPage.Main -> SettingsHubPage(
                    state = state,
                    model = model,
                    activePluginCount = pluginCatalog.installed.count { it.manifest.id in pluginConfig.enabled },
                    pluginUpdateCount = pluginCatalog.updates.size,
                    onBack = back,
                    onOpenAppearance = { page = AppSettingsPage.Appearance },
                    onOpenAppIcon = appIcon,
                    onOpenEqualizer = equalizer,
                    onOpenPodcasts = podcasts,
                    onOpenLibrary = { page = AppSettingsPage.Library },
                    onOpenPlugins = plugins,
                    onOpenPrivacy = { page = AppSettingsPage.Privacy },
                    onOpenAbout = { page = AppSettingsPage.About },
                )
                AppSettingsPage.Appearance -> AppearanceSettingsPage(
                    state = state,
                    model = model,
                    onOpenAppIcon = appIcon,
                    onBack = { page = AppSettingsPage.Main },
                )
                AppSettingsPage.Library -> LibrarySettingsPage(
                    state = state,
                    model = model,
                    onPermission = permission,
                    onImport = import,
                    onHidden = hidden,
                    onBack = { page = AppSettingsPage.Main },
                )
                AppSettingsPage.Privacy -> PrivacySettingsPage(
                    state = state,
                    model = model,
                    onBack = { page = AppSettingsPage.Main },
                )
                AppSettingsPage.About -> AboutSettingsPage(
                    state = state,
                    model = model,
                    onBack = { page = AppSettingsPage.Main },
                )
            }
        }
    }
}

@Composable
private fun SettingsHubPage(
    state: MusicState,
    model: MusicViewModel,
    activePluginCount: Int,
    pluginUpdateCount: Int,
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenAppIcon: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenPodcasts: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.surface,
        topBar = {
            LargeTopAppBar(
                title = { Text("Settings", style = MaterialTheme.typography.headlineMediumEmphasized) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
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
        Column(
            Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            state.update?.let { update ->
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = colors.tertiaryContainer,
                    contentColor = colors.onTertiaryContainer,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(Icons.Rounded.SystemUpdateAlt, null, Modifier.size(26.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Update v${update.version} available", style = MaterialTheme.typography.titleMediumEmphasized)
                            Text(
                                if (state.updating) "Downloading ${(state.downloadProgress * 100).toInt()}%"
                                else "A new version of Klang is ready",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onTertiaryContainer.copy(alpha = 0.82f),
                            )
                        }
                        Button(
                            onClick = model::downloadUpdate,
                            enabled = !state.updating,
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.tertiary,
                                contentColor = colors.onTertiary,
                            ),
                        ) {
                            Text(if (state.updating) "${(state.downloadProgress * 100).toInt()}%" else "Update")
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsCategoryLabel("Personalization")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SettingsNavRow(
                        index = 0,
                        count = 2,
                        icon = ImageVector.vectorResource(R.drawable.photo),
                        title = "Appearance",
                        subtitle = "${themeDisplayName(state.theme)} · ${if (state.dynamicColor) "Wallpaper colors" else if (state.coverColor) "Cover colors" else "Standard palette"}",
                        onClick = onOpenAppearance,
                    )
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(1, 2),
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAppIcon),
                        leadingContent = {
                            Image(
                                painterResource(state.appIcon.preview),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, colors.outlineVariant.copy(alpha = 0.4f), CircleShape),
                                contentScale = ContentScale.Crop,
                            )
                        },
                        supportingContent = {
                            Text("${state.appIcon.label} launcher icon", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
                        },
                        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerLow),
                    ) {
                        Text("App icon", style = MaterialTheme.typography.titleMediumEmphasized)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsCategoryLabel("Audio & media")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SettingsNavRow(
                        index = 0,
                        count = 3,
                        icon = ImageVector.vectorResource(R.drawable.equalizer),
                        title = "Equalizer",
                        subtitle = "Presets, bands, and per-headphone sound",
                        onClick = onOpenEqualizer,
                    )
                    SettingsNavRow(
                        index = 1,
                        count = 3,
                        icon = PodcastIcon,
                        title = "Podcasts",
                        subtitle = if (state.podcastPreferences.enabled)
                            "Enabled · ${formatSpeed(state.podcastSpeed)} · ${qualityBadgeLabel(state.podcastVideoQuality, defaultPodcastQualities())}"
                        else "Disabled · Shows, video & classification",
                        onClick = onOpenPodcasts,
                    )
                    val librarySubtitle = buildString {
                        append("${state.tracks.size} ${if (state.tracks.size == 1) "song" else "songs"}")
                        append(" · ")
                        append(if (state.permission) "Access allowed" else "Access needed")
                        if (state.hiddenTracks.isNotEmpty()) append(" · ${state.hiddenTracks.size} hidden")
                    }
                    SettingsNavRow(
                        index = 2,
                        count = 3,
                        icon = Icons.Rounded.LibraryMusic,
                        title = "Library & files",
                        subtitle = librarySubtitle,
                        onClick = onOpenLibrary,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsCategoryLabel("Extensions")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    val pluginSubtitle = when {
                        pluginUpdateCount > 0 -> "$activePluginCount active · $pluginUpdateCount ${if (pluginUpdateCount == 1) "update" else "updates"} available"
                        activePluginCount > 0 -> "$activePluginCount active · Lyrics and music sources"
                        else -> "Lyrics providers and music integrations"
                    }
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(0, 1),
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenPlugins),
                        leadingContent = {
                            SettingsIconBadge(ImageVector.vectorResource(R.drawable.extension))
                        },
                        supportingContent = {
                            Text(pluginSubtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (pluginUpdateCount > 0) {
                                    Surface(
                                        shape = CircleShape,
                                        color = colors.tertiaryContainer,
                                        contentColor = colors.onTertiaryContainer,
                                    ) {
                                        Text(
                                            "$pluginUpdateCount",
                                            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
                            }
                        },
                        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerLow),
                    ) {
                        Text("Plugins", style = MaterialTheme.typography.titleMediumEmphasized)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsCategoryLabel("System & about")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    val privacySubtitle = buildString {
                        append("Analytics ")
                        append(if (state.analyticsConsent == AnalyticsConsent.GRANTED) "on" else "off")
                        if (state.developerMode) append(" · Developer mode on")
                    }
                    SettingsNavRow(
                        index = 0,
                        count = 2,
                        icon = Icons.Rounded.Lock,
                        title = "Privacy & developer",
                        subtitle = privacySubtitle,
                        onClick = onOpenPrivacy,
                    )
                    SettingsNavRow(
                        index = 1,
                        count = 2,
                        icon = Icons.Rounded.Info,
                        title = "About Klang",
                        subtitle = if (state.update != null) "v${BuildConfig.VERSION_NAME} · Update available"
                        else "Version ${BuildConfig.VERSION_NAME}",
                        onClick = onOpenAbout,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AppearanceSettingsPage(
    state: MusicState,
    model: MusicViewModel,
    onOpenAppIcon: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val themeValues = listOf("dark", "light", "system")
    val themeLabels = listOf("Dark", "Light", "System")
    val selectedTheme = themeValues.indexOf(state.theme).coerceAtLeast(0)

    Scaffold(
        containerColor = colors.surface,
        topBar = {
            TopAppBar(
                title = { Text("Appearance", style = MaterialTheme.typography.titleLargeEmphasized) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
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
                SettingsCategoryLabel("Theme")
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surfaceContainerLow,
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("App theme", style = MaterialTheme.typography.titleMediumEmphasized)
                            Text(
                                "Choose light, dark, or match your Android system theme",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            themeLabels.forEachIndexed { i, label ->
                                val shapes = when (i) {
                                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                    themeLabels.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                }
                                ToggleButton(
                                    checked = selectedTheme == i,
                                    onCheckedChange = { model.theme(themeValues[i]) },
                                    modifier = Modifier.weight(1f),
                                    shapes = shapes,
                                ) {
                                    Text(label, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsCategoryLabel("Color palette")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SettingsSwitchRow(
                        index = 0,
                        count = 2,
                        icon = Icons.Rounded.MusicNote,
                        title = "Cover colors",
                        subtitle = "Tint Now Playing, albums, and playlists from artwork",
                        checked = state.coverColor,
                        onCheckedChange = model::coverColor,
                    )
                    SettingsSwitchRow(
                        index = 1,
                        count = 2,
                        icon = ImageVector.vectorResource(R.drawable.photo),
                        title = "Wallpaper colors",
                        subtitle = "Use your phone's Material You dynamic palette",
                        checked = state.dynamicColor,
                        onCheckedChange = model::dynamicColor,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsCategoryLabel("Home screen")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(0, 1),
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenAppIcon),
                        leadingContent = {
                            Image(
                                painterResource(state.appIcon.preview),
                                contentDescription = null,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, colors.outlineVariant.copy(alpha = 0.4f), CircleShape),
                                contentScale = ContentScale.Crop,
                            )
                        },
                        supportingContent = {
                            Text("${state.appIcon.label} · Choose launcher icon", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = {
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
                        },
                        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerLow),
                    ) {
                        Text("App icon", style = MaterialTheme.typography.titleMediumEmphasized)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibrarySettingsPage(
    state: MusicState,
    model: MusicViewModel,
    onPermission: () -> Unit,
    onImport: () -> Unit,
    onHidden: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Scaffold(
        containerColor = colors.surface,
        topBar = {
            TopAppBar(
                title = { Text("Library & files", style = MaterialTheme.typography.titleLargeEmphasized) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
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
            // Music access status card
            val accessContainer = if (state.permission) colors.secondaryContainer else colors.primaryContainer
            val accessContent = if (state.permission) colors.onSecondaryContainer else colors.onPrimaryContainer
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .clickable(onClick = onPermission),
                shape = RoundedCornerShape(28.dp),
                color = accessContainer,
                contentColor = accessContent,
            ) {
                Row(
                    Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(
                        if (state.permission) Icons.Rounded.Check else Icons.Rounded.LibraryMusic,
                        null,
                        Modifier.size(28.dp),
                        tint = accessContent,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (state.permission) "Music access allowed" else "Allow music access",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = accessContent,
                        )
                        Text(
                            if (state.permission) "Klang can scan audio files on your phone · Tap to manage in Android settings"
                            else "Grant permission to find songs stored on your device",
                            Modifier.padding(top = 3.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = accessContent.copy(alpha = 0.82f),
                        )
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = accessContent)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsCategoryLabel("Files & scanning")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SettingsNavRow(
                        index = 0,
                        count = 2,
                        icon = Icons.Rounded.FolderOpen,
                        title = "Add audio files",
                        subtitle = "Copy local audio files into Music/Klang",
                        enabled = !state.busy,
                        onClick = onImport,
                    )
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(1, 2),
                        modifier = Modifier.fillMaxWidth().clickable(enabled = !state.loading, onClick = model::refresh),
                        leadingContent = { SettingsIconBadge(Icons.Rounded.Refresh) },
                        supportingContent = {
                            Text(
                                if (state.loading || state.sourceSyncing) "Scanning your library…"
                                else "Scan for added or removed files",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingContent = {
                            if (state.loading || state.sourceSyncing) LoadingIndicator(Modifier.size(24.dp))
                        },
                        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerLow),
                    ) {
                        Text("Refresh library", style = MaterialTheme.typography.titleMediumEmphasized)
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsCategoryLabel("Visibility")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SettingsNavRow(
                        index = 0,
                        count = 1,
                        icon = ImageVector.vectorResource(R.drawable.visibility_off),
                        title = "Hidden audio files",
                        subtitle = if (state.hiddenTracks.isEmpty()) "No hidden files"
                        else "${state.hiddenTracks.size} hidden · Review or restore",
                        onClick = onHidden,
                    )
                }
            }
        }
    }
}

@Composable
private fun PrivacySettingsPage(
    state: MusicState,
    model: MusicViewModel,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Scaffold(
        containerColor = colors.surface,
        topBar = {
            TopAppBar(
                title = { Text("Privacy & developer", style = MaterialTheme.typography.titleLargeEmphasized) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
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
                SettingsCategoryLabel("Privacy")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SettingsSwitchRow(
                        index = 0,
                        count = 1,
                        icon = Icons.Rounded.Lock,
                        title = "Share analytics",
                        subtitle = "App usage, Android version, phone model, and app version",
                        checked = state.analyticsConsent == AnalyticsConsent.GRANTED,
                        onCheckedChange = model::setAnalyticsConsent,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surfaceContainerLow,
                ) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Info, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                        Text(
                            "Optional analytics are sent to PostHog (EU region). Your songs, playlists, and listening history stay private on your device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsCategoryLabel("Developer")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SettingsSwitchRow(
                        index = 0,
                        count = 1,
                        icon = Icons.Rounded.Code,
                        title = "Developer mode",
                        subtitle = "Show playback timings and diagnostics in each song's menu",
                        checked = state.developerMode,
                        onCheckedChange = model::developerMode,
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutSettingsPage(
    state: MusicState,
    model: MusicViewModel,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    var githubLinkError by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = colors.surface,
        topBar = {
            TopAppBar(
                title = { Text("About Klang", style = MaterialTheme.typography.titleLargeEmphasized) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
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
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Image(
                        painterResource(state.appIcon.preview),
                        contentDescription = "Klang icon",
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .border(1.dp, colors.outlineVariant.copy(alpha = 0.4f), CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                    Text("Klang", style = MaterialTheme.typography.headlineMediumEmphasized)
                    Surface(
                        shape = CircleShape,
                        color = colors.surfaceContainerHigh,
                        contentColor = colors.onSurface,
                    ) {
                        Text(
                            "Version ${BuildConfig.VERSION_NAME}",
                            Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    Text(
                        "Created by Lynli",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            state.update?.let { update ->
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.tertiaryContainer,
                    contentColor = colors.onTertiaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Rounded.SystemUpdateAlt, null)
                            Column(Modifier.weight(1f)) {
                                Text("Update available", style = MaterialTheme.typography.titleMediumEmphasized)
                                Text(
                                    "v${BuildConfig.VERSION_NAME} → v${update.version}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onTertiaryContainer.copy(alpha = 0.82f),
                                )
                            }
                        }
                        Button(
                            onClick = model::downloadUpdate,
                            enabled = !state.updating,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.tertiary,
                                contentColor = colors.onTertiary,
                            ),
                        ) {
                            Text(
                                if (state.updating) "Downloading ${(state.downloadProgress * 100).toInt()}%"
                                else "Update to v${update.version}",
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsCategoryLabel("Open source")
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(0, 1),
                        modifier = Modifier.fillMaxWidth().clickable {
                            githubLinkError = runCatching { uriHandler.openUri("https://github.com/lynlioss/klang") }.isFailure
                        },
                        leadingContent = {
                            SettingsIconBadge(ImageVector.vectorResource(R.drawable.github))
                        },
                        supportingContent = {
                            Text("lynlioss/klang · Source code and releases", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        trailingContent = {
                            Icon(ImageVector.vectorResource(R.drawable.open_in_new), "Open on GitHub", tint = colors.onSurfaceVariant)
                        },
                        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerLow),
                    ) {
                        Text("GitHub", style = MaterialTheme.typography.titleMediumEmphasized)
                    }
                }
                if (githubLinkError) {
                    Text(
                        "Couldn't open GitHub.",
                        Modifier.padding(start = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryLabel(title: String) {
    Text(
        title,
        Modifier.padding(start = 6.dp),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SettingsIconBadge(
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
private fun SettingsNavRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick),
        leadingContent = { SettingsIconBadge(icon) },
        supportingContent = {
            Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
        },
        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerLow),
    ) {
        Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
    }
}

@Composable
private fun SettingsSwitchRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = Modifier.fillMaxWidth().toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = onCheckedChange,
        ),
        leadingContent = { SettingsIconBadge(icon) },
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors = klangSwitchColors(),
                thumbContent = {
                    if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize))
                },
            )
        },
        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerLow),
    ) {
        Text(title, style = MaterialTheme.typography.titleMediumEmphasized)
    }
}

private fun themeDisplayName(theme: String): String = when (theme) {
    "dark" -> "Dark"
    "light" -> "Light"
    else -> "System"
}
