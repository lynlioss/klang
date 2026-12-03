@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package app.lynli.klang.ui

import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.util.Rational
import android.view.LayoutInflater
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.ui.PlayerView
import app.lynli.klang.MainActivity
import app.lynli.klang.MusicState
import app.lynli.klang.MusicViewModel
import app.lynli.klang.R
import app.lynli.klang.data.Track
import app.lynli.klang.plugins.VideoQualityOption
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun PodcastPlayer(
    state: MusicState,
    model: MusicViewModel,
    close: () -> Unit,
    onGoToPodcastShow: (PodcastShow) -> Unit = {},
) {
    val episode = state.current ?: return
    val context = LocalContext.current
    val activity = LocalActivity.current as? MainActivity
    val pip = activity?.inPictureInPicture == true
    val qualitiesMap by model.podcastQualities.collectAsStateWithLifecycle()
    val qualityEntry = qualitiesMap[episode.id]
    val availableQualities = qualityEntry?.second.orEmpty()
    val activeQualityId = state.podcastVideoQuality

    // Remember once this episode has active video so seeking/buffering keeps the frozen video frame
    // on screen (just like YouTube) instead of snapping back to square artwork.
    var videoSessionActive by remember(episode.id) { mutableStateOf(false) }
    LaunchedEffect(episode.id, activeQualityId, state.mediaReady, state.videoAvailable, state.videoSizeAvailable) {
        if (activeQualityId == "audio") {
            videoSessionActive = false
        } else if (state.videoAvailable && (state.mediaReady || state.videoSizeAvailable)) {
            videoSessionActive = true
        }
    }
    val showVideo = activeQualityId != "audio" && (videoSessionActive || (state.mediaReady && state.videoAvailable))

    var videoBounds by remember { mutableStateOf<android.graphics.Rect?>(null) }
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var queue by rememberSaveable { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }
    var properties by remember { mutableStateOf(false) }
    var showDescription by remember { mutableStateOf(false) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showDevices by remember { mutableStateOf(false) }
    var timer by remember { mutableStateOf(false) }
    var speedMenu by remember { mutableStateOf(false) }
    var fullscreenControlsVisible by remember { mutableStateOf(true) }
    var inlineFullscreenVisible by remember { mutableStateOf(true) }
    var videoView by remember { mutableStateOf<PlayerView?>(null) }

    // Live multi-color sampled frames for true YouTube-style Ambient / Cinema Mode.
    var previousAmbient by remember(episode.id) { mutableStateOf<Bitmap?>(null) }
    var currentAmbient by remember(episode.id) { mutableStateOf<Bitmap?>(null) }
    val ambientFade = remember(episode.id) { Animatable(1f) }
    val cinemaMode = state.podcastCinemaMode
    val scope = rememberCoroutineScope()

    DisposableEffect(episode.id) {
        onDispose {
            previousAmbient?.recycle()
            currentAmbient?.recycle()
            previousAmbient = null
            currentAmbient = null
        }
    }

    LaunchedEffect(videoView, cinemaMode, showVideo, state.playing, pip, fullscreen) {
        if (!cinemaMode || !showVideo || pip || fullscreen) return@LaunchedEffect
        while (true) {
            val texture = videoView?.videoSurfaceView as? TextureView
            if (texture != null && texture.isAvailable) {
                val sampled = runCatching { texture.getBitmap(32, 18) }.getOrNull()
                if (sampled != null) {
                    val oldPrev = previousAmbient
                    previousAmbient = currentAmbient
                    currentAmbient = sampled
                    oldPrev?.takeIf { it !== previousAmbient && !it.isRecycled }?.recycle()
                    scope.launch {
                        ambientFade.snapTo(0f)
                        ambientFade.animateTo(1f, tween(320))
                    }
                }
            }
            delay(if (state.playing) 280L else 1_200L)
        }
    }

    LaunchedEffect(fullscreen, fullscreenControlsVisible, state.playing) {
        if (fullscreen && fullscreenControlsVisible && state.playing) {
            delay(3_500)
            fullscreenControlsVisible = false
        }
    }

    BackHandler(fullscreen || queue) {
        when {
            fullscreen -> fullscreen = false
            queue -> queue = false
        }
    }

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

    DisposableEffect(episode.id, showVideo) {
        onDispose { activity?.setPictureInPictureParams(PictureInPictureParams.Builder().setAutoEnterEnabled(false).build()) }
    }
    SideEffect {
        if (showVideo) {
            activity?.setPictureInPictureParams(
                PictureInPictureParams.Builder()
                    .setAspectRatio(Rational(16, 9))
                    .setAutoEnterEnabled(state.playing)
                    .apply { videoBounds?.let { setSourceRectHint(it) } }
                    .build(),
            )
        }
    }

    val appSurface = MaterialTheme.colorScheme.surface
    ContentTheme(state.coverColor && !showVideo, episode) {
        val colors = MaterialTheme.colorScheme
        val base = if (showVideo) appSurface else colors.surface
        val backgroundModifier = if (showVideo) {
            Modifier.background(base)
        } else {
            Modifier.background(
                Brush.verticalGradient(
                    listOf(
                        colors.primaryContainer.copy(alpha = 0.5f).compositeOver(base),
                        colors.surfaceContainerLow,
                        base,
                        base,
                    ),
                ),
            )
        }

        if (queue && !fullscreen && !pip) {
            Box(Modifier.fillMaxSize().then(backgroundModifier).statusBarsPadding().navigationBarsPadding()) {
                QueuePage(state, model) { queue = false }
            }
            return@ContentTheme
        }

        if (fullscreen || pip) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                if (showVideo) {
                    PodcastVideoSurface(
                        model = model,
                        playing = state.playing,
                        onViewChanged = { videoView = it },
                        onBoundsChanged = { videoBounds = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (!pip) {
                    Box(
                        Modifier.fillMaxSize().clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { fullscreenControlsVisible = !fullscreenControlsVisible },
                    )
                    AnimatedVisibility(
                        visible = fullscreenControlsVisible,
                        enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        FullscreenVideoOverlay(
                            episode = episode,
                            state = state,
                            model = model,
                            activeQualityLabel = qualityBadgeLabel(activeQualityId, availableQualities),
                            hasQualities = availableQualities.isNotEmpty() || episode.providerId != null,
                            onExitFullscreen = { fullscreen = false },
                            onOpenQuality = { showQualitySheet = true },
                            onEnterPip = {
                                activity?.enterPictureInPictureMode(
                                    PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build(),
                                )
                            },
                        )
                    }
                }
            }
        } else {
            BoxWithConstraints(
                Modifier.fillMaxSize().then(backgroundModifier).statusBarsPadding().navigationBarsPadding(),
            ) {
                val short = maxHeight < 650.dp
                val spacing = if (short) 10.dp else 16.dp
                val artLimit = minOf(maxWidth - 64.dp, 360.dp)
                val episodeSubtitle = remember(episode, state.queue, state.queueIndex) {
                    podcastEpisodeSubtitle(episode, state.queue, state.queueIndex)
                }

                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Header: matches normal music Now Playing exactly (plain chevron down + centered show title + full 3-dot menu).
                    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
                        IconButton(close, Modifier.align(Alignment.CenterStart)) {
                            Icon(Icons.Rounded.KeyboardArrowDown, "Close player")
                        }
                        Text(
                            episode.album.ifBlank { "Podcasts" },
                            Modifier.align(Alignment.Center).padding(horizontal = 48.dp),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Box(Modifier.align(Alignment.CenterEnd)) {
                            IconButton({ overflow = true }) { Icon(Icons.Rounded.MoreVert, "More options") }
                            DropdownMenu(
                                expanded = overflow,
                                onDismissRequest = { overflow = false },
                                shape = KlangMenuShape,
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                if (episode.description.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text("Episode description") },
                                        leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                        onClick = { overflow = false; showDescription = true },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Queue") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                                    onClick = { overflow = false; queue = true },
                                )
                                if (availableQualities.isNotEmpty() || episode.providerId != null) {
                                    DropdownMenuItem(
                                        text = { Text("Video quality · ${qualityBadgeLabel(activeQualityId, availableQualities)}") },
                                        leadingIcon = { Icon(Icons.Rounded.Settings, null) },
                                        onClick = { overflow = false; showQualitySheet = true },
                                    )
                                }
                                if (showVideo) {
                                    DropdownMenuItem(
                                        text = { Text(if (cinemaMode) "Cinema mode · On" else "Cinema mode · Off") },
                                        leadingIcon = { Icon(ImageVector.vectorResource(R.drawable.movie_mode), null) },
                                        onClick = { overflow = false; model.setPodcastCinemaMode(!cinemaMode) },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Picture in picture") },
                                        leadingIcon = { Icon(ImageVector.vectorResource(R.drawable.picture_in_picture), null) },
                                        onClick = {
                                            overflow = false
                                            activity?.enterPictureInPictureMode(
                                                PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build(),
                                            )
                                        },
                                    )
                                }
                                episode.shareUrl?.let { url ->
                                    DropdownMenuItem(
                                        text = { Text("Copy ${episode.sourceLabel} link") },
                                        leadingIcon = { Icon(painterResource(R.drawable.link), null) },
                                        onClick = { overflow = false; copyMusicLink(context, episode.sourceLabel, url) },
                                    )
                                }
                                if (episode.providerId != null) {
                                    DropdownMenuItem(
                                        text = { Text(if (episode.offline) "Available offline" else "Download") },
                                        enabled = !episode.offline,
                                        leadingIcon = { Icon(if (episode.offline) Icons.Rounded.Check else Icons.Rounded.Download, null) },
                                        onClick = { overflow = false; model.musicSources.download(listOf(episode)) },
                                    )
                                }
                                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                DropdownMenuItem(
                                    text = { Text("Properties") },
                                    leadingIcon = { Icon(Icons.Rounded.Info, null) },
                                    onClick = { overflow = false; properties = true },
                                )
                                if (state.developerMode) PlaybackDiagnosticsMenuItem(episode, model) { overflow = false }
                                DropdownMenuItem(
                                    text = { Text("Go to show") },
                                    enabled = episode.album.isNotBlank() && episode.album != "Unknown album",
                                    leadingIcon = { Icon(PodcastIcon, null) },
                                    onClick = {
                                        overflow = false
                                        onGoToPodcastShow(podcastShowForEpisode(episode, state))
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(sleepTimerMenuLabel(state)) },
                                    leadingIcon = { Icon(ImageVector.vectorResource(R.drawable.timer), null) },
                                    onClick = { overflow = false; timer = true },
                                )
                            }
                        }
                    }

                    // Flexible media area: always occupies the space between header and bottom controls
                    // so the controls remain anchored at the exact same position for both video and audio.
                    BoxWithConstraints(
                        Modifier.weight(1f).fillMaxWidth().padding(vertical = spacing),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (showVideo) {
                            Box(
                                Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (cinemaMode && (currentAmbient != null || previousAmbient != null)) {
                                    AmbientVideoGlow(
                                        previous = previousAmbient,
                                        current = currentAmbient,
                                        progress = ambientFade.value,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 14.5f),
                                    )
                                }
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(24.dp))
                                        .background(Color.Black)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) { inlineFullscreenVisible = !inlineFullscreenVisible },
                                ) {
                                    PodcastVideoSurface(
                                        model = model,
                                        playing = state.playing,
                                        onViewChanged = { videoView = it },
                                        onBoundsChanged = { videoBounds = it },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    // Subtle loading spinner over the frozen video frame while buffering/seeking.
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = state.buffering && state.playWhenReady,
                                        enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                                        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                                        modifier = Modifier.align(Alignment.Center),
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = Color.Black.copy(alpha = 0.48f),
                                        ) {
                                            Box(Modifier.padding(10.dp), contentAlignment = Alignment.Center) {
                                                LoadingIndicator(Modifier.size(36.dp), color = Color.White)
                                            }
                                        }
                                    }
                                    // Inline non-fullscreen player shows ONLY a clean M3 Expressive fullscreen button.
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = inlineFullscreenVisible,
                                        enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                                        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                                        modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                                    ) {
                                        FilledTonalIconButton(
                                            onClick = { fullscreen = true },
                                            shape = CircleShape,
                                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                                containerColor = Color.Black.copy(alpha = 0.56f),
                                                contentColor = Color.White,
                                            ),
                                        ) {
                                            Icon(ImageVector.vectorResource(R.drawable.fullscreen), "Fullscreen")
                                        }
                                    }
                                }
                            }
                        } else {
                            val size = minOf(maxHeight, artLimit).coerceAtLeast(1.dp)
                            Artwork(
                                episode,
                                Modifier.size(size).clip(RoundedCornerShape(32.dp)),
                                "${episode.title} artwork",
                                large = true,
                            )
                        }
                    }

                    // Bottom-anchored episode details + M3 Expressive controls (fixed vertical position).
                    Column(
                        Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 24.dp),
                    ) {
                        Text(
                            episode.title,
                            style = if (short) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = if (short) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (episodeSubtitle.isNotBlank()) {
                            Text(
                                episodeSubtitle,
                                Modifier.padding(top = 4.dp),
                                style = MaterialTheme.typography.titleSmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(Modifier.height(spacing))

                        // Compact M3 Expressive action pill bar above seekbar & transport (matching normal Now Playing).
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = colors.surfaceContainerHigh.copy(alpha = 0.78f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box {
                                    TextButton({ speedMenu = true }) {
                                        Text(
                                            formatSpeed(state.podcastSpeed),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    PodcastSpeedDropdownMenu(
                                        expanded = speedMenu,
                                        current = state.podcastSpeed,
                                        onSelect = { speed ->
                                            speedMenu = false
                                            model.podcastSpeed(speed)
                                        },
                                        onDismiss = { speedMenu = false },
                                    )
                                }
                                if (availableQualities.isNotEmpty() || episode.providerId != null) {
                                    TextButton({ showQualitySheet = true }) {
                                        Text(
                                            qualityBadgeLabel(activeQualityId, availableQualities),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                                IconButton({ timer = true }) {
                                    Icon(
                                        ImageVector.vectorResource(R.drawable.timer),
                                        "Sleep timer",
                                        tint = if (state.sleepActive) colors.primary else colors.onSurface,
                                    )
                                }
                                IconButton({ showDevices = true }) {
                                    Icon(ImageVector.vectorResource(R.drawable.audio_output), "Choose playback device")
                                }
                            }
                        }

                        Spacer(Modifier.height(spacing))

                        // Seekbar with scrubbing tooltip, without shuffle and repeat!
                        ExpressiveSeekbar(state, model, scrubTooltip = true, showShuffleRepeat = false)

                        Spacer(Modifier.height(spacing))

                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PodcastSkipButton(false) { model.skipPodcast(-15_000) }
                            ExpressivePlay(
                                playing = state.playWhenReady,
                                click = model::togglePlay,
                                size = if (short) 72.dp else 88.dp,
                                loading = state.buffering,
                            )
                            PodcastSkipButton(true) { model.skipPodcast(30_000) }
                        }
                        Spacer(Modifier.height(if (short) 8.dp else 24.dp))
                    }
                }
            }
        }

        if (properties) TrackPropertiesSheet(episode, state, model, dismiss = { properties = false })
        if (timer) SleepTimerSheet(state, model) { timer = false }
        if (showDevices) OutputDevicesDialog(episode) { showDevices = false }
        if (showDescription) EpisodeDescriptionSheet(episode) { showDescription = false }
        if (showQualitySheet) VideoQualitySheet(
            selectedId = activeQualityId,
            options = availableQualities.ifEmpty { defaultPodcastQualities() },
            onSelect = { id ->
                showQualitySheet = false
                model.setPodcastVideoQuality(id)
            },
            onDismiss = { showQualitySheet = false },
        )
    }
}

/**
 * Hardware-accelerated multi-color Cinema Mode glow behind the playing video.
 * Scales the live video frame wide with boosted saturation and a generous unbounded GPU blur so
 * vibrant edge colors radiate far across the dark surface without hard borders.
 */
@Composable
private fun AmbientVideoGlow(
    previous: Bitmap?,
    current: Bitmap?,
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val vibrantFilter = remember {
        val sat = ColorMatrix().apply { setToSaturation(1.95f) }
        val boost = ColorMatrix(
            floatArrayOf(
                1.18f, 0f, 0f, 0f, 10f,
                0f, 1.18f, 0f, 0f, 10f,
                0f, 0f, 1.18f, 0f, 10f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        sat.timesAssign(boost)
        ColorFilter.colorMatrix(sat)
    }
    Box(
        modifier
            .graphicsLayer {
                scaleX = 1.24f
                scaleY = 1.38f
            }
            .blur(84.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.12f to Color.Black,
                        0.88f to Color.Black,
                        1.0f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
            if (previous != null && !previous.isRecycled && progress < 1f) {
                drawImage(
                    image = previous.asImageBitmap(),
                    dstOffset = IntOffset.Zero,
                    dstSize = dstSize,
                    alpha = (1f - progress) * 0.90f,
                    colorFilter = vibrantFilter,
                )
            }
            if (current != null && !current.isRecycled) {
                drawImage(
                    image = current.asImageBitmap(),
                    dstOffset = IntOffset.Zero,
                    dstSize = dstSize,
                    alpha = progress * 0.90f,
                    colorFilter = vibrantFilter,
                )
            }
        }
    }
}

internal fun podcastEpisodeSubtitle(episode: Track, queue: List<Track> = emptyList(), queueIndex: Int = 0): String =
    formatPodcastEpisodeSubtitle(
        seasonNumber = episode.seasonNumber,
        episodeNumber = episode.episodeNumber,
        releaseDate = episode.releaseDate,
        album = episode.album,
        artist = episode.artist,
        queueSize = queue.size,
        queueIndex = queueIndex,
    )

internal fun formatPodcastEpisodeSubtitle(
    seasonNumber: Int = 0,
    episodeNumber: Int = 0,
    releaseDate: String = "",
    album: String = "",
    artist: String = "",
    queueSize: Int = 0,
    queueIndex: Int = 0,
): String {
    val parts = mutableListOf<String>()
    when {
        seasonNumber > 0 && episodeNumber > 0 -> parts += "S$seasonNumber · Episode $episodeNumber"
        episodeNumber > 0 -> parts += "Episode $episodeNumber"
        seasonNumber > 0 -> parts += "Season $seasonNumber"
    }
    formatEpisodeReleaseDate(releaseDate)?.let { parts += it }
    if (parts.isEmpty() && queueSize > 1 && queueIndex in 0 until queueSize) {
        parts += "Episode ${queueIndex + 1} of $queueSize"
    }
    val show = album.takeIf { it.isNotBlank() && !it.equals("Unknown album", ignoreCase = true) }
    val publisher = artist.takeIf { it.isNotBlank() && !it.equals("Unknown artist", ignoreCase = true) }
    when {
        show != null -> parts += show
        publisher != null -> parts += publisher
    }
    return parts.distinct().joinToString(" · ")
}

internal fun formatEpisodeReleaseDate(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    val match = Regex("""^(\d{4})-(\d{2})-(\d{2})""").find(trimmed) ?: return trimmed
    val year = match.groupValues[1]
    val month = match.groupValues[2].toIntOrNull() ?: return trimmed
    val day = match.groupValues[3].toIntOrNull() ?: return trimmed
    val monthName = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        .getOrNull(month - 1) ?: return trimmed
    return "$monthName $day, $year"
}

@Composable
private fun PodcastVideoSurface(
    model: MusicViewModel,
    playing: Boolean,
    onViewChanged: (PlayerView?) -> Unit,
    onBoundsChanged: (android.graphics.Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        factory = { context ->
            (LayoutInflater.from(context).inflate(R.layout.podcast_video, null) as PlayerView).apply {
                player = model.playbackPlayer
                useController = false
                keepScreenOn = playing
                onViewChanged(this)
            }
        },
        update = { view ->
            if (view.player !== model.playbackPlayer) view.player = model.playbackPlayer
            view.useController = false
            view.keepScreenOn = playing
        },
        onRelease = { view ->
            view.player = null
            onViewChanged(null)
        },
        modifier = modifier.onGloballyPositioned { coordinates ->
            val bounds = coordinates.boundsInWindow()
            onBoundsChanged(
                android.graphics.Rect(
                    bounds.left.roundToInt(),
                    bounds.top.roundToInt(),
                    bounds.right.roundToInt(),
                    bounds.bottom.roundToInt(),
                ),
            )
        },
    )
}

@Composable
private fun PodcastSpeedDropdownMenu(
    expanded: Boolean,
    current: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = KlangMenuShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        speeds.forEach { speed ->
            val selected = kotlin.math.abs(current - speed) < 0.01f
            DropdownMenuItem(
                text = { Text(formatSpeed(speed)) },
                trailingIcon = { if (selected) Icon(Icons.Rounded.Check, null) },
                onClick = { onSelect(speed) },
            )
        }
    }
}

@Composable
private fun FullscreenVideoOverlay(
    episode: Track,
    state: MusicState,
    model: MusicViewModel,
    activeQualityLabel: String,
    hasQualities: Boolean,
    onExitFullscreen: () -> Unit,
    onOpenQuality: () -> Unit,
    onEnterPip: () -> Unit,
) {
    var fullscreenSpeedMenu by remember { mutableStateOf(false) }
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0.0f to Color.Black.copy(alpha = 0.72f),
                    0.3f to Color.Black.copy(alpha = 0.25f),
                    0.7f to Color.Black.copy(alpha = 0.25f),
                    1.0f to Color.Black.copy(alpha = 0.80f),
                ),
            )
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        // Top bar
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalIconButton(
                onClick = onExitFullscreen,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White,
                ),
            ) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Exit fullscreen")
            }
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    episode.title,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val fullSubtitle = podcastEpisodeSubtitle(episode, state.queue, state.queueIndex)
                if (fullSubtitle.isNotBlank()) {
                    Text(
                        fullSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (hasQualities) {
                FilledTonalButton(
                    onClick = onOpenQuality,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color.White.copy(alpha = 0.18f),
                        contentColor = Color.White,
                    ),
                ) {
                    Text(activeQualityLabel, style = MaterialTheme.typography.labelLarge)
                }
            }
            Box {
                FilledTonalButton(
                    onClick = { fullscreenSpeedMenu = true },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color.White.copy(alpha = 0.18f),
                        contentColor = Color.White,
                    ),
                ) {
                    Text(formatSpeed(state.podcastSpeed), style = MaterialTheme.typography.labelLarge)
                }
                PodcastSpeedDropdownMenu(
                    expanded = fullscreenSpeedMenu,
                    current = state.podcastSpeed,
                    onSelect = { speed ->
                        fullscreenSpeedMenu = false
                        model.podcastSpeed(speed)
                    },
                    onDismiss = { fullscreenSpeedMenu = false },
                )
            }
            FilledTonalIconButton(
                onClick = onEnterPip,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = Color.White.copy(alpha = 0.16f),
                    contentColor = Color.White,
                ),
            ) {
                Icon(ImageVector.vectorResource(R.drawable.picture_in_picture), "Picture in picture")
            }
        }

        // Center expressive transport controls
        Row(
            Modifier.align(Alignment.Center),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PodcastSkipButton(false) { model.skipPodcast(-15_000) }
            ExpressivePlay(
                playing = state.playWhenReady,
                click = model::togglePlay,
                size = 76.dp,
                loading = state.buffering,
            )
            PodcastSkipButton(true) { model.skipPodcast(30_000) }
        }

        // Bottom seekbar
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            ExpressiveSeekbar(state, model, scrubTooltip = true, showShuffleRepeat = false)
        }
    }
}

