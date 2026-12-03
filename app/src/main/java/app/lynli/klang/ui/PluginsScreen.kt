@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lynli.klang.MusicViewModel
import app.lynli.klang.R
import app.lynli.klang.plugins.PluginCandidate
import app.lynli.klang.plugins.PluginCatalog
import app.lynli.klang.plugins.PluginConfiguration
import app.lynli.klang.plugins.PluginManifest
import app.lynli.klang.plugins.PluginSetting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun PluginsScreen(model: MusicViewModel, startRecommended: Boolean = false, back: () -> Unit) {
    val config by model.plugins.collectAsStateWithLifecycle()
    val catalog by model.pluginCatalog.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(if (startRecommended) 1 else 0) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val motion = motionEnabled()
    val scheme = MaterialTheme.motionScheme
    LaunchedEffect(catalog.installed) {
        if (selected != null && catalog.installed.none { it.manifest.id == selected }) selected = null
    }
    BackHandler(selected != null || (tab == 1 && !startRecommended)) {
        if (selected != null) selected = null else tab = 0
    }
    if (adding) InstallPluginSheet(model, catalog) { adding = false }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        AnimatedContent(
            targetState = selected,
            transitionSpec = {
                val forward = targetState != null
                (slideInHorizontally(if (motion) scheme.defaultSpatialSpec() else snap()) { if (forward) it / 4 else -it / 4 } +
                    fadeIn(if (motion) scheme.defaultEffectsSpec() else snap())) togetherWith
                    (slideOutHorizontally(if (motion) scheme.defaultSpatialSpec() else snap()) { if (forward) -it / 4 else it / 4 } +
                        fadeOut(if (motion) scheme.defaultEffectsSpec() else snap()))
            },
            label = "Plugin navigation",
        ) { id ->
            val plugin = catalog.installed.find { it.manifest.id == id }?.manifest
            if (plugin == null) {
                PluginsHub(
                    catalog = catalog,
                    config = config,
                    model = model,
                    tab = tab,
                    onSelectTab = { tab = it },
                    onOpenPlugin = { selected = it },
                    onAdd = { adding = true },
                    onBack = back,
                )
            } else {
                PluginDetailScreen(
                    plugin = plugin,
                    config = config,
                    catalog = catalog,
                    model = model,
                    onBack = { selected = null },
                )
            }
        }
    }
}

