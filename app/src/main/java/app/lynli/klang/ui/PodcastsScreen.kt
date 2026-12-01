@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.lynli.klang.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.lynli.klang.MusicState
import app.lynli.klang.MusicViewModel
import app.lynli.klang.data.*
import app.lynli.klang.plugins.SourceCollection
import kotlinx.coroutines.CancellationException

internal data class PodcastShow(val id: String, val title: String, val publisher: String, val artwork: Track,
    val episodes: List<Track> = emptyList(), val source: SourceCollection? = null)

internal fun podcastShows(tracks: List<Track>, sources: List<SourceCollection> = emptyList()): List<PodcastShow> {
    val local = tracks.filter { it.isPodcast }.groupBy { it.podcastShowKey }.map { (id, episodes) ->
        val first = episodes.first()
        val ordered = episodes.sortedWith(compareBy<Track> { it.releaseDate }.thenBy { it.seasonNumber }
            .thenBy { it.episodeNumber }.thenBy { it.added }.thenBy { it.title })
        val source = sources.find { it.id == id }
        PodcastShow(source?.identity ?: id, source?.title ?: first.album.takeUnless { it.isBlank() || it == "Unknown album" } ?: first.artist,
            first.artist, first, ordered, source)
    }
    val remote = sources.filter { source -> local.none { it.source?.identity == source.identity } }.map { source ->
        PodcastShow(source.identity, source.title, source.subtitle,
            Track(Uri.parse(source.identity), source.title, source.subtitle, source.title, 0,
                artworkUrl = source.artwork, kind = MediaKind.PODCAST, showId = source.id), source = source)
    }
    return local + remote
}

