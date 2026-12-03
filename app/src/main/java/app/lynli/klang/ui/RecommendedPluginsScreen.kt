@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.lynli.klang.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lynli.klang.MusicViewModel
import app.lynli.klang.R

private data class RecommendedPluginEntry(
    val id: String,
    val title: String,
    val category: String,
    val description: String,
    val repoUrl: String,
    val requiresApk: Boolean,
)

private val RecommendedEntries = listOf(
    RecommendedPluginEntry(
        id = "spotify",
        title = "Sync",
        category = "Music & podcasts",
        description = "Stream your Spotify library, playlists and podcasts via YouTube or Qobuz, with offline downloads.",
        repoUrl = "https://github.com/lynlioss/klang-sync",
        requiresApk = true,
    ),
    RecommendedPluginEntry(
        id = "music-import",
        title = "Music Import",
        category = "Downloads",
        description = "Import songs, albums, EPs, playlists and episodes directly from music links.",
        repoUrl = "https://github.com/lynlioss/music-import-klang",
        requiresApk = true,
    ),
    RecommendedPluginEntry(
        id = "lrclib",
        title = "LRCLIB",
        category = "Lyrics",
        description = "Synchronized and word-timed lyrics for everything in your library.",
        repoUrl = "https://github.com/lynlioss/lrclib-klang",
        requiresApk = false,
    ),
    RecommendedPluginEntry(
        id = "klang-jam",
        title = "Jam",
        category = "Listen together",
        description = "Shared listening rooms for up to four people. Share a code and queue music together.",
        repoUrl = "https://github.com/lynlioss/klang-jam",
        requiresApk = true,
    ),
)

/** Standalone Discover/Recommended screen used during onboarding or when prompted from Import. */
@Composable
internal fun RecommendedPluginsScreen(model: MusicViewModel, complete: (() -> Unit)? = null, back: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.surface,
        topBar = {
            LargeTopAppBar(
                title = { Text("Recommended plugins", style = MaterialTheme.typography.headlineMediumEmphasized) },
                navigationIcon = {
                    back?.let {
                        IconButton(onClick = it, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                        }
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.surface,
                    scrolledContainerColor = colors.surfaceContainer,
                ),
            )
        },
        bottomBar = {
            complete?.let { onContinue ->
                Surface(color = colors.surface) {
                    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
                        Button(
                            onClick = onContinue,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                            shapes = ButtonDefaults.shapes(),
                        ) {
                            Text("Continue", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        },
    ) { padding ->
        DiscoverPluginsContent(
            model = model,
            onOpenInstalled = null,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}

@Composable
internal fun DiscoverPluginsContent(
    model: MusicViewModel,
    onOpenInstalled: ((String) -> Unit)?,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val catalog by model.pluginCatalog.collectAsStateWithLifecycle()
    val config by model.plugins.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "discover-note") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surfaceContainerLow,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Info, null, Modifier.size(20.dp), tint = colors.primary)
                    Text(
                        "Service plugins install as separate APKs from GitHub, then appear automatically here to enable.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        items(RecommendedEntries, key = { it.id }) { entry ->
            val installed = catalog.installed.any { it.manifest.id == entry.id }
            val enabled = entry.id in config.enabled
            val busy = catalog.busyId == entry.id || catalog.busyId == "recommended"

            Surface(
                onClick = {
                    if (installed && onOpenInstalled != null) onOpenInstalled(entry.id)
                },
                enabled = installed && onOpenInstalled != null,
                shape = RoundedCornerShape(24.dp),
                color = colors.surfaceContainerLow,
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        RecommendedPluginBadge(entry.id, active = enabled)
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(entry.title, style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (enabled) {
                                    Surface(
                                        shape = CircleShape,
                                        color = colors.primaryContainer,
                                        contentColor = colors.onPrimaryContainer,
                                    ) {
                                        Text(
                                            "Active",
                                            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                            Text(
                                entry.category,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }

                    Text(
                        entry.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )

                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        when {
                            enabled && onOpenInstalled != null -> {
                                FilledTonalButton(
                                    onClick = { onOpenInstalled(entry.id) },
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text("Manage")
                                }
                            }
                            enabled -> {
                                FilledTonalButton(
                                    onClick = {},
                                    enabled = false,
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Enabled")
                                }
                            }
                            installed -> {
                                Button(
                                    onClick = { model.enablePlugin(entry.id, true) },
                                    enabled = catalog.busyId == null,
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Text("Enable")
                                }
                            }
                            else -> {
                                FilledTonalButton(
                                    onClick = { model.installRecommendedPlugin(entry.repoUrl) },
                                    enabled = catalog.busyId == null,
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    if (busy) {
                                        LoadingIndicator(Modifier.size(20.dp))
                                    } else {
                                        Icon(
                                            if (entry.requiresApk) Icons.Rounded.OpenInNew else Icons.Rounded.Download,
                                            null,
                                            Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (entry.requiresApk) "Get on GitHub" else "Install")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        catalog.error?.let { error ->
            item(key = "discover-error") {
                PluginError(error, model::clearPluginError)
            }
        }
    }
}

@Composable
private fun RecommendedPluginBadge(id: String, active: Boolean) {
    val colors = MaterialTheme.colorScheme
    if (id == "lrclib") {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.lrclib), "LRCLIB logo", Modifier.fillMaxSize(), tint = Color.Unspecified)
        }
        return
    }
    Surface(
        modifier = Modifier.size(48.dp),
        shape = RoundedCornerShape(16.dp),
        color = if (active) colors.primaryContainer else colors.secondaryContainer,
        contentColor = if (active) colors.onPrimaryContainer else colors.onSecondaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            val icon: ImageVector = when (id) {
                "spotify" -> Icons.Rounded.Autorenew
                "music-import" -> Icons.Rounded.Download
                "klang-jam" -> Icons.Rounded.GraphicEq
                else -> ImageVector.vectorResource(R.drawable.extension)
            }
            Icon(icon, null, Modifier.size(24.dp))
        }
    }
}
