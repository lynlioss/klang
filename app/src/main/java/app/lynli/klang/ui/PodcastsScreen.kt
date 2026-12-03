@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.lynli.klang.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.lynli.klang.MusicState
import app.lynli.klang.MusicViewModel
import app.lynli.klang.R
import app.lynli.klang.data.*
import app.lynli.klang.plugins.PodcastHomeEpisode
import app.lynli.klang.plugins.SourceCollection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class PodcastShow(
    val id: String,
    val title: String,
    val publisher: String,
    val artwork: Track,
    val episodes: List<Track> = emptyList(),
    val source: SourceCollection? = null,
)

internal fun SourceCollection.toPodcastShow(): PodcastShow = PodcastShow(
    id = identity,
    title = title,
    publisher = subtitle,
    artwork = Track(
        Uri.parse(identity), title, subtitle, title, 0,
        artworkUrl = artwork, kind = MediaKind.PODCAST, showId = id,
    ),
    source = this,
)

internal fun podcastShows(tracks: List<Track>, sources: List<SourceCollection> = emptyList()): List<PodcastShow> {
    val local = tracks.filter { it.isPodcast && it.providerId == null }.groupBy { it.podcastShowKey }.map { (id, episodes) ->
        val first = episodes.first()
        val ordered = episodes.sortedWith(compareBy<Track> { it.releaseDate }.thenBy { it.seasonNumber }
            .thenBy { it.episodeNumber }.thenBy { it.added }.thenBy { it.title })
        val source = sources.find { it.id == id }
        PodcastShow(
            source?.identity ?: id,
            source?.title ?: first.album.takeUnless { it.isBlank() || it == "Unknown album" } ?: first.artist,
            first.artist, first, ordered, source,
        )
    }
    val remote = sources.filter { source -> local.none { it.source?.identity == source.identity } }.map { source ->
        val episodes = tracks.filter { it.isPodcast && it.showId == source.id }
            .sortedWith(compareBy<Track> { it.releaseDate }.thenBy { it.seasonNumber }.thenBy { it.episodeNumber })
        source.toPodcastShow().copy(episodes = episodes)
    }
    return remote + local
}

internal fun podcastShowForEpisode(episode: Track, state: MusicState): PodcastShow {
    val matchingSource = (state.podcastShows + state.podcastRecommendations)
        .firstOrNull { it.id == episode.showId || it.identity == episode.showId }
    if (matchingSource != null) return matchingSource.toPodcastShow()
    val source = if (episode.providerId != null && episode.showId.isNotBlank()) {
        SourceCollection(
            providerId = episode.providerId,
            id = episode.showId,
            kind = "show",
            title = episode.album.ifBlank { episode.title },
            subtitle = episode.artist,
            artwork = episode.artworkUrl,
            total = 0,
            section = "",
            payload = org.json.JSONObject().put("id", episode.showId).put("kind", "show")
                .put("title", episode.album.ifBlank { episode.title })
                .put("subtitle", episode.artist)
                .put("artwork", episode.artworkUrl.orEmpty()).toString(),
        )
    } else null
    return PodcastShow(
        id = source?.identity ?: episode.podcastShowKey,
        title = episode.album.takeUnless { it.isBlank() || it == "Unknown album" } ?: episode.artist,
        publisher = episode.artist,
        artwork = episode,
        episodes = (state.podcasts + state.inProgressPodcasts).filter { it.podcastShowKey == episode.podcastShowKey }.distinctBy(Track::id),
        source = source,
    )
}

