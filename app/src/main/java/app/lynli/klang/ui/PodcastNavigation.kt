@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.lynli.klang.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal val PodcastIcon @Composable get() = ImageVector.vectorResource(app.lynli.klang.R.drawable.podcasts)

/** Stable destination IDs prevent the library selection from moving when Podcasts appears. */
@Composable
internal fun ExperienceNavigation(podcasts: Boolean, selected: Int, select: (Int) -> Unit, modifier: Modifier = Modifier) {
    val podcastWidth by animateFloatAsState(if (podcasts) 1f else .0001f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "Podcast destination width")
    Surface(
        modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()),
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 6.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExperienceDestination(0, "Home", Icons.Rounded.Home, selected, select, Modifier.weight(1f))
            ExperienceDestination(1, "Search", Icons.Rounded.Search, selected, select, Modifier.weight(1f))
            AnimatedVisibility(
                podcasts,
                modifier = Modifier.weight(podcastWidth.coerceAtLeast(.0001f)),
                enter = expandHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn() + scaleIn(initialScale = .6f),
                exit = shrinkHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut() + scaleOut(targetScale = .6f),
            ) {
                ExperienceDestination(3, "Podcasts", PodcastIcon, selected, select, Modifier.fillMaxWidth())
            }
            ExperienceDestination(2, "Library", Icons.Rounded.LibraryMusic, selected, select, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ExperienceDestination(
    id: Int,
    label: String,
    icon: ImageVector,
    selected: Int,
    select: (Int) -> Unit,
    modifier: Modifier,
) {
    val checked = selected == id
    val indicatorColor by animateColorAsState(
        if (checked) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent,
        MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "Nav indicator",
    )
    val contentColor = if (checked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true),
                role = Role.Tab,
                onClickLabel = label,
                onClick = { select(id) },
            )
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.width(56.dp).height(32.dp).clip(CircleShape).background(indicatorColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, Modifier.size(22.dp), tint = contentColor)
        }
        Text(
            label,
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
        )
    }
}
