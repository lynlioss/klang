@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.lynli.klang.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarArrangement
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal val PodcastIcon @Composable get() = ImageVector.vectorResource(app.lynli.klang.R.drawable.podcasts)

/**
 * Full-width floating Material 3 Expressive navigation bar using [ShortNavigationBar]
 * and [ShortNavigationBarItem] for compact native height, equal-width tabs, and a single
 * native pill indicator + ripple animation.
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
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        shadowElevation = 6.dp,
    ) {
        ShortNavigationBar(
            modifier = Modifier.fillMaxWidth().clip(CircleShape),
            containerColor = Color.Transparent,
            windowInsets = WindowInsets(0, 0, 0, 0),
            arrangement = ShortNavigationBarArrangement.EqualWeight,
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
            if (podcasts) {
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
}
