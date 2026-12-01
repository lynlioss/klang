package app.lynli.klang.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.lynli.klang.MusicViewModel
import app.lynli.klang.data.Track
import app.lynli.klang.plugins.PreparationTarget
import app.lynli.klang.plugins.SourceCollection
import app.lynli.klang.plugins.SourceStreams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun PrepareTrackStreams(group: PreparationTarget, tracks: List<Track>, visible: Boolean) {
    val context = LocalContext.current
    val streams = remember(context) { SourceStreams.get(context) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val ids = remember(visible, tracks, lifecycle) {
        if (visible && lifecycle.isAtLeast(Lifecycle.State.STARTED)) {
            tracks.take(3).filter { it.providerId != null && !it.offline }.map(Track::id)
        } else emptyList()
    }
    LaunchedEffect(streams, group, ids) { streams.prepare(group, ids) }
    DisposableEffect(streams, group) {
        onDispose { streams.prepare(group, emptyList()) }
    }
}

@Composable
internal fun PrepareSpotifyRecommendations(entries: List<SourceCollection>, model: MusicViewModel) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    if (!lifecycle.isAtLeast(Lifecycle.State.STARTED)) return
    val weekly = entries.firstOrNull { it.kind == "playlist" && it.providerId == "spotify" &&
        (it.title.equals("Discover Weekly", true) || it.title.equals("Dein Mix der Woche", true) || it.title.equals("Mix der Woche", true)) }
    val radar = entries.firstOrNull { it.kind == "playlist" && it.providerId == "spotify" &&
        it.title.equals("Release Radar", true) }
    PrepareSpotifyRecommendation(PreparationTarget.DISCOVER_WEEKLY, weekly, model)
    PrepareSpotifyRecommendation(PreparationTarget.RELEASE_RADAR, radar, model)
}

@Composable
private fun PrepareSpotifyRecommendation(group: PreparationTarget, collection: SourceCollection?, model: MusicViewModel) {
    var tracks by remember(collection?.identity) { mutableStateOf<List<Track>>(emptyList()) }
    LaunchedEffect(collection?.identity) {
        if (collection != null) try {
            tracks = withTimeoutOrNull(12_000) { model.musicSources.collectionHead(collection) }.orEmpty()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { /* Playback still resolves on a tap. */ }
    }
    PrepareTrackStreams(group, tracks, visible = collection != null)
}