@Composable
internal fun PodcastsScreen(state: MusicState, model: MusicViewModel, settings: () -> Unit, addFiles: () -> Unit,
    search: () -> Unit, open: (PodcastShow) -> Unit, bottom: Dp, downloads: () -> Unit) {
    val shows = remember(state.podcasts, state.podcastShows) { podcastShows(state.podcasts, state.podcastShows) }
    val continuing = remember(shows, state.podcastProgress) {
        shows.mapNotNull { show -> continueEpisode(show.episodes.map { it.id }, state.podcastProgress)
            ?.let { id -> show to show.episodes.first { it.id == id } } }
            .sortedByDescending { (_, episode) -> state.podcastProgress[episode.id]?.updatedAt ?: 0 }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom)) {
        item { Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { PageTitle("Podcasts") }
            UtilityIconButton(downloads) { Icon(Icons.Rounded.Download, "Downloads") }
            UtilityIconButton(settings) { Icon(Icons.Rounded.Settings, "Podcast settings") }
        } }
        if (continuing.isNotEmpty()) item {
            Column(Modifier.animateContentSize()) {
                Box(Modifier.padding(horizontal = 24.dp)) { SectionHeading("Continue listening") }
                LazyRow(contentPadding = PaddingValues(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(continuing, key = { it.first.id }) { (show, episode) ->
                        Surface(onClick = { model.playPodcast(episode, show.episodes) },
                            modifier = Modifier.width(300.dp), shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.secondaryContainer) {
                            Column {
                                Box { Artwork(episode, Modifier.fillMaxWidth().aspectRatio(16f / 9))
                                    FilledIconButton({ model.playPodcast(episode, show.episodes) }, Modifier.align(Alignment.BottomEnd).padding(12.dp)) {
                                        Icon(Icons.Rounded.PlayArrow, "Resume ${episode.title}")
                                    }
                                }
                                Column(Modifier.padding(16.dp)) {
                                    Text(show.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(episode.title, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    val progress = state.podcastProgress[episode.id]
                                    LinearProgressIndicator(progress = { progress?.fraction ?: 0f }, Modifier.fillMaxWidth().padding(top = 16.dp))
                                    Text(if (progress == null) "Next episode · ${episodeDuration(episode.durationMs)}"
                                        else "${episodeDuration((episode.durationMs - progress.positionMs).coerceAtLeast(0))} left",
                                        Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Row(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Your shows", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            IconButton(search) { Icon(Icons.Rounded.Search, "Find podcasts") }
            IconButton(addFiles, enabled = !state.busy) { Icon(Icons.Rounded.Add, "Add podcast files") }
        } }
        items(shows.chunked(2), key = { it.first().id }) { row ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                row.forEach { show -> Column(Modifier.weight(1f).clip(MaterialTheme.shapes.large).clickable { open(show) }) {
                    Artwork(show.artwork, Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.large))
                    Text(show.title, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(show.publisher, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (shows.isEmpty()) item { Column(Modifier.padding(24.dp)) {
            EmptyState("Find your next listen", "Add episodes from your device or find a show in Search.")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(search) { Icon(Icons.Rounded.Search, null); Spacer(Modifier.width(8.dp)); Text("Find podcasts") }
                FilledTonalIconButton(addFiles) { Icon(Icons.Rounded.Add, "Add podcast files") }
            }
        } }
    }
}

@Composable
internal fun PodcastShowScreen(show: PodcastShow, state: MusicState, model: MusicViewModel, openPlayer: () -> Unit, back: () -> Unit) {
    var episodes by remember(show.id) { mutableStateOf(show.episodes) }
    var loading by remember(show.id) { mutableStateOf(show.source != null) }
    var error by remember(show.id) { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var properties by remember { mutableStateOf<Track?>(null) }
    var descending by rememberSaveable(show.id) { mutableStateOf(true) }
    LaunchedEffect(show.id, retry) {
        val source = show.source ?: return@LaunchedEffect
        loading = true; error = null
        try {
            episodes = model.musicSources.collection(source.providerId, source.id).filter { it.isPodcast }
                .sortedWith(compareBy<Track> { it.releaseDate }.thenBy { it.seasonNumber }.thenBy { it.episodeNumber })
            model.rememberPodcastEpisodes(episodes)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (failure: Exception) { error = failure.message ?: "Couldn't load episodes" }
        finally { loading = false }
    }
    val visibleEpisodes = episodes.filterNot { it.id in state.hiddenIds || state.tracks.any { song -> song.id == it.id } }
    BackHandler(onBack = back)
    ContentTheme(state.coverColor, show.artwork) {
        Surface(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 120.dp)) {
                item { Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    UtilityIconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                    Spacer(Modifier.weight(1f))
                    if (show.source != null) IconButton({ model.musicSources.download(episodes, show.title, collection = true) },
                        enabled = episodes.isNotEmpty()) { Icon(Icons.Rounded.Download, "Download all episodes") }
                } }
                item { Column(Modifier.padding(horizontal = 24.dp)) {
                    Artwork(show.artwork, Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1f)
                        .align(Alignment.CenterHorizontally).clip(MaterialTheme.shapes.extraLarge))
                    Text(show.title, Modifier.padding(top = 24.dp), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    Text(show.publisher, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val description = show.source?.let { org.json.JSONObject(it.payload).optString("description") }
                        ?: episodes.firstOrNull()?.description.orEmpty()
                    if (description.isNotBlank()) Text(description, Modifier.padding(top = 12.dp), maxLines = 5,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    if (visibleEpisodes.isNotEmpty()) {
                        val resume = continueEpisode(visibleEpisodes.map { it.id }, state.podcastProgress)?.let { id -> visibleEpisodes.first { it.id == id } }
                        Button({ model.playPodcast(resume ?: visibleEpisodes.first(), visibleEpisodes); openPlayer() },
                            modifier = Modifier.fillMaxWidth().padding(top = 24.dp).heightIn(min = 56.dp), shapes = ButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text(if (resume != null) "Continue listening" else "Start listening")
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${visibleEpisodes.size} episodes", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        TextButton({ descending = !descending }) { Text(if (descending) "Newest first" else "Oldest first") }
                    }
                } }
                if (loading) item { Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                error?.let { message -> item { Column(Modifier.padding(24.dp)) {
                    Text(message, color = MaterialTheme.colorScheme.error)
                    TextButton({ retry++ }) { Text("Retry") }
                } } }
                items(if (descending) visibleEpisodes.reversed() else visibleEpisodes, key = { it.id }) { episode ->
                    PodcastEpisodeCard(episode, state, { model.playPodcast(episode, visibleEpisodes); openPlayer() },
                        { properties = episode }, { model.musicSources.download(listOf(episode)) }, Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                }
            }
        }
        properties?.let { TrackPropertiesSheet(it, state, model, dismiss = { properties = null }) }
    }
}

@Composable
internal fun PodcastEpisodeCard(episode: Track, state: MusicState, play: () -> Unit, properties: () -> Unit,
    download: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            Box(Modifier.fillMaxWidth().clickable(onClick = play)) {
                Artwork(episode, Modifier.fillMaxWidth().aspectRatio(16f / 9))
                Surface(Modifier.align(Alignment.BottomStart).padding(12.dp), shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = .75f), contentColor = androidx.compose.ui.graphics.Color.White) {
                    Text(episodeDuration(episode.durationMs), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
            Column(Modifier.padding(16.dp)) {
                if (episode.releaseDate.isNotBlank()) Text(episode.releaseDate, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(episode.title, Modifier.padding(top = 4.dp).clickable(onClick = play), style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (episode.description.isNotBlank()) Text(episode.description, Modifier.padding(top = 8.dp), maxLines = 3,
                    overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val progress = state.podcastProgress[episode.id]
                if (progress != null) LinearProgressIndicator(progress = { progress.fraction }, Modifier.fillMaxWidth().padding(top = 16.dp))
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalButton(play) { Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(8.dp))
                        Text(when { progress?.completed == true -> "Play again"; progress != null -> "Resume"; else -> "Play" }) }
                    Spacer(Modifier.weight(1f))
                    if (episode.providerId != null) IconButton(download, enabled = !episode.offline) {
                        Icon(if (episode.offline) Icons.Rounded.Check else Icons.Rounded.Download, if (episode.offline) "Downloaded" else "Download episode") }
                    IconButton(properties) { Icon(Icons.Rounded.MoreVert, "Episode properties") }
                }
            }
        }
    }
}

internal fun episodeDuration(milliseconds: Long): String {
    val minutes = milliseconds.coerceAtLeast(0) / 60_000
    return if (minutes >= 60) "${minutes / 60} hr ${minutes % 60} min" else "$minutes min"
}
