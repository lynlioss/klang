@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package app.lynli.klang.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.lynli.klang.MusicViewModel
import app.lynli.klang.data.*

@Composable
internal fun MetadataEditor(track: Track, model: MusicViewModel, dismiss: () -> Unit) {
    var initial by remember(track.id) { mutableStateOf<EditableMetadata?>(null) }
    LaunchedEffect(track.id) { initial = model.editableMetadata(track) }
    val metadata = initial
    if (metadata == null) {
        ModalBottomSheet(onDismissRequest = dismiss) {
            Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    } else MetadataEditorForm(track, model, metadata, dismiss)
}

@Composable
private fun MetadataEditorForm(track: Track, model: MusicViewModel, initial: EditableMetadata, dismiss: () -> Unit) {
    var title by rememberSaveable(track.id) { mutableStateOf(initial.title) }
    var artist by rememberSaveable(track.id) { mutableStateOf(initial.artist) }
    var album by rememberSaveable(track.id) { mutableStateOf(initial.album) }
    var albumArtist by rememberSaveable(track.id) { mutableStateOf(initial.albumArtist) }
    var genre by rememberSaveable(track.id) { mutableStateOf(initial.genre) }
    var composer by rememberSaveable(track.id) { mutableStateOf(initial.composer) }
    var date by rememberSaveable(track.id) { mutableStateOf(initial.releaseDate) }
    var number by rememberSaveable(track.id) { mutableStateOf(initial.trackNumber.takeIf { it > 0 }?.toString().orEmpty()) }
    var disc by rememberSaveable(track.id) { mutableStateOf(initial.discNumber.takeIf { it > 0 }?.toString().orEmpty()) }
    var description by rememberSaveable(track.id) { mutableStateOf(initial.description) }
    var artwork by rememberSaveable(track.id) { mutableStateOf(initial.artwork.orEmpty()) }
    var podcast by rememberSaveable(track.id) { mutableStateOf(initial.kind == MediaKind.PODCAST) }
    var show by rememberSaveable(track.id) { mutableStateOf(initial.showId) }
    var episode by rememberSaveable(track.id) { mutableStateOf(initial.episodeNumber.takeIf { it > 0 }?.toString().orEmpty()) }
    var season by rememberSaveable(track.id) { mutableStateOf(initial.seasonNumber.takeIf { it > 0 }?.toString().orEmpty()) }
    var explicit by rememberSaveable(track.id) { mutableStateOf(initial.explicit) }
    val scope = rememberCoroutineScope()
    var artworkError by remember { mutableStateOf<String?>(null) }
    val artworkPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try { artwork = model.importMetadataArtwork(uri); artworkError = null }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { artworkError = error.message ?: "Couldn't read artwork" }
        }
    }
    var discard by remember { mutableStateOf(false) }
    fun value() = EditableMetadata(title, artist, album, albumArtist, genre, composer, date,
        number.toIntOrNull() ?: 0, disc.toIntOrNull() ?: 0, description, artwork.takeIf { it.isNotBlank() },
        if (podcast) MediaKind.PODCAST else MediaKind.SONG, show, season.toIntOrNull() ?: 0, episode.toIntOrNull() ?: 0, explicit)
    val close = { if (value() != initial) discard = true else dismiss() }
    val validArt = artwork.startsWith("file:") || artwork.isBlank() || runCatching { java.net.URI(artwork).let { it.scheme == "https" && !it.host.isNullOrBlank() && it.userInfo == null } }.getOrDefault(false)
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = KlangSheetShape, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Edit metadata", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                IconButton(close) { Icon(Icons.Rounded.Close, "Close metadata editor") }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("Song", "Podcast").forEachIndexed { index, label ->
                        SegmentedButton(selected = podcast == (index == 1), onClick = { podcast = index == 1 },
                            shape = SegmentedButtonDefaults.itemShape(index, 2)) { Text(label) }
                    }
                }
                MetadataField("Title", title, { title = it }, error = title.isBlank())
                MetadataField(if (podcast) "Publisher / host" else "Artist", artist, { artist = it })
                MetadataField(if (podcast) "Show" else "Album", album, { album = it })
                MetadataField("Album artist", albumArtist, { albumArtist = it })
                MetadataField("Genre", genre, { genre = it })
                MetadataField("Composer", composer, { composer = it })
                MetadataField("Release date", date, { date = it })
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    MetadataField("Track", number, { number = it }, Modifier.weight(1f), numeric = true)
                    MetadataField("Disc", disc, { disc = it }, Modifier.weight(1f), numeric = true)
                }
                if (podcast) {
                    MetadataField("Show ID", show, { show = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MetadataField("Season", season, { season = it }, Modifier.weight(1f), numeric = true)
                        MetadataField("Episode", episode, { episode = it }, Modifier.weight(1f), numeric = true)
                    }
                }
                OutlinedTextField(description, { description = it.take(20_000) }, Modifier.fillMaxWidth(), label = { Text("Description") }, minLines = 3, maxLines = 8)
                MetadataField("Artwork", artwork, { artwork = it }, error = !validArt)
                TextButton({ artworkPicker.launch(arrayOf("image/*")) }) { Text("Choose artwork") }
                artworkError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Explicit content", Modifier.weight(1f)); Switch(explicit, { explicit = it })
                }
            }
            Button({ model.saveMetadata(track, value()); dismiss() }, enabled = title.isNotBlank() && validArt,
                modifier = Modifier.fillMaxWidth().padding(24.dp).heightIn(min = 56.dp), shapes = ButtonDefaults.shapes()) { Text("Save") }
        }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("Discard changes?") },
        confirmButton = { TextButton(dismiss) { Text("Discard") } }, dismissButton = { TextButton({ discard = false }) { Text("Keep editing") } })
}

@Composable
private fun MetadataField(label: String, value: String, change: (String) -> Unit, modifier: Modifier = Modifier,
    numeric: Boolean = false, error: Boolean = false) {
    OutlinedTextField(value, { change(if (numeric) it.filter(Char::isDigit).take(6) else it.take(1000)) },
        modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, isError = error,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text))
}