@Composable
private fun PluginsHub(
    catalog: PluginCatalog,
    config: PluginConfiguration,
    model: MusicViewModel,
    tab: Int,
    onSelectTab: (Int) -> Unit,
    onOpenPlugin: (String) -> Unit,
    onAdd: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val activePlugins = remember(catalog.installed, config.enabled) {
        catalog.installed.filter { it.manifest.id in config.enabled }
    }
    val inactivePlugins = remember(catalog.installed, config.enabled) {
        catalog.installed.filter { it.manifest.id !in config.enabled }
    }
    val updatable = remember(catalog.installed, catalog.updates) {
        catalog.installed.mapNotNull { entry -> catalog.updates[entry.manifest.id]?.let { entry.manifest to it } }
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.surface,
        topBar = {
            LargeTopAppBar(
                title = { Text("Plugins", style = MaterialTheme.typography.headlineMediumEmphasized) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to settings")
                    }
                },
                actions = {
                    IconButton(
                        onClick = { model.checkPluginUpdates() },
                        enabled = !catalog.checking && catalog.busyId == null,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        if (catalog.checking) LoadingIndicator(Modifier.size(22.dp))
                        else Icon(Icons.Rounded.Refresh, "Check for updates")
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.surface,
                    scrolledContainerColor = colors.surfaceContainer,
                ),
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAdd,
                modifier = Modifier.navigationBarsPadding(),
                containerColor = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
                icon = { Icon(Icons.Rounded.Add, null) },
                text = { Text("Add plugin") },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Connected M3 Expressive segmented toggle between Installed and Discover.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ToggleButton(
                    checked = tab == 0,
                    onCheckedChange = { onSelectTab(0) },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                ) {
                    Text(
                        if (catalog.installed.isNotEmpty()) "Installed (${catalog.installed.size})" else "Installed",
                        maxLines = 1,
                    )
                }
                ToggleButton(
                    checked = tab == 1,
                    onCheckedChange = { onSelectTab(1) },
                    modifier = Modifier.weight(1f),
                    shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                ) {
                    Text("Discover", maxLines = 1)
                }
            }

            val tabEffects = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    fadeIn(tabEffects) togetherWith fadeOut(tabEffects)
                },
                label = "Plugin hub tab",
                modifier = Modifier.weight(1f),
            ) { currentTab ->
                if (currentTab == 0) {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 112.dp),
                    ) {
                        // Dedicated Updates section at top — keeps every plugin row's spacing crisp and uniform!
                        if (updatable.isNotEmpty()) {
                            item(key = "updates-header") {
                                Text(
                                    "Updates available",
                                    Modifier.padding(start = 6.dp, top = 8.dp, bottom = 10.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.tertiary,
                                )
                            }
                            itemsIndexed(updatable, key = { _, (plugin, _) -> "update:${plugin.id}" }) { index, (plugin, candidate) ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = ListItemDefaults.SegmentedGap),
                                    shape = ListItemDefaults.segmentedShapes(index, updatable.size).shape,
                                    color = colors.tertiaryContainer,
                                    contentColor = colors.onTertiaryContainer,
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        PluginIconBadge(plugin, size = 40.dp, tinted = false)
                                        Column(Modifier.weight(1f)) {
                                            Text(plugin.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "v${plugin.version} → v${candidate.manifest.version}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onTertiaryContainer.copy(alpha = 0.8f),
                                            )
                                        }
                                        Button(
                                            onClick = { model.installPlugin(candidate) },
                                            enabled = catalog.busyId == null,
                                            shapes = ButtonDefaults.shapes(),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = colors.tertiary,
                                                contentColor = colors.onTertiary,
                                            ),
                                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                        ) {
                                            if (catalog.busyId == plugin.id) LoadingIndicator(Modifier.size(18.dp), color = colors.onTertiary)
                                            else Text(if (candidate.requiresApp) "GitHub" else "Update", maxLines = 1)
                                        }
                                    }
                                }
                            }
                            item(key = "updates-spacer") { Spacer(Modifier.height(16.dp)) }
                        }

                        if (activePlugins.isNotEmpty()) {
                            item(key = "active-header") {
                                Text(
                                    "Enabled",
                                    Modifier.padding(start = 6.dp, top = 8.dp, bottom = 10.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primary,
                                )
                            }
                            itemsIndexed(activePlugins, key = { _, entry -> "active:${entry.manifest.id}" }) { index, entry ->
                                InstalledPluginRow(
                                    plugin = entry.manifest,
                                    index = index,
                                    count = activePlugins.size,
                                    enabled = true,
                                    hasUpdate = entry.manifest.id in catalog.updates,
                                    busy = catalog.busyId == entry.manifest.id,
                                    anyBusy = catalog.busyId != null,
                                    onOpen = { onOpenPlugin(entry.manifest.id) },
                                    onToggle = { model.enablePlugin(entry.manifest.id, it) },
                                )
                            }
                        }

                        if (inactivePlugins.isNotEmpty()) {
                            item(key = "inactive-header") {
                                Text(
                                    if (activePlugins.isNotEmpty()) "Disabled" else "Installed",
                                    Modifier.padding(start = 6.dp, top = 20.dp, bottom = 10.dp),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            itemsIndexed(inactivePlugins, key = { _, entry -> "inactive:${entry.manifest.id}" }) { index, entry ->
                                InstalledPluginRow(
                                    plugin = entry.manifest,
                                    index = index,
                                    count = inactivePlugins.size,
                                    enabled = false,
                                    hasUpdate = entry.manifest.id in catalog.updates,
                                    busy = catalog.busyId == entry.manifest.id,
                                    anyBusy = catalog.busyId != null,
                                    onOpen = { onOpenPlugin(entry.manifest.id) },
                                    onToggle = { model.enablePlugin(entry.manifest.id, it) },
                                )
                            }
                        }

                        if (catalog.installed.isEmpty()) {
                            item(key = "empty-plugins") {
                                Surface(
                                    Modifier.fillMaxWidth().padding(top = 12.dp),
                                    shape = RoundedCornerShape(28.dp),
                                    color = colors.surfaceContainerLow,
                                ) {
                                    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Icon(ImageVector.vectorResource(R.drawable.extension), null, Modifier.size(36.dp), tint = colors.primary)
                                        Text("No plugins installed yet", style = MaterialTheme.typography.titleLargeEmphasized)
                                        Text(
                                            "Browse recommended plugins in Discover or tap Add plugin to install any GitHub plugin.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = colors.onSurfaceVariant,
                                        )
                                        FilledTonalButton({ onSelectTab(1) }, shapes = ButtonDefaults.shapes()) {
                                            Text("Explore Discover")
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "plugin-error") {
                            Box(Modifier.padding(top = 12.dp)) {
                                PluginError(catalog.error, model::clearPluginError)
                            }
                        }
                    }
                } else {
                    DiscoverPluginsContent(
                        model = model,
                        onOpenInstalled = { id -> onOpenPlugin(id) },
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 112.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun InstalledPluginRow(
    plugin: PluginManifest,
    index: Int,
    count: Int,
    enabled: Boolean,
    hasUpdate: Boolean,
    busy: Boolean,
    anyBusy: Boolean,
    onOpen: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = ListItemDefaults.SegmentedGap)
            .clickable(onClickLabel = "Open ${plugin.name}", onClick = onOpen),
        leadingContent = { PluginIconBadge(plugin, size = 44.dp, tinted = enabled) },
        supportingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    "${plugin.type.label} · v${plugin.version}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hasUpdate) {
                    Surface(
                        shape = CircleShape,
                        color = colors.tertiaryContainer,
                        contentColor = colors.onTertiaryContainer,
                    ) {
                        Text(
                            "Update",
                            Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        },
        trailingContent = {
            if (busy) {
                LoadingIndicator(Modifier.size(28.dp))
            } else {
                Switch(
                    checked = enabled,
                    onCheckedChange = onToggle,
                    enabled = !anyBusy,
                    colors = klangSwitchColors(),
                    thumbContent = {
                        if (enabled) Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize))
                    },
                    modifier = Modifier.semantics { contentDescription = "Enable ${plugin.name}" },
                )
            }
        },
        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerLow),
    ) {
        Text(plugin.name, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun PluginIconBadge(plugin: PluginManifest, size: androidx.compose.ui.unit.Dp = 44.dp, tinted: Boolean = true) {
    val colors = MaterialTheme.colorScheme
    val corner = (size.value * 0.34f).dp
    if (plugin.id == "lrclib") {
        Box(Modifier.size(size).clip(RoundedCornerShape(corner)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.lrclib), "LRCLIB logo", Modifier.fillMaxSize(), tint = Color.Unspecified)
        }
        return
    }
    Surface(
        modifier = Modifier.size(size),
        shape = RoundedCornerShape(corner),
        color = if (tinted) colors.secondaryContainer else colors.surfaceContainerHigh,
        contentColor = if (tinted) colors.onSecondaryContainer else colors.onSurfaceVariant,
    ) {
        Box(contentAlignment = Alignment.Center) {
            PluginGlyph(plugin, Modifier.size(size * 0.54f), useCurrentTint = true)
        }
    }
}

@Composable
internal fun PluginGlyph(plugin: PluginManifest, modifier: Modifier = Modifier, useCurrentTint: Boolean = false) {
    val tint = if (useCurrentTint) LocalContentColor.current else MaterialTheme.colorScheme.primary
    if (plugin.id == "lrclib") Icon(painterResource(R.drawable.lrclib), "LRCLIB logo", modifier, tint = Color.Unspecified)
    else if (plugin.id == "spotify") Icon(Icons.Rounded.Autorenew, null, modifier, tint = tint)
    else if (plugin.musicSource?.badge == "spotify") Icon(painterResource(R.drawable.spotify), null, modifier, tint = tint)
    else if (plugin.musicSource != null) Icon(Icons.Rounded.MusicNote, null, modifier, tint = tint)
    else Icon(
        if (plugin.extension != null) Icons.Rounded.GraphicEq
        else if (plugin.musicImport != null) Icons.Rounded.Download
        else ImageVector.vectorResource(R.drawable.lyrics),
        null,
        modifier,
        tint = tint,
    )
}

@Composable
private fun PluginDetailScreen(
    plugin: PluginManifest,
    config: PluginConfiguration,
    catalog: PluginCatalog,
    model: MusicViewModel,
    onBack: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var linkError by remember(plugin.id) { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }
    val busy = catalog.busyId != null
    val active = plugin.id in config.enabled
    val motion = motionEnabled()
    val effects = if (motion) MaterialTheme.motionScheme.fastEffectsSpec<Color>() else snap()
    val toggleContainer by animateColorAsState(if (active) colors.primaryContainer else colors.surfaceContainerHigh, effects, label = "Plugin toggle fill")
    val toggleContent by animateColorAsState(if (active) colors.onPrimaryContainer else colors.onSurface, effects, label = "Plugin toggle ink")
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()

    if (removing) {
        AlertDialog(
            onDismissRequest = { removing = false },
            shape = MaterialTheme.shapes.extraLarge,
            icon = { Icon(Icons.Rounded.DeleteOutline, null, tint = colors.error) },
            title = { Text("Uninstall ${plugin.name}?") },
            text = { Text("Removes ${plugin.name} from Klang and clears its settings. Separate Android service APKs stay installed on the device until removed in Android settings.") },
            confirmButton = {
                Button(
                    onClick = { removing = false; model.uninstallPlugin(plugin.id) },
                    colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                ) { Text("Uninstall") }
            },
            dismissButton = { TextButton({ removing = false }) { Text("Cancel") } },
        )
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.surface,
        topBar = {
            TopAppBar(
                title = { Text(plugin.type.label, style = MaterialTheme.typography.titleMedium, color = colors.onSurfaceVariant) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to plugins")
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.surface,
                    scrolledContainerColor = colors.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Open, airy Android App Info hero header (no boxy card wrapper).
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                PluginIconBadge(plugin, size = 72.dp, tinted = active)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(plugin.name, style = MaterialTheme.typography.headlineMediumEmphasized)
                    Text(
                        "${plugin.author} · v${plugin.version}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (active) colors.secondaryContainer else colors.surfaceContainerHigh,
                        contentColor = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    ) {
                        Text(
                            if (active) "Active · ${plugin.type.label}" else "Disabled · ${plugin.type.label}",
                            Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // Master Enable Switch Banner (proper high contrast + plugin's actual icon).
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .toggleable(
                        value = active,
                        enabled = !busy,
                        role = Role.Switch,
                        onValueChange = { model.enablePlugin(plugin.id, it) },
                    ),
                shape = RoundedCornerShape(28.dp),
                color = toggleContainer,
                contentColor = toggleContent,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    PluginGlyph(plugin, Modifier.size(24.dp), useCurrentTint = true)
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (active) "${plugin.name} is on" else "Enable ${plugin.name}",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = toggleContent,
                        )
                        Text(
                            if (active) "Running inside Klang" else "Turn on to use this plugin",
                            style = MaterialTheme.typography.bodySmall,
                            color = toggleContent.copy(alpha = 0.78f),
                        )
                    }
                    Switch(
                        checked = active,
                        onCheckedChange = null,
                        enabled = !busy,
                        colors = if (active) klangBannerSwitchColors() else klangSwitchColors(),
                        thumbContent = { if (active) Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize)) },
                        modifier = Modifier.semantics { contentDescription = "Enable ${plugin.name}" },
                    )
                }
            }

            // Update card when a newer version is available.
            catalog.updates[plugin.id]?.let { update ->
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.tertiaryContainer,
                    contentColor = colors.onTertiaryContainer,
                ) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Rounded.SystemUpdateAlt, null)
                            Column(Modifier.weight(1f)) {
                                Text("Update available", style = MaterialTheme.typography.titleMediumEmphasized)
                                Text(
                                    "v${plugin.version} → v${update.manifest.version} · Your settings will be kept",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onTertiaryContainer.copy(alpha = 0.82f),
                                )
                            }
                        }
                        Button(
                            onClick = { model.installPlugin(update) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.buttonColors(containerColor = colors.tertiary, contentColor = colors.onTertiary),
                        ) {
                            if (catalog.busyId == plugin.id) LoadingIndicator(Modifier.size(20.dp), color = colors.onTertiary)
                            else Text(if (update.requiresApp) "Download update on GitHub" else "Install update")
                        }
                    }
                }
            }

            // Quick Actions row: Accounts/Settings + Links + Uninstall neatly unified.
            val settingsActivity = plugin.musicSource?.settingsActivity
            if (settingsActivity != null) {
                Button(
                    onClick = { model.musicSources.settings(plugin.id) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Settings, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Accounts & playback settings")
                }
            }

            if (plugin.buttons.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    plugin.buttons.take(3).forEach { button ->
                        FilledTonalButton(
                            onClick = { linkError = runCatching { uriHandler.openUri(button.url) }.isFailure },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Icon(
                                when (button.icon) {
                                    "donate" -> Icons.Rounded.Favorite
                                    "source" -> Icons.Rounded.Code
                                    else -> Icons.Rounded.OpenInNew
                                },
                                null,
                                Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(button.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (linkError) {
                    Text(
                        "Couldn't open this link. Check that a browser is installed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                }
            }

            PluginError(catalog.error, model::clearPluginError)

            // Plugin-declared preferences in native M3 Expressive segmented group.
            if (plugin.settings.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Preferences",
                        Modifier.padding(start = 6.dp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        plugin.settings.forEachIndexed { index, setting ->
                            PluginSettingItem(
                                plugin = plugin,
                                setting = setting,
                                index = index,
                                count = plugin.settings.size,
                                config = config,
                                model = model,
                                enabled = !busy,
                            )
                        }
                    }
                }
            }

            // Features / Capabilities chips if declared in manifest.
            if (plugin.features.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Capabilities",
                        Modifier.padding(start = 6.dp),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        plugin.features.forEach { feature ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceContainerLow,
                                contentColor = colors.onSurface,
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = colors.primary)
                                    Text(feature, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }

            // About & Privacy unified M3 Expressive segmented card group.
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "About",
                    Modifier.padding(start = 6.dp),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                )
                val sectionsCount = if (plugin.privacy.isNotBlank()) 2 else 1
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    Surface(
                        shape = ListItemDefaults.segmentedShapes(0, sectionsCount).shape,
                        color = colors.surfaceContainerLow,
                    ) {
                        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Rounded.Info, null, Modifier.size(20.dp), tint = colors.primary)
                                Text("Overview", style = MaterialTheme.typography.titleMediumEmphasized)
                            }
                            Text(
                                plugin.description.ifBlank { plugin.summary },
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    if (plugin.privacy.isNotBlank()) {
                        Surface(
                            shape = ListItemDefaults.segmentedShapes(1, sectionsCount).shape,
                            color = colors.surfaceContainerLow,
                        ) {
                            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Rounded.Lock, null, Modifier.size(20.dp), tint = colors.primary)
                                    Text("Privacy & how it works", style = MaterialTheme.typography.titleMediumEmphasized)
                                }
                                Text(
                                    plugin.privacy,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Uninstall action cleanly separated at the bottom.
            FilledTonalButton(
                onClick = { removing = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shapes = ButtonDefaults.shapes(),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colors.errorContainer,
                    contentColor = colors.onErrorContainer,
                ),
            ) {
                Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Uninstall ${plugin.name}")
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PluginSettingItem(
    plugin: PluginManifest,
    setting: PluginSetting,
    index: Int,
    count: Int,
    config: PluginConfiguration,
    model: MusicViewModel,
    enabled: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val shape = ListItemDefaults.segmentedShapes(index, count).shape
    if (setting is PluginSetting.Toggle) {
        val checked = config.boolean(plugin, setting.id)
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(index, count),
            modifier = Modifier.fillMaxWidth().toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = { model.pluginSetting(plugin.id, setting.id, it.toString()) },
            ),
            leadingContent = {
                Icon(
                    if (setting.id == "cacheLyrics") Icons.Rounded.Download else Icons.Rounded.Settings,
                    null,
                    tint = colors.onSurfaceVariant,
                )
            },
            supportingContent = if (setting.description.isNotBlank()) ({ Text(setting.description) }) else null,
            trailingContent = {
                Switch(
                    checked = checked,
                    onCheckedChange = null,
                    enabled = enabled,
                    colors = klangSwitchColors(),
                    thumbContent = { if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(SwitchDefaults.IconSize)) },
                    modifier = Modifier.semantics { contentDescription = setting.title },
                )
            },
            colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainerLow),
        ) {
            Text(setting.title, style = MaterialTheme.typography.titleMediumEmphasized)
        }
        return
    }

    Surface(shape = shape, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    when (setting) {
                        is PluginSetting.Range -> Icons.Rounded.GraphicEq
                        is PluginSetting.Text -> Icons.Rounded.Code
                        is PluginSetting.Choice -> Icons.Rounded.Settings
                        else -> Icons.Rounded.Settings
                    },
                    null,
                    tint = colors.onSurfaceVariant,
                )
                Column(Modifier.weight(1f)) {
                    Text(setting.title, style = MaterialTheme.typography.titleMediumEmphasized)
                    if (setting.description.isNotBlank()) {
                        Text(setting.description, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant)
                    }
                }
            }
            when (setting) {
                is PluginSetting.Range -> {
                    var value by remember(plugin.id, config.value(plugin, setting)) { mutableFloatStateOf(config.integer(plugin, setting.id).toFloat()) }
                    val slider = remember(setting) {
                        SliderState(
                            trackRange = setting.min.toFloat()..setting.max.toFloat(),
                            steps = (setting.max - setting.min) / setting.step - 1,
                        )
                    }
                    slider.value = value
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = CircleShape, color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer) {
                            Text(
                                "${value.roundToInt()} ${setting.unit}".trim(),
                                Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = { value = setting.default.toFloat(); model.pluginSetting(plugin.id, setting.id, setting.defaultValue) },
                            enabled = enabled && value.roundToInt() != setting.default,
                        ) { Text("Reset") }
                    }
                    Slider(
                        state = slider,
                        enabled = enabled,
                        onValueChange = { value = it },
                        onValueChangeFinished = { model.pluginSetting(plugin.id, setting.id, value.roundToInt().toString()) },
                        modifier = Modifier.semantics { contentDescription = setting.title },
                    )
                }
                is PluginSetting.Text -> {
                    val saved = config.value(plugin, setting)
                    var value by remember(plugin.id, saved) { mutableStateOf(saved) }
                    OutlinedTextField(
                        value,
                        { value = it.take(4096).replace("\n", "").replace("\r", "") },
                        Modifier.fillMaxWidth(),
                        enabled = enabled,
                        singleLine = true,
                        shape = KlangFieldShape,
                        label = { Text(setting.title) },
                        visualTransformation = if (setting.secret) PasswordVisualTransformation() else VisualTransformation.None,
                    )
                    FilledTonalButton(
                        onClick = { model.pluginSetting(plugin.id, setting.id, value) },
                        enabled = enabled && value != saved,
                        modifier = Modifier.align(Alignment.End),
                        shapes = ButtonDefaults.shapes(),
                    ) { Text("Save") }
                }
                is PluginSetting.Choice -> FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    setting.options.forEach { option ->
                        FilterChip(
                            selected = config.value(plugin, setting) == option.value,
                            onClick = { model.pluginSetting(plugin.id, setting.id, option.value) },
                            enabled = enabled,
                            label = { Text(option.label) },
                            shapes = klangFilterChipShapes(),
                        )
                    }
                }
                is PluginSetting.Toggle -> Unit
            }
        }
    }
}