@Composable
private fun EpisodeDescriptionSheet(episode: Track, onDismiss: () -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        shape = KlangSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle(Modifier.padding(top = 10.dp)) },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            Text(episode.title, style = MaterialTheme.typography.titleLargeEmphasized)
            val meta = listOfNotNull(
                episode.album.takeIf { it.isNotBlank() },
                episode.releaseDate.takeIf { it.isNotBlank() },
                episode.durationMs.takeIf { it > 0 }?.let(::episodeDuration),
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    meta,
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            Text(
                episode.description,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
internal fun VideoQualitySheet(
    selectedId: String,
    options: List<VideoQualityOption>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        shape = KlangSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle(Modifier.padding(top = 10.dp)) },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Video quality", style = MaterialTheme.typography.headlineSmallEmphasized)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                options.forEachIndexed { index, option ->
                    val selected = option.id == selectedId
                    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                    val content = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index, options.size),
                        modifier = Modifier.fillMaxWidth().selectable(
                            selected = selected,
                            role = Role.RadioButton,
                            onClick = { onSelect(option.id) },
                        ),
                        leadingContent = {
                            Icon(
                                if (option.audioOnly) Icons.Rounded.Headphones else Icons.Rounded.PlayArrow,
                                null,
                                tint = content,
                            )
                        },
                        supportingContent = when (option.id) {
                            "auto" -> ({ Text("Adjusts to the best stream available", color = content.copy(alpha = 0.78f)) })
                            "audio" -> ({ Text("Save data and play audio only", color = content.copy(alpha = 0.78f)) })
                            else -> null
                        },
                        trailingContent = {
                            RadioButton(
                                selected = selected,
                                onClick = null,
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = content,
                                    unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        },
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = container,
                            contentColor = content,
                        ),
                    ) {
                        Text(option.label, style = MaterialTheme.typography.titleMediumEmphasized)
                    }
                }
            }
        }
    }
}

