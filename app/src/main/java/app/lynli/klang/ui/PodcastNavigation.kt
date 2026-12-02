@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.lynli.klang.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal val PodcastIcon @Composable get() = androidx.compose.ui.graphics.vector.ImageVector.vectorResource(app.lynli.klang.R.drawable.podcasts)

/** Stable destination IDs prevent the library selection from moving when Podcasts appears. */
@Composable
internal fun ExperienceNavigation(podcasts: Boolean, selected: Int, select: (Int) -> Unit, modifier: Modifier = Modifier) {
    val podcastWidth by animateFloatAsState(if (podcasts) 1f else .0001f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "Podcast destination width")
    Surface(modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainer, shadowElevation = 6.dp) {
        Row(Modifier.fillMaxWidth().heightIn(min = 80.dp).padding(horizontal = 8.dp, vertical = 4.dp)) {
            ExperienceDestination(0, "Home", Icons.Rounded.Home, selected, select, Modifier.weight(1f))
            ExperienceDestination(1, "Search", Icons.Rounded.Search, selected, select, Modifier.weight(1f))
            AnimatedVisibility(podcasts, modifier = Modifier.weight(podcastWidth.coerceAtLeast(.0001f)),
                enter = expandHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn() + scaleIn(initialScale = .6f),
                exit = shrinkHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut() + scaleOut(targetScale = .6f)) {
                ExperienceDestination(3, "Podcasts", PodcastIcon, selected, select, Modifier.fillMaxWidth())
            }
            ExperienceDestination(2, "Library", Icons.Rounded.LibraryMusic, selected, select, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ExperienceDestination(id: Int, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Int, select: (Int) -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
        val checked = selected == id
        FilledTonalIconToggleButton(checked, { select(id) }, Modifier.width(56.dp).height(36.dp),
            colors = IconButtonDefaults.filledTonalIconToggleButtonColors(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                checkedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                checkedContentColor = MaterialTheme.colorScheme.onSurface,
            )) {
            Icon(icon, label, tint = if (checked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(label, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium,
            color = if (checked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}