@Composable
internal fun PodcastsScreen(
    state: MusicState,
    model: MusicViewModel,
    settings: () -> Unit,
    import: () -> Unit,
    search: () -> Unit,
    open: (PodcastShow) -> Unit,
    openPlayer: () -> Unit,
    bottom: Dp,
    downloads: () -> Unit,
) {
    val shows = remember(state.podcasts, state.podcastShows) { podcastShows(state.podcasts, state.podcastShows) }
    val continuing = remember(state.inProgressPodcasts, state.podcasts, state.podcastShows, state.podcastProgress) {
        val knownEpisodes = (state.inProgressPodcasts + state.podcasts).filter { it.isPodcast }.distinctBy(Track::id)
        val byShow = knownEpisodes.groupBy { it.podcastShowKey }
        val entries = mutableListOf<Triple<PodcastShow, Track, Long>>()
        // Include unfinished episodes or next episode after a completed one, newest activity first.
        byShow.forEach { (_, showEpisodes) ->
            val ordered = showEpisodes.sortedWith(compareBy<Track> { it.releaseDate }.thenBy { it.seasonNumber }
                .thenBy { it.episodeNumber }.thenBy { it.added }.thenBy { it.title })
            val targetId = continueEpisode(ordered.map(Track::id), state.podcastProgress) ?: return@forEach
            val episode = ordered.firstOrNull { it.id == targetId } ?: return@forEach
            val latestTouch = ordered.mapNotNull { state.podcastProgress[it.id]?.updatedAt }.maxOrNull() ?: 0L
            val show = podcastShowForEpisode(episode, state)
            entries += Triple(show, episode, latestTouch)
        }
        entries.sortedByDescending { it.third }.map { it.first to it.second }
    }
    val hasConnectedSource = state.sourceConnections.any { it.connected }
    LaunchedEffect(hasConnectedSource, state.podcastRecommendations.isEmpty(), state.podcastRecommendedEpisodes.isEmpty()) {
        if (hasConnectedSource && state.podcastRecommendations.isEmpty() && state.podcastRecommendedEpisodes.isEmpty()) {
            model.refreshPodcastRecommendations()
        }
    }
    // Upgrade recommended & continuing episodes to YouTube 16:9 thumbnails in the background.
    val thumbTargets = remember(continuing, state.podcastRecommendedEpisodes) {
        (continuing.map { it.second } + state.podcastRecommendedEpisodes.map { it.track })
            .filter { it.providerId != null && it.sourceId != null }
            .distinctBy(Track::id)
    }
    LaunchedEffect(thumbTargets.map(Track::id)) {
        thumbTargets.groupBy { it.providerId }.forEach { (providerId, episodes) ->
            if (providerId == null) return@forEach
            val thumbs = model.musicSources.podcastThumbnails(providerId, episodes)
            if (thumbs.isNotEmpty()) model.updatePodcastEpisodeArtworks(thumbs)
        }
    }
    val context = LocalContext.current
    var verifiedShows by remember { mutableStateOf(loadVerifiedPodcastShows(context)) }
    LaunchedEffect(state.podcastRecommendations, state.podcastRecommendedEpisodes) {
        val current = verifiedShows.toMutableMap()
        var changed = false
        val validEpisodeShowKeys = state.podcastRecommendedEpisodes
            .filterNot { isLikelyNonPodcastEpisodeMetadata(it.track.isPodcast, it.track.durationMs, it.track.shareUrl, it.track.sourcePayload) }
            .flatMap { listOfNotNull(it.track.showId.takeIf(String::isNotBlank)?.lowercase(), it.track.album.trim().takeIf(String::isNotBlank)?.lowercase()) }
            .toSet()
        for (show in state.podcastRecommendations) {
            if (show.identity in current) continue
            if (isDuplicateOrNonPodcastSection(show.section) || isLikelyNonPodcastShow(show)) {
                current[show.identity] = false
                saveVerifiedPodcastShow(context, show.identity, false)
                changed = true
                continue
            }
            if (show.id.lowercase() in validEpisodeShowKeys || show.title.trim().lowercase() in validEpisodeShowKeys) {
                current[show.identity] = true
                saveVerifiedPodcastShow(context, show.identity, true)
                changed = true
                continue
            }
            val page = runCatching {
                model.musicSources.podcastPage(show.providerId, show.id, 0, 5, cachedOnly = true)
                    ?: model.musicSources.podcastPage(show.providerId, show.id, 0, 5, cachedOnly = false)
            }.getOrNull()
            if (page != null) {
                val realPodcast = isVerifiedRealPodcastShow(page.episodes.map { it.durationMs })
                current[show.identity] = realPodcast
                saveVerifiedPodcastShow(context, show.identity, realPodcast)
                verifiedShows = current.toMap()
                changed = false
            }
        }
        if (changed) verifiedShows = current.toMap()
    }
    val showArtworkById = remember(state.podcastShows, state.podcastRecommendations) {
        (state.podcastShows + state.podcastRecommendations)
            .mapNotNull { s -> s.artwork?.let { s.id to it } }
            .toMap()
    }
    val showArtworkByTitle = remember(state.podcastShows, state.podcastRecommendations) {
        (state.podcastShows + state.podcastRecommendations)
            .mapNotNull { s -> s.artwork?.let { s.title.trim().lowercase() to it } }
            .toMap()
    }
    val recommendationSections = remember(state.podcastRecommendations, state.podcastRecommendedEpisodes, verifiedShows) {
        buildPodcastRecommendationSections(state.podcastRecommendations, state.podcastRecommendedEpisodes, verifiedShows)
    }
    val hasRecommendations = recommendationSections.isNotEmpty()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom)) {
        item {
            Column(Modifier.padding(horizontal = 24.dp)) {
                PageTitle("Podcasts") {
                    DownloadStatusButton(model.musicImports, downloads)
                    UtilityIconButton(settings) { Icon(Icons.Rounded.Settings, "Settings") }
                }
                SourceConnectionCards(state, model)
            }
        }

        if (continuing.isNotEmpty()) {
            item {
                Column(Modifier.animateContentSize()) {
                    Box(Modifier.padding(horizontal = 24.dp)) { SectionHeading("Continue where you left off") }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(continuing, key = { it.second.id }) { (show, episode) ->
                            ContinueEpisodeCard(
                                show = show,
                                episode = episode,
                                progress = state.podcastProgress[episode.id],
                                onPlay = {
                                    model.playPodcast(episode, show.episodes.ifEmpty { listOf(episode) })
                                    openPlayer()
                                },
                                onOpenShow = { open(show) },
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                Modifier.padding(start = 24.dp, end = 16.dp, top = 24.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Your shows", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                IconButton(search) { Icon(Icons.Rounded.Search, "Find podcasts") }
                IconButton(import, enabled = !state.busy) { Icon(Icons.Rounded.Add, "Import podcast") }
            }
        }

        if (shows.isNotEmpty()) {
            if (hasRecommendations) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(shows, key = { it.id }) { show ->
                            PodcastShowGridTile(show, Modifier.width(156.dp)) { open(show) }
                        }
                    }
                }
            } else {
                items(shows.chunked(2), key = { it.first().id }) { row ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        row.forEach { show -> PodcastShowGridTile(show, Modifier.weight(1f)) { open(show) } }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else if (!hasRecommendations) {
            item {
                Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                    EmptyState("Find your next listen", "Follow shows you like in Search or import audio and video episodes.")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(search, shapes = ButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.Search, null); Spacer(Modifier.width(8.dp)); Text("Find podcasts")
                        }
                        FilledTonalIconButton(import) { Icon(Icons.Rounded.Add, "Import podcast") }
                    }
                }
            }
        } else {
            item {
                Surface(
                    onClick = search,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Icon(Icons.Rounded.FavoriteBorder, null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text("No followed shows yet", style = MaterialTheme.typography.titleSmallEmphasized)
                            Text("Tap the heart on any podcast to keep it in Your shows.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        // Spotify-style podcast recommendations (shows and episodes grouped by section).
        recommendationSections.forEach { (sectionTitle, recShows, recEpisodes) ->
            item(key = "sec-header-$sectionTitle") {
                Box(Modifier.padding(horizontal = 24.dp)) { SectionHeading(sectionTitle) }
            }
            if (recShows.isNotEmpty()) {
                item(key = "sec-shows-$sectionTitle") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        items(recShows, key = { "rec-show:${it.identity}" }) { sourceShow ->
                            val show = sourceShow.toPodcastShow()
                            PodcastShowGridTile(show, Modifier.width(160.dp)) { open(show) }
                        }
                    }
                }
            }
            if (recEpisodes.isNotEmpty()) {
                item(key = "sec-episodes-$sectionTitle") {
                    LazyRow(
                        Modifier.padding(top = if (recShows.isNotEmpty()) 16.dp else 0.dp),
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(recEpisodes, key = { "rec-ep:${it.track.id}" }) { entry ->
                            val resolvedTrack = if (entry.track.artworkUrl.isNullOrBlank()) {
                                val fallbackArt = showArtworkById[entry.track.showId]
                                    ?: showArtworkByTitle[entry.track.album.trim().lowercase()]
                                if (fallbackArt != null) entry.track.copy(artworkUrl = fallbackArt) else entry.track
                            } else entry.track
                            RecommendedEpisodeCard(
                                episode = resolvedTrack,
                                progress = state.podcastProgress[entry.track.id],
                                onPlay = {
                                    model.rememberPodcastEpisodes(listOf(resolvedTrack))
                                    model.playPodcast(resolvedTrack)
                                    openPlayer()
                                },
                                onOpenShow = { open(podcastShowForEpisode(resolvedTrack, state)) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContinueEpisodeCard(
    show: PodcastShow,
    episode: Track,
    progress: EpisodeProgress?,
    onPlay: () -> Unit,
    onOpenShow: () -> Unit,
) {
    Surface(
        onClick = onPlay,
        modifier = Modifier.width(304.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column {
            Box {
                Artwork(episode, Modifier.fillMaxWidth().aspectRatio(16f / 9), large = true)
                Surface(
                    Modifier.align(Alignment.BottomStart).padding(12.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    contentColor = Color.White,
                ) {
                    Text(
                        if (progress == null) "Up next · ${episodeDuration(episode.durationMs)}"
                        else "${episodeDuration((episode.durationMs - progress.positionMs).coerceAtLeast(0))} left",
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                FilledIconButton(
                    onClick = onPlay,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(Icons.Rounded.PlayArrow, "Resume ${episode.title}")
                }
            }
            Column(Modifier.padding(16.dp)) {
                Text(
                    show.title,
                    Modifier.clickable(onClick = onOpenShow),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    episode.title,
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(
                    progress = { progress?.fraction ?: 0f },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).clip(CircleShape),
                )
            }
        }
    }
}

@Composable
private fun RecommendedEpisodeCard(
    episode: Track,
    progress: EpisodeProgress?,
    onPlay: () -> Unit,
    onOpenShow: () -> Unit,
) {
    Surface(
        onClick = onPlay,
        modifier = Modifier.width(256.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column {
            Box {
                Artwork(episode, Modifier.fillMaxWidth().aspectRatio(16f / 9), large = true)
                if (episode.durationMs > 0) {
                    Surface(
                        Modifier.align(Alignment.BottomStart).padding(10.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        contentColor = Color.White,
                    ) {
                        Text(episodeDuration(episode.durationMs), Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
                FilledTonalIconButton(
                    onClick = onPlay,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).size(40.dp),
                ) {
                    Icon(Icons.Rounded.PlayArrow, "Play ${episode.title}")
                }
            }
            Column(Modifier.padding(14.dp)) {
                if (episode.album.isNotBlank()) {
                    Text(
                        episode.album,
                        Modifier.clickable(onClick = onOpenShow),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    episode.title,
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.fraction },
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clip(CircleShape),
                    )
                }
            }
        }
    }
}

@Composable
private fun PodcastShowGridTile(show: PodcastShow, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 8.dp, bottomEnd = 8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(bottom = 4.dp),
    ) {
        Artwork(show.artwork, Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.large), large = true)
        Text(
            show.title,
            Modifier.padding(top = 10.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (show.publisher.isNotBlank() && !show.publisher.equals(show.title, ignoreCase = true)) {
            Text(
                show.publisher,
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun PodcastShowScreen(
    show: PodcastShow,
    state: MusicState,
    model: MusicViewModel,
    openPlayer: () -> Unit,
    back: () -> Unit,
) {
    val pageSize = 25
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var resolvedShow by remember(show.id) { mutableStateOf(show) }
    var episodes by remember(show.id) { mutableStateOf(show.episodes) }
    var totalCount by remember(show.id) { mutableIntStateOf(show.source?.total?.takeIf { it > 0 } ?: show.episodes.size) }
    var nextOffset by remember(show.id) { mutableStateOf<Int?>(null) }
    var loadingInitial by remember(show.id) { mutableStateOf(show.source != null && show.episodes.isEmpty()) }
    var refreshing by remember(show.id) { mutableStateOf(false) }
    var loadingMore by remember(show.id) { mutableStateOf(false) }
    var error by remember(show.id) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var properties by remember { mutableStateOf<Track?>(null) }
    var descending by rememberSaveable(show.id) { mutableStateOf(true) }

    val saved = show.id in state.savedPodcastShowIds || (show.source == null && show.episodes.any { it.providerId == null })
    val likeScale = remember(show.id) { Animatable(1f) }
    val animate = motionEnabled()

    fun enrichThumbnails(providerId: String, batch: List<Track>) {
        if (batch.isEmpty()) return
        scope.launch {
            val thumbs = model.musicSources.podcastThumbnails(providerId, batch)
            if (thumbs.isNotEmpty()) {
                episodes = episodes.map { ep -> thumbs[ep.id]?.let { ep.copy(artworkUrl = it) } ?: ep }
                model.updatePodcastEpisodeArtworks(thumbs)
            }
        }
    }

    LaunchedEffect(show.id, retry) {
        val source = show.source ?: return@LaunchedEffect
        error = null
        // Instant cached first page so opening a show never stalls.
        val cached = runCatching { model.musicSources.podcastPage(source.providerId, source.id, 0, pageSize, cachedOnly = true) }.getOrNull()
        if (cached != null) {
            cached.entity?.let { resolvedShow = resolvedShow.copy(source = it, title = it.title.ifBlank { resolvedShow.title }, publisher = it.subtitle.ifBlank { resolvedShow.publisher }) }
            episodes = cached.episodes
            totalCount = cached.total.coerceAtLeast(cached.episodes.size)
            nextOffset = cached.nextOffset
            loadingInitial = false
        } else {
            loadingInitial = true
        }
        refreshing = true
        try {
            val fresh = model.musicSources.podcastPage(source.providerId, source.id, 0, pageSize, cachedOnly = false)
            if (fresh != null) {
                fresh.entity?.let { resolvedShow = resolvedShow.copy(source = it, title = it.title.ifBlank { resolvedShow.title }, publisher = it.subtitle.ifBlank { resolvedShow.publisher }) }
                episodes = fresh.episodes
                totalCount = fresh.total.coerceAtLeast(fresh.episodes.size)
                nextOffset = fresh.nextOffset
                model.rememberPodcastEpisodes(fresh.episodes)
                enrichThumbnails(source.providerId, fresh.episodes)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (episodes.isEmpty()) error = failure.message ?: "Couldn't load episodes"
        } finally {
            loadingInitial = false
            refreshing = false
        }
    }

    fun loadNextPage() {
        val source = resolvedShow.source ?: return
        val offset = nextOffset ?: return
        if (loadingMore || loadingInitial) return
        loadingMore = true
        error = null
        scope.launch {
            try {
                val cached = runCatching { model.musicSources.podcastPage(source.providerId, source.id, offset, pageSize, cachedOnly = true) }.getOrNull()
                val page = cached ?: model.musicSources.podcastPage(source.providerId, source.id, offset, pageSize, cachedOnly = false)
                if (page != null) {
                    val merged = (episodes + page.episodes).distinctBy(Track::id)
                    episodes = merged
                    totalCount = maxOf(totalCount, page.total, merged.size)
                    nextOffset = page.nextOffset
                    model.rememberPodcastEpisodes(page.episodes)
                    enrichThumbnails(source.providerId, page.episodes)
                    if (cached != null) {
                        launch {
                            runCatching { model.musicSources.podcastPage(source.providerId, source.id, offset, pageSize, cachedOnly = false) }
                        }
                    }
                } else {
                    nextOffset = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.message ?: "Couldn't load more episodes"
            } finally {
                loadingMore = false
            }
        }
    }

    val visibleEpisodes = remember(episodes, state.hiddenIds, state.tracks) {
        episodes.filterNot { it.id in state.hiddenIds || state.tracks.any { song -> song.id == it.id } }
    }
    // Spotify returns newest first; local files sort oldest first. Keep oldest-first order for queue auto-advance.
    val queueOrder = remember(visibleEpisodes) {
        visibleEpisodes.sortedWith(compareBy<Track> { it.releaseDate }.thenBy { it.seasonNumber }.thenBy { it.episodeNumber })
    }
    val displayEpisodes = remember(visibleEpisodes, descending) {
        if (descending) visibleEpisodes else visibleEpisodes.reversed()
    }

    BackHandler(onBack = back)
    ContentTheme(state.coverColor, resolvedShow.artwork) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = if (state.current != null) 128.dp else 40.dp),
                ) {
                    item(key = "show-topbar") {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            UtilityIconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                            Spacer(Modifier.weight(1f))
                            if (resolvedShow.source != null) {
                                FilledTonalButton(
                                    onClick = {
                                        model.toggleSavePodcastShow(resolvedShow.id, resolvedShow.source)
                                        if (animate) scope.launch {
                                            likeScale.snapTo(0.86f)
                                            likeScale.animateTo(1f, spring(0.55f, 800f))
                                        }
                                    },
                                    modifier = Modifier.scale(likeScale.value),
                                    shapes = ButtonDefaults.shapes(),
                                    colors = if (saved) ButtonDefaults.filledTonalButtonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    ) else ButtonDefaults.filledTonalButtonColors(),
                                ) {
                                    Icon(
                                        if (saved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        null,
                                        Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (saved) "Following" else "Follow")
                                }
                            }
                        }
                        if (refreshing && !loadingInitial) {
                            LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp))
                        }
                    }

                    item(key = "show-hero") {
                        Column(Modifier.padding(horizontal = 24.dp)) {
                            Artwork(
                                resolvedShow.artwork,
                                Modifier.widthIn(max = 264.dp).fillMaxWidth().aspectRatio(1f)
                                    .align(Alignment.CenterHorizontally).clip(RoundedCornerShape(32.dp)),
                                large = true,
                            )
                            Text(
                                resolvedShow.title,
                                Modifier.padding(top = 24.dp),
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            if (resolvedShow.publisher.isNotBlank()) {
                                Text(
                                    resolvedShow.publisher,
                                    Modifier.padding(top = 6.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val description = resolvedShow.source?.let {
                                runCatching { org.json.JSONObject(it.payload).optString("description") }.getOrNull()
                            }?.takeIf { it.isNotBlank() } ?: episodes.firstOrNull()?.description.orEmpty()
                            if (description.isNotBlank()) {
                                Text(
                                    description,
                                    Modifier.padding(top = 12.dp),
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (visibleEpisodes.isNotEmpty()) {
                                val resume = continueEpisode(queueOrder.map { it.id }, state.podcastProgress)
                                    ?.let { id -> queueOrder.firstOrNull { it.id == id } }
                                val target = resume ?: visibleEpisodes.first()
                                Button(
                                    onClick = { model.playPodcast(target, queueOrder); openPlayer() },
                                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min = 56.dp),
                                    shapes = ButtonDefaults.shapes(),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (resume != null) "Continue listening" else "Play latest episode")
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${maxOf(totalCount, visibleEpisodes.size)} episodes",
                                    Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                TextButton({ descending = !descending }) {
                                    Text(if (descending) "Newest first" else "Oldest first")
                                }
                            }
                        }
                    }

                    if (loadingInitial) {
                        item(key = "show-loading") {
                            Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                                LoadingIndicator(Modifier.size(48.dp))
                            }
                        }
                    }

                    error?.let { message ->
                        item(key = "show-error") {
                            Surface(
                                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ) {
                                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(message, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    TextButton({ if (episodes.isEmpty()) retry++ else loadNextPage() }) { Text("Retry") }
                                }
                            }
                        }
                    }

                    items(displayEpisodes, key = { it.id }) { episode ->
                        PodcastEpisodeCard(
                            episode = episode,
                            state = state,
                            play = { model.playPodcast(episode, queueOrder); openPlayer() },
                            properties = { properties = episode },
                            download = { model.musicSources.download(listOf(episode)) },
                            playNext = { model.playNext(episode) },
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                        )
                    }

                    if (nextOffset != null && !loadingInitial) {
                        item(key = "load-more-$nextOffset") {
                            LaunchedEffect(nextOffset) {
                                if (error == null) loadNextPage()
                            }
                            Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                                if (loadingMore) LoadingIndicator(Modifier.size(40.dp))
                                else FilledTonalButton({ loadNextPage() }, shapes = ButtonDefaults.shapes()) {
                                    Text("Load more episodes")
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    state.current != null,
                    modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 520.dp),
                    enter = slideInVertically(spring(0.8f, 200f)) { it } + fadeIn(spring(1f, 800f)),
                    exit = slideOutVertically(spring(0.8f, 200f)) { it } + fadeOut(spring(1f, 800f)),
                ) {
                    Box(Modifier.padding(16.dp)) { MiniPlayer(state, model, openPlayer) }
                }
            }
        }
        properties?.let { TrackPropertiesSheet(it, state, model, dismiss = { properties = null }) }
    }
}

@Composable
internal fun PodcastEpisodeCard(
    episode: Track,
    state: MusicState,
    play: () -> Unit,
    properties: () -> Unit,
    download: () -> Unit,
    modifier: Modifier = Modifier,
    playNext: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            Box(Modifier.fillMaxWidth().clickable(onClick = play)) {
                Artwork(episode, Modifier.fillMaxWidth().aspectRatio(16f / 9), large = true)
                if (episode.durationMs > 0) {
                    Surface(
                        Modifier.align(Alignment.BottomStart).padding(12.dp),
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = .75f),
                        contentColor = Color.White,
                    ) {
                        Text(episodeDuration(episode.durationMs), Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            Column(Modifier.padding(16.dp)) {
                if (episode.releaseDate.isNotBlank()) {
                    Text(episode.releaseDate, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    episode.title,
                    Modifier.padding(top = 4.dp).clickable(onClick = play),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (episode.description.isNotBlank()) {
                    Text(
                        episode.description,
                        Modifier.padding(top = 6.dp),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val progress = state.podcastProgress[episode.id]
                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress.fraction },
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp).clip(CircleShape),
                    )
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(play, shapes = ButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Spacer(Modifier.width(8.dp))
                        Text(when { progress?.completed == true -> "Play again"; progress != null -> "Resume"; else -> "Play" })
                    }
                    Spacer(Modifier.weight(1f))
                    if (episode.providerId != null) {
                        IconButton(download, enabled = !episode.offline) {
                            Icon(
                                if (episode.offline) Icons.Rounded.Check else Icons.Rounded.Download,
                                if (episode.offline) "Downloaded" else "Download episode",
                            )
                        }
                    }
                    Box {
                        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Episode options") }
                        DropdownMenu(menu, { menu = false }, shape = KlangMenuShape,
                            containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                            if (playNext != null) {
                                DropdownMenuItem(
                                    text = { Text("Play next") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                                    onClick = { menu = false; playNext() },
                                )
                            }
                            episode.shareUrl?.let { url ->
                                DropdownMenuItem(
                                    text = { Text("Copy ${episode.sourceLabel} link") },
                                    leadingIcon = { Icon(painterResource(R.drawable.link), null) },
                                    onClick = { menu = false; copyMusicLink(context, episode.sourceLabel, url) },
                                )
                            }
                            if (episode.providerId != null) {
                                DropdownMenuItem(
                                    text = { Text(if (episode.offline) "Available offline" else "Download") },
                                    enabled = !episode.offline,
                                    leadingIcon = { Icon(if (episode.offline) Icons.Rounded.Check else Icons.Rounded.Download, null) },
                                    onClick = { menu = false; download() },
                                )
                            }
                            HorizontalDivider(Modifier.padding(vertical = 4.dp))
                            DropdownMenuItem(
                                text = { Text("Properties") },
                                leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                onClick = { menu = false; properties() },
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun episodeDuration(milliseconds: Long): String {
    val minutes = milliseconds.coerceAtLeast(0) / 60_000
    return if (minutes >= 60) "${minutes / 60} hr ${minutes % 60} min" else "$minutes min"
}

private const val MinRecommendedPodcastDurationMs = 20 * 60_000L

private val DuplicateYourShowsSectionTitles = setOf(
    "your shows",
    "your podcasts",
    "saved shows",
    "followed shows",
    "deine shows",
    "deine podcasts",
)

private val NonPodcastSectionKeywords = listOf(
    "video",
    "clip",
    "short",
    "audiobook",
    "hörbuch",
    "trailer",
    "highlight",
    "youtube",
    "watch",
)

internal fun buildPodcastRecommendationSections(
    shows: List<SourceCollection>,
    episodes: List<PodcastHomeEpisode>,
    verifiedShows: Map<String, Boolean>? = null,
): List<Triple<String, List<SourceCollection>, List<PodcastHomeEpisode>>> {
    val rejectedShowIds = mutableSetOf<String>()
    val rejectedShowTitles = mutableSetOf<String>()
    val acceptedEpisodes = mutableListOf<PodcastHomeEpisode>()

    episodes.forEach { entry ->
        if (isDuplicateOrNonPodcastSection(entry.section)) return@forEach
        if (isLikelyNonPodcastEpisode(entry.track)) {
            entry.track.showId.takeIf { it.isNotBlank() }?.let { rejectedShowIds += it.lowercase() }
            entry.track.album.trim().takeIf { it.isNotBlank() }?.let { rejectedShowTitles += it.lowercase() }
            return@forEach
        }
        acceptedEpisodes += entry
    }

    val acceptedShows = shows.filter { show ->
        if (isDuplicateOrNonPodcastSection(show.section)) return@filter false
        if (show.id.lowercase() in rejectedShowIds || show.identity.lowercase() in rejectedShowIds) return@filter false
        if (show.title.trim().lowercase() in rejectedShowTitles) return@filter false
        if (isLikelyNonPodcastShow(show)) return@filter false
        if (verifiedShows != null && verifiedShows[show.identity] != true) return@filter false
        true
    }

    val sectionOrder = linkedMapOf<String, Pair<MutableList<SourceCollection>, MutableList<PodcastHomeEpisode>>>()
    acceptedShows.forEach { show ->
        val title = show.section.ifBlank { "Recommended shows" }
        sectionOrder.getOrPut(title) { mutableListOf<SourceCollection>() to mutableListOf() }.first += show
    }
    acceptedEpisodes.forEach { ep ->
        val title = ep.section.ifBlank { "Recommended episodes" }
        sectionOrder.getOrPut(title) { mutableListOf<SourceCollection>() to mutableListOf() }.second += ep
    }
    return sectionOrder.entries.mapNotNull { (title, pair) ->
        val uniqueShows = pair.first.distinctBy { it.identity }
        val uniqueEpisodes = pair.second.distinctBy { it.track.id }
        if (uniqueShows.isEmpty() && uniqueEpisodes.isEmpty()) null
        else Triple(title, uniqueShows, uniqueEpisodes)
    }
}

internal fun isDuplicateOrNonPodcastSection(section: String): Boolean {
    val normalized = section.trim().lowercase()
    if (normalized in DuplicateYourShowsSectionTitles) return true
    return NonPodcastSectionKeywords.any { keyword -> normalized.contains(keyword) }
}

internal fun isLikelyNonPodcastEpisodeMetadata(
    isPodcast: Boolean,
    durationMs: Long,
    shareUrl: String? = null,
    sourcePayload: String? = null,
): Boolean {
    if (!isPodcast) return true
    if (durationMs in 1 until MinRecommendedPodcastDurationMs) return true
    val urlLower = shareUrl.orEmpty().lowercase()
    if (urlLower.contains("youtube.com") || urlLower.contains("youtu.be")) return true
    val payload = sourcePayload?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }
    if (payload != null) {
        val url = payload.optString("url").lowercase()
        if (url.contains("youtube.com") || url.contains("youtu.be")) return true
        val mediaType = payload.optString("mediaType").uppercase()
        if (mediaType == "VIDEO") return true
        val epType = payload.optString("episodeType").ifBlank { payload.optString("type") }.uppercase()
        if (epType in setOf("TRAILER", "CLIP", "VIDEO_CLIP", "SHORT")) return true
        if (payload.optBoolean("isShort") || payload.optBoolean("isPodcastShort")) return true
    }
    return false
}

private fun isLikelyNonPodcastEpisode(track: Track): Boolean =
    isLikelyNonPodcastEpisodeMetadata(track.isPodcast, track.durationMs, track.shareUrl, track.sourcePayload)

internal fun isLikelyNonPodcastShow(show: SourceCollection): Boolean {
    if (show.kind != "show") return true
    val payload = runCatching { org.json.JSONObject(show.payload) }.getOrNull()
    val url = payload?.optString("url").orEmpty().lowercase()
    if (url.contains("youtube.com") || url.contains("youtu.be")) return true
    val mediaType = payload?.optString("mediaType").orEmpty().uppercase()
    if (mediaType == "VIDEO") return true
    val podcastType = payload?.optString("podcastType").orEmpty()
        .ifBlank { payload?.optString("type").orEmpty() }.uppercase()
    if (podcastType in setOf("VIDEO", "CREATOR_VIDEO", "AUDIOBOOK", "COURSE", "CLIP")) return true
    val description = payload?.optString("description").orEmpty().lowercase()
    val titleLower = show.title.lowercase()
    val subtitleLower = show.subtitle.lowercase()
    val mentionsPodcast = titleLower.contains("podcast") || description.contains("podcast") || subtitleLower.contains("podcast")
    if (!mentionsPodcast) {
        val creatorHints = listOf("youtube.com", "youtu.be", "youtube-kanal", "youtube channel", "twitch.tv", "tiktok", "clips", "shorts")
        if (creatorHints.any { description.contains(it) || subtitleLower.contains(it) }) return true
    }
    return false
}

/**
 * Verifies whether a recommended show is an actual podcast (median episode length >= 20 min)
 * rather than a cross-posted YouTube/Twitch creator video channel.
 */
internal fun isVerifiedRealPodcastShow(episodeDurationsMs: List<Long>): Boolean {
    val valid = episodeDurationsMs.filter { it > 0L }.sorted()
    if (valid.isEmpty()) return false
    val median = valid[valid.size / 2]
    return median >= MinRecommendedPodcastDurationMs
}

private fun loadVerifiedPodcastShows(context: android.content.Context): Map<String, Boolean> {
    val prefs = context.getSharedPreferences("podcast_show_filter", android.content.Context.MODE_PRIVATE)
    return prefs.all.mapNotNull { (key, value) -> (value as? Boolean)?.let { key to it } }.toMap()
}

private fun saveVerifiedPodcastShow(context: android.content.Context, identity: String, isPodcast: Boolean) {
    context.getSharedPreferences("podcast_show_filter", android.content.Context.MODE_PRIVATE)
        .edit().putBoolean(identity, isPodcast).apply()
}