@Composable
internal fun PlaybackSpeedSheet(
    current: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        shape = KlangSheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle(Modifier.padding(top = 10.dp)) },
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Playback speed", style = MaterialTheme.typography.headlineSmallEmphasized)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                speeds.forEach { value ->
                    val selected = kotlin.math.abs(current - value) < 0.01f
                    FilterChip(
                        selected = selected,
                        onClick = { onSelect(value) },
                        label = { Text(formatSpeed(value), style = MaterialTheme.typography.titleSmall) },
                        shapes = klangFilterChipShapes(),
                    )
                }
            }
        }
    }
}

internal fun defaultPodcastQualities(): List<VideoQualityOption> = listOf(
    VideoQualityOption("auto", "Auto"),
    VideoQualityOption("1080", "1080p", 1080),
    VideoQualityOption("720", "720p", 720),
    VideoQualityOption("480", "480p", 480),
    VideoQualityOption("360", "360p", 360),
    VideoQualityOption("audio", "Audio only", 0, audioOnly = true),
)

internal fun qualityBadgeLabel(selectedId: String, options: List<VideoQualityOption>): String =
    options.firstOrNull { it.id == selectedId }?.label ?: when (selectedId) {
        "auto" -> "Auto"
        "audio" -> "Audio"
        else -> "${selectedId}p"
    }

internal fun formatSpeed(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}.0×" else "${speed}×"

@Composable
internal fun PodcastSkipButton(forward: Boolean, click: () -> Unit) {
    FilledTonalIconButton(onClick = click, shapes = IconButtonDefaults.shapes(), modifier = Modifier.size(64.dp)) {
        Icon(
            ImageVector.vectorResource(if (forward) R.drawable.forward_30 else R.drawable.replay_15),
            if (forward) "Forward 30 seconds" else "Back 15 seconds",
            Modifier.size(32.dp),
        )
    }
}
