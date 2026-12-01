@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.lynli.klang.ui

import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.util.Rational
import android.view.LayoutInflater
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import kotlin.math.roundToInt
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.media3.ui.PlayerView
import app.lynli.klang.MainActivity
import app.lynli.klang.MusicState
import app.lynli.klang.MusicViewModel
import app.lynli.klang.R
import kotlinx.coroutines.delay

@Composable
internal fun PodcastPlayer(state: MusicState, model: MusicViewModel, close: () -> Unit) {
    val episode = state.current ?: return
    val activity = LocalActivity.current as? MainActivity
    val video = episode.video && (!state.mediaReady || state.videoAvailable)
    var videoBounds by remember { mutableStateOf<android.graphics.Rect?>(null) }
    val pip = activity?.inPictureInPicture == true
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var movieMode by rememberSaveable { mutableStateOf(true) }
    var properties by remember { mutableStateOf(false) }
    var timer by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(model.playbackPlayer?.playbackParameters?.speed ?: 1f) }
    var videoView by remember { mutableStateOf<PlayerView?>(null) }
    val base = MaterialTheme.colorScheme.surface
    var frameColor by remember { mutableStateOf(base) }
    val ambient by animateColorAsState(if (movieMode && video) frameColor else base,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(), label = "Video ambient color")
    BackHandler(fullscreen) { fullscreen = false }
    DisposableEffect(fullscreen, pip) {
        val previous = activity?.requestedOrientation
        val insets = activity?.let { WindowCompat.getInsetsController(it.window, it.window.decorView) }
        if (fullscreen && !pip) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            insets?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (previous != null) activity.requestedOrientation = previous
            insets?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
    DisposableEffect(episode.id, video) {
        onDispose { activity?.setPictureInPictureParams(PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()) }
    }
    SideEffect {
        if (video) activity?.setPictureInPictureParams(PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9)).setAutoEnterEnabled(state.playing).apply { videoBounds?.let { setSourceRectHint(it) } }.build())
    }
    LaunchedEffect(videoView, movieMode, state.playing, pip) {
        if (!movieMode || !state.playing || pip) return@LaunchedEffect
        while (true) {
            val texture = videoView?.videoSurfaceView as? TextureView
            val bitmap = runCatching { texture?.getBitmap(8, 8) }.getOrNull()
            if (bitmap != null) {
                var red = 0; var green = 0; var blue = 0
                for (x in 0..7) for (y in 0..7) {
                    val pixel = bitmap.getPixel(x, y)
                    red += AndroidColor.red(pixel); green += AndroidColor.green(pixel); blue += AndroidColor.blue(pixel)
                }
                frameColor = Color(red / 64, green / 64, blue / 64)
                bitmap.recycle()
            }
            delay(1_000)
        }
    }
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(ambient.copy(alpha = .55f), base)))
        .then(if (fullscreen || pip) Modifier else Modifier.statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()))) {
        if (!fullscreen && !pip) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            UtilityIconButton(close) { Icon(Icons.Rounded.KeyboardArrowDown, "Close player") }
            Text(episode.album, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1, style = MaterialTheme.typography.titleMedium)
            IconButton({ properties = true }) { Icon(Icons.Rounded.MoreVert, "Episode properties") }
        }
        if (video) {
            Box(if (fullscreen || pip) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(16f / 9)) {
                AndroidView(factory = { context ->
                    (LayoutInflater.from(context).inflate(R.layout.podcast_video, null) as PlayerView).apply {
                        player = model.playbackPlayer
                        setShowNextButton(false); setShowPreviousButton(false)
                        setShowSubtitleButton(true)
                        keepScreenOn = state.playing
                        videoView = this
                    }
                }, update = { view ->
                    if (view.player !== model.playbackPlayer) view.player = model.playbackPlayer
                    view.useController = !pip
                    view.keepScreenOn = state.playing
                }, onRelease = { view -> view.player = null; videoView = null }, modifier = Modifier.fillMaxSize().onGloballyPositioned { coordinates ->
                    val bounds = coordinates.boundsInWindow()
                    videoBounds = android.graphics.Rect(bounds.left.roundToInt(), bounds.top.roundToInt(), bounds.right.roundToInt(), bounds.bottom.roundToInt())
                })
                if (!pip) Row(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                    VideoIcon(R.drawable.movie_mode, "Cinema mode", { movieMode = !movieMode })
                    VideoIcon(R.drawable.picture_in_picture, "Picture in picture", {
                        activity?.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
                    })
                    VideoIcon(R.drawable.fullscreen, if (fullscreen) "Exit fullscreen" else "Fullscreen", { fullscreen = !fullscreen })
                }
            }
        } else Artwork(episode, Modifier.padding(horizontal = 32.dp, vertical = 24.dp).widthIn(max = 440.dp)
            .fillMaxWidth().aspectRatio(1f).align(Alignment.CenterHorizontally).clip(MaterialTheme.shapes.extraLarge), large = true)
        if (!fullscreen && !pip) Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().align(Alignment.CenterHorizontally).padding(24.dp)) {
            Text(episode.title, style = MaterialTheme.typography.headlineSmall)
            Text(episode.artist, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            ExpressiveSeekbar(state, model)
            Row(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically) {
                PodcastSkipButton(false) { model.skipPodcast(-15_000) }
                ExpressivePlay(state.playWhenReady, model::togglePlay, loading = state.buffering)
                PodcastSkipButton(true) { model.skipPodcast(30_000) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Box {
                    TextButton({ speedMenu = true }) { Text("${speed}×") }
                    DropdownMenu(speedMenu, { speedMenu = false }) {
                        listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f).forEach { value ->
                            DropdownMenuItem(text = { Text("${value}×") }, onClick = { speed = value; model.podcastSpeed(value); speedMenu = false })
                        }
                    }
                }
                IconButton({ timer = true }) { Icon(ImageVector.vectorResource(R.drawable.timer), "Sleep timer") }
                if (episode.providerId != null) IconButton({ model.musicSources.download(listOf(episode)) }, enabled = !episode.offline) {
                    Icon(if (episode.offline) Icons.Rounded.Check else Icons.Rounded.Download, if (episode.offline) "Downloaded" else "Download episode")
                }
            }
            if (episode.description.isNotBlank()) Text(episode.description, Modifier.padding(top = 24.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (properties) TrackPropertiesSheet(episode, state, model, dismiss = { properties = false })
    if (timer) SleepTimerSheet(state, model) { timer = false }
}

@Composable
private fun VideoIcon(resource: Int, label: String, click: () -> Unit) {
    FilledTonalIconButton(click, colors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = Color.Black.copy(alpha = .6f), contentColor = Color.White)) {
        Icon(ImageVector.vectorResource(resource), label)
    }
}

@Composable
internal fun PodcastSkipButton(forward: Boolean, click: () -> Unit) {
    FilledTonalIconButton(click, Modifier.size(64.dp)) {
        Icon(ImageVector.vectorResource(if (forward) R.drawable.forward_30 else R.drawable.replay_15),
            if (forward) "Forward 30 seconds" else "Back 15 seconds", Modifier.size(32.dp))
    }
}