@Composable
internal fun PluginError(error: String?, dismiss: () -> Unit) {
    if (error == null) return
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(error, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            IconButton(dismiss) { Icon(Icons.Rounded.Close, "Dismiss plugin error") }
        }
    }
}

@Composable
private fun InstallPluginSheet(model: MusicViewModel, catalog: PluginCatalog, dismiss: () -> Unit) {
    var link by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var candidate by remember { mutableStateOf<PluginCandidate?>(null) }
    var installing by remember { mutableStateOf(false) }
    val alreadyInstalled = candidate?.let { result ->
        catalog.installed.any {
            it.manifest.id == result.manifest.id && it.manifest.version == result.manifest.version
        }
    } == true
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    LaunchedEffect(installing, catalog.busyId, catalog.installed) {
        if (installing && catalog.busyId == null) {
            if (catalog.installed.any { it.manifest.id == candidate?.manifest?.id && it.manifest.version == candidate?.manifest?.version }) {
                sheet.hide(); dismiss()
            } else { installing = false; error = catalog.error }
        }
    }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = sheet,
        shape = KlangSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle(Modifier.padding(top = 10.dp)) },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
            Text("Add plugin", style = MaterialTheme.typography.headlineMediumEmphasized)
            Text(
                "Paste a GitHub repository link to inspect and install a plugin.",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                link, { link = it; candidate = null; error = null },
                Modifier.fillMaxWidth().padding(top = 20.dp),
                enabled = !loading && !installing, singleLine = true, shape = KlangFieldShape,
                label = { Text("GitHub repository") }, placeholder = { Text("https://github.com/owner/plugin") },
                leadingIcon = { Icon(Icons.Rounded.Code, null) }, isError = error != null,
            )
            candidate?.let { result ->
                Surface(Modifier.padding(top = 16.dp), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(result.manifest.name, style = MaterialTheme.typography.titleLargeEmphasized)
                        Text("${result.manifest.author} · v${result.manifest.version}", style = MaterialTheme.typography.bodySmall)
                        Text(result.manifest.summary, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                        if (result.manifest.privacy.isNotBlank()) Text(
                            result.manifest.privacy, Modifier.padding(top = 8.dp),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (result.requiresApp) Text(
                            "Install the plugin APK from GitHub in your browser, then return to Klang to enable it.",
                            Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            error?.let { Text(it, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.End) {
                val height = ButtonDefaults.MediumContainerHeight
                Button(
                    onClick = {
                        val ready = candidate
                        if (ready == null) {
                            loading = true; error = null
                            scope.launch {
                                try { candidate = model.inspectPlugin(link) }
                                catch (cancelled: CancellationException) { throw cancelled }
                                catch (failure: Exception) { error = failure.message ?: "Couldn't find this plugin." }
                                finally { loading = false }
                            }
                        } else { error = null; installing = true; model.installPlugin(ready) }
                    },
                    enabled = link.isNotBlank() && !loading && !installing && !alreadyInstalled && catalog.busyId == null,
                    modifier = Modifier.heightIn(min = height),
                    shapes = ButtonDefaults.shapesFor(height),
                    contentPadding = ButtonDefaults.contentPaddingFor(height),
                ) {
                    if (loading || installing) LoadingIndicator(Modifier.size(24.dp))
                    else {
                        Icon(if (candidate == null) Icons.Rounded.Search else Icons.Rounded.Download, null, Modifier.size(ButtonDefaults.SmallIconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(
                            if (candidate == null) "Find plugin"
                            else if (alreadyInstalled) "Installed"
                            else if (candidate?.requiresApp == true) "Open GitHub"
                            else "Install",
                            style = ButtonDefaults.textStyleFor(height),
                        )
                    }
                }
            }
        }
    }
}
