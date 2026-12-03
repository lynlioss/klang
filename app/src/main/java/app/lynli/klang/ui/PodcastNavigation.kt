@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.lynli.klang.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal val PodcastIcon @Composable get() = ImageVector.vectorResource(app.lynli.klang.R.drawable.podcasts)

/**
 * Native Material 3 Expressive floating navigation bar using [HorizontalFloatingToolbar]
 * and [ShortNavigationBarItem] for compact height and a single native indicator/ripple animation.
 * Stable destination IDs prevent Library selection from shifting when Podcasts appears.
 */
@Composable
internal fun ExperienceNavigation(
    podcasts: Boolean,
    selected: Int,
    select: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val itemColors = ShortNavigationBarItemDefaults.colors(
        selectedIndicatorColor = MaterialTheme.colorScheme.secondaryContainer,
        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTextColorTopIconPosition = MaterialTheme.colorScheme.onSurface,
        selectedTextColorStartIconPosition = MaterialTheme.colorScheme.onSurface,
        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
            toolbarContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        contentPadding = PaddingValues(horizontal = 6.dp),
    ) {
        ShortNavigationBarItem(
            selected = selected == 0,
            onClick = { select(0) },
            icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
            label = { Text("Home", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            colors = itemColors,
        )
        ShortNavigationBarItem(
            selected = selected == 1,
            onClick = { select(1) },
            icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            label = { Text("Search", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            colors = itemColors,
        )
        AnimatedVisibility(
            visible = podcasts,
            enter = expandHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
            exit = shrinkHorizontally(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            ShortNavigationBarItem(
                selected = selected == 3,
                onClick = { select(3) },
                icon = { Icon(PodcastIcon, contentDescription = null) },
                label = { Text("Podcasts", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                colors = itemColors,
            )
        }
        ShortNavigationBarItem(
            selected = selected == 2,
            onClick = { select(2) },
            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
            label = { Text("Library", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            colors = itemColors,
        )
    }
}
