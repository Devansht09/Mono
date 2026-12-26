package dev.mono.remote.ui

import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Add
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.runtime.Immutable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.ContentTransform
import android.content.Intent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.mono.remote.data.AudioOutput
import dev.mono.remote.data.MotionArt
import dev.mono.remote.data.MotionArtRepository
import dev.mono.remote.data.audioOutputs
import dev.mono.remote.data.Backdrop
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import dev.mono.remote.data.openOutputSwitcher
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Stable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.util.lerp
import dev.mono.remote.data.LyricLine
import dev.mono.remote.data.Lyrics
import dev.mono.remote.data.LyricsRepository
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import dev.mono.remote.data.Artwork
import dev.mono.remote.data.NowPlaying
import dev.mono.remote.data.RemoteController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Where the player's artwork is (in player-sheet coordinates), so the flying artwork used during the
 * open/close animation can land exactly on it, including the lyrics-mode thumbnail.
 */
@Stable
class ArtGeometry {
    /** The full-width cover, and the thumbnail it shrinks to in lyrics mode. */
    var big by mutableStateOf(Rect.Zero)
    var small by mutableStateOf(Rect.Zero)
    var lyricsT: () -> Float = { 0f }
    var smallCornerPx = 0f
    internal var root: LayoutCoordinates? = null

    /** Top of the title: the cover never reaches far below it (short screens). */
    internal var titleTop by mutableFloatStateOf(Float.MAX_VALUE)

    /** Top of the cover: just below the status bar, so it never runs into the clock and icons. */
    internal var coverTop by mutableFloatStateOf(0f)

    /** The big cover's height at width [w]: [aspect] times it, but never far past the title. */
    internal fun coverHeight(w: Float, aspect: Float, overlap: Float) =
        minOf(w * aspect, (titleTop + overlap - coverTop).coerceAtLeast(w * 0.5f))

    /** Takes a still of the animated cover currently on screen, if there is one. */
    internal var grab: (() -> VideoStill?)? = null
    /** What the animated cover showed when the player started moving; it flies in the cover's place. */
    var still by mutableStateOf<VideoStill?>(null)
        private set

    /** Call just before the open player starts to move. */
    fun captureVideo() { still = grab?.invoke() }

    /** Shared elements (title, artist, play, next) in un-morphed player coordinates. */
    val parts = androidx.compose.runtime.mutableStateMapOf<String, Rect>()
    /** Sheet progress; shared elements hide in-place while they fly as overlays. */
    var sheetProgress: () -> Float = { 1f }

    internal fun track(key: String, c: LayoutCoordinates) {
        val r = root ?: return
        if (!r.isAttached || !c.isAttached) return
        val b = r.localBoundingBoxOf(c, clipBounds = false)
        if (parts[key] != b) parts[key] = b
    }
}

/** One frame of the animated cover of the album [albumKey]. */
class VideoStill(val albumKey: String, val image: ImageBitmap)

/** Marks a shared element: measured for the morph, and hidden while its overlay flies. */
fun Modifier.sharedPart(geometry: ArtGeometry, key: String): Modifier = this
    .onGloballyPositioned { geometry.track(key, it) }
    .graphicsLayer {
        val t = geometry.sheetProgress()
        alpha = if (t > 0.001f && t < 0.999f) 0f else 1f
    }

@Composable
fun NowPlayingScreen(
    remote: RemoteController,
    /** False while the sheet is fully hidden: pauses animations, clocks and polling. */
    active: Boolean,
    /** Sheet position, 0 (hidden) to 1 (open). */
    progress: () -> Float,
    /** Opacity of the player's own backdrop (it grows out of the pill's glass). */
    backdropAlpha: () -> Float = { 1f },
    /** The morphing surface in screen coordinates: the backdrop moves with it. */
    surface: () -> Rect,
    /** Transform for everything except the background (used by the pill morph). */
    foreground: androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit = {},
    geometry: ArtGeometry,
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    onDismiss: () -> Unit,
    onArtist: (id: String, name: String) -> Unit,
) {
    val p = LocalPalette.current
    val np by remote.nowPlaying.collectAsStateWithLifecycle()
    val art by remote.artwork.collectAsStateWithLifecycle()
    // What the cover and title show: switches once the new cover is ready, so both move together.
    val face = rememberTrackFace(np, art)
    val skipDir = remote::skipDirection
    val liked by remote.liked.collectAsStateWithLifecycle()
    val from by remote.playingFrom.collectAsStateWithLifecycle()

    var showLyrics by rememberSaveable { mutableStateOf(false) }
    // 0 = artwork view, 1 = lyrics view. Drives a single GPU-only morph (no relayout per frame).
    val lyricsT = remember { Animatable(if (showLyrics) 1f else 0f) }
    LaunchedEffect(showLyrics) {
        lyricsT.animateTo(if (showLyrics) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 260f))
    }
    // Fetch lyrics as soon as a track is on screen, so they're ready when the button is tapped.
    val trackUri = np?.uri
    val lyrics by produceState<Lyrics?>(trackUri?.let(LyricsRepository::cached), trackUri) {
        val cur = remote.nowPlaying.value?.takeIf { it.uri == trackUri } ?: return@produceState
        value = LyricsRepository.cached(cur.uri)
        if (value == null) value = LyricsRepository.lyricsFor(cur)
    }

    geometry.lyricsT = { lyricsT.value }
    val density = LocalDensity.current

    // "Add to" panel: grows out of the + button.
    val addPanel = remember { PanelState() }
    // The player is the blur source for the Add-to panel's glass.
    val playerHaze = remember { dev.chrisbanes.haze.HazeState() }
    val addButton = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var stageCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val panelScope = rememberCoroutineScope()
    // The song is fixed when the panel opens, even if the track changes meanwhile.
    var addSong by remember { mutableStateOf<SongRef?>(null) }
    LaunchedEffect(active) { if (!active) addPanel.dismissNow() }

    // Behind an animated cover: made from the video itself (it can differ from the still cover).
    var videoBackdrop by remember { mutableStateOf<Pair<String, Backdrop>?>(null) }
    val backdrop = videoBackdrop?.takeIf { it.first == face?.albumKey }?.second ?: face?.art?.backdrop
    val statusBar = WindowInsets.statusBars.getTop(density)
    geometry.coverTop = statusBar + with(density) { 6.dp.toPx() }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { stageCoords = it }
            .pointerInput(Unit) {
                // Drag down to close; the whole sheet follows the finger.
                val tracker = VelocityTracker()
                var travelled = 0f
                detectVerticalDragGestures(
                    onDragStart = { tracker.resetTracking(); travelled = 0f },
                    onDragEnd = { onDragEnd(tracker.calculateVelocity().y) },
                    onDragCancel = { onDragEnd(0f) },
                ) { change, dy ->
                    change.consume()
                    travelled += dy
                    tracker.addPosition(change.uptimeMillis, Offset(0f, travelled))
                    onDrag(dy)
                }
            },
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = backdropAlpha() }.hazeSource(playerHaze)) {
            LivingBackground(art, backdrop, p, active && (showLyrics || lyricsT.value > 0f), geometry, surface, progress)
        }

        Box(
            Modifier
                .graphicsLayer(foreground)
                // Measured inside the transform, so artwork positions are in un-morphed coordinates.
                .onGloballyPositioned { geometry.root = it }
                .hazeSource(playerHaze, zIndex = 1f)
                .fillMaxSize(),
        ) {
        // The cover: edge to edge below the status bar, dissolving into its own blurred extension.
        Artwork(
            np, face, skipDir, geometry, remote, active, sheetProgress = progress, progress = { lyricsT.value },
            onVideoBackdrop = { key, b -> videoBackdrop = key to b },
            onTapSmall = { showLyrics = false },
            onSwipeUp = { showLyrics = true },
            onSheetDrag = onDrag,
            onSheetDragEnd = onDragEnd,
        )
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Grabber
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .size(38.dp, 5.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.35f))
                    .pressable(scaleTo = 0.9f, onClick = onDismiss),
            )
            Text(
                from?.let { "PLAYING FROM ${it.uppercase()}" } ?: "",
                style = Type.Caption.copy(letterSpacing = 0.6.sp),
                color = Color.White.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                // Only with the lyrics: over the cover it would just be in the way of the picture.
                modifier = Modifier.padding(top = 14.dp).fillMaxWidth().graphicsLayer { alpha = lyricsT.value },
            )

            // Stage: room for the cover (drawn behind) + title, or small artwork + lyrics.
            Box(
                Modifier.weight(1f).fillMaxWidth().onGloballyPositioned { stage ->
                    val root = geometry.root?.takeIf { it.isAttached } ?: return@onGloballyPositioned
                    val at = root.localBoundingBoxOf(stage, clipBounds = false)
                    with(density) {
                        geometry.small = Rect(
                            Offset(at.left, at.top + 8.dp.toPx()),
                            androidx.compose.ui.geometry.Size(SmallArt.toPx(), SmallArt.toPx()),
                        )
                        geometry.smallCornerPx = 6.dp.toPx()
                    }
                },
            ) {
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .onGloballyPositioned { title ->
                                val root = geometry.root?.takeIf { it.isAttached } ?: return@onGloballyPositioned
                                geometry.titleTop = root.localBoundingBoxOf(title, clipBounds = false).top
                            }
                            .graphicsLayer { alpha = 1f - lyricsT.value },
                    ) {
                        TitleRow(
                            np, face, skipDir, geometry, onArtist = onArtist,
                            onAdd = {
                                val n = np ?: return@TitleRow
                                addSong = SongRef(n.uri, n.title, n.artist, n.imageUrl)
                                panelScope.launch { addPanel.animateOpen() }
                            },
                            addButton = addButton, addHidden = { addPanel.showing },
                        )
                    }
                }
                if (showLyrics || lyricsT.value > 0f) {
                    LyricsHeader(
                        np, liked, onLike = remote::toggleLike, onArtist = onArtist,
                        modifier = Modifier.graphicsLayer {
                            alpha = lyricsT.value
                            translationY = (1f - lyricsT.value) * 24.dp.toPx()
                        },
                    )
                    LyricsView(
                        lyrics = lyrics,
                        np = np,
                        active = active,
                        onSeek = remote::seekTo,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = LyricsTop)
                            .graphicsLayer {
                                alpha = lyricsT.value
                                translationY = (1f - lyricsT.value) * 60.dp.toPx()
                            },
                    )
                }
            }
            Spacer(Modifier.height(22.dp))
            Progress(np, active, onSeek = remote::seekTo)
            Spacer(Modifier.height(18.dp))
            Transport(np, remote, geometry)
            Spacer(Modifier.height(26.dp))
            VolumeSlider(active)
            Spacer(Modifier.height(22.dp))
            BottomControls(np, remote, active, lyricsOn = showLyrics, onLyrics = { showLyrics = !showLyrics })
            Spacer(Modifier.height(4.dp))
        }
        }

        fun buttonRect(): Rect {
            val b = addButton[0]
            val s = stageCoords
            return if (b != null && s != null && b.isAttached && s.isAttached) s.localBoundingBoxOf(b, clipBounds = false) else Rect.Zero
        }
        val origin = remember {
            PanelOrigin(
                rect = ::buttonRect,
                cornerPx = { buttonRect().height / 2f },
                color = Color.White.copy(alpha = 0.14f),
                icon = { buttonRect().center },
            )
        }
        AddToPanel(
            state = addPanel,
            song = addSong,
            origin = origin,
            remote = remote,
            haze = playerHaze,
            onClose = { panelScope.launch { addPanel.animateClose() } },
        )
    }
}

/**
 * The cover's blurred extension over the whole screen, moving with the opening player. With the
 * lyrics up, slowly drifting blobs of the album's colours bring it to life.
 */
@Composable
private fun LivingBackground(
    art: Artwork?,
    backdrop: Backdrop?,
    p: MonoPalette,
    drifting: Boolean,
    geometry: ArtGeometry,
    surface: () -> Rect,
    progress: () -> Float,
) {
    val defaults = listOf(Color(0xFF3A3A44), Color(0xFF2A2A30), Color(0xFF1E1E24), Color(0xFF141418))
    val colors = (art?.colors ?: defaults).map { c ->
        animateColorAsState(c, tween(900), label = "bg").value
    }
    // The drift only runs while it can be seen (no wasted frames otherwise).
    val phase = if (drifting) {
        val t = rememberInfiniteTransition(label = "drift")
        t.animateFloat(
            0f, (2 * Math.PI).toFloat(),
            infiniteRepeatable(tween(24_000, easing = LinearEasing), RepeatMode.Restart),
            label = "phase",
        ).value
    } else 0f
    // A new cover's backdrop comes up over the previous one, which stays solid underneath.
    var under by remember { mutableStateOf<Backdrop?>(null) }
    var over by remember { mutableStateOf(backdrop) }
    val mix = remember { Animatable(1f) }
    LaunchedEffect(backdrop) {
        if (backdrop === over) return@LaunchedEffect
        under = over
        mix.snapTo(0f)
        over = backdrop
        mix.animateTo(1f, tween(700))
        under = null
    }
    val oled = p.mode == ThemeMode.Oled
    Canvas(Modifier.fillMaxSize().background(if (oled) Color.Black else colors[3])) {
        val s = surface()
        val lyrics = geometry.lyricsT()
        fun paint(b: Backdrop, alpha: Float) {
            val w = s.width
            val top = s.top + geometry.coverTop * progress() - Backdrop.Above * w
            drawImage(
                b.image,
                dstOffset = IntOffset(s.left.roundToInt(), top.roundToInt()),
                dstSize = androidx.compose.ui.unit.IntSize(
                    w.roundToInt().coerceAtLeast(1),
                    (w * b.image.height / b.image.width).roundToInt().coerceAtLeast(1),
                ),
                alpha = alpha,
                filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
            )
        }
        under?.let { paint(it, 1f) }
        over?.let { paint(it, mix.value) }

        val w = size.width
        val h = size.height
        val r = maxOf(w, h) * 0.75f
        val glow = p.artGlow * lyrics * 0.7f
        fun blob(c: Color, cx: Float, cy: Float, radius: Float, a: Float) = drawCircle(
            Brush.radialGradient(listOf(c.copy(alpha = a * glow), Color.Transparent), Offset(cx, cy), radius),
            radius, Offset(cx, cy),
        )
        if (lyrics > 0f) {
            blob(colors[0], w * (0.25f + 0.15f * cos(phase)), h * (0.18f + 0.08f * sin(phase)), r, 0.95f)
            blob(colors[1], w * (0.85f + 0.12f * sin(phase * 2)), h * (0.42f + 0.10f * cos(phase)), r * 0.9f, 0.85f)
            blob(colors[2], w * (0.20f + 0.10f * sin(phase + 1.3f)), h * (0.85f + 0.06f * cos(phase * 2)), r, 0.9f)
            // Lyrics run over the bright part too.
            drawRect(Color.Black.copy(alpha = 0.40f * lyrics))
        }
        // A light shade behind the clock, and a deeper one toward the bottom controls.
        val shade = if (oled) 0.72f else 0.55f
        drawRect(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.22f),
                0.08f to Color.Transparent,
                0.50f to Color.Transparent,
                0.72f to Color.Black.copy(alpha = shade * 0.45f),
                1f to Color.Black.copy(alpha = shade),
                startY = s.top, endY = s.bottom,
            ),
        )
    }
}

private val SmallArt = 56.dp
/** Resists more the further it's pulled (iOS-style rubber band), up to [limit]. */
private fun rubber(d: Float, limit: Float): Float {
    if (d == 0f) return 0f
    val sign = if (d < 0) -1f else 1f
    val x = kotlin.math.abs(d)
    return sign * limit * (1f - 1f / (x * 0.55f / limit + 1f))
}
private val LyricsTop = 8.dp + 56.dp + 14.dp

@Composable
private fun Artwork(
    np: NowPlaying?,
    face: TrackFace?,
    skipDir: () -> Int,
    geometry: ArtGeometry,
    remote: RemoteController,
    active: Boolean,
    sheetProgress: () -> Float,
    progress: () -> Float,
    onVideoBackdrop: (albumKey: String, Backdrop) -> Unit,
    onTapSmall: () -> Unit,
    onSwipeUp: () -> Unit,
    onSheetDrag: (Float) -> Unit,
    onSheetDragEnd: (Float) -> Unit,
) {
    val playing = np != null && !np.paused
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val swipe = remember { Animatable(0f) }
    // Follows the finger (rubber-banded) while swiping up toward the lyrics.
    val lift = remember { Animatable(0f) }
    var sizePx by remember { mutableFloatStateOf(1f) }
    // Grows from the square cover to the taller animated one when that starts.
    var tallAlbum by remember { mutableStateOf<String?>(null) }
    val aspect = animateFloatAsState(
        if (tallAlbum != null && tallAlbum == face?.albumKey) TallAspect else 1f,
        spring(dampingRatio = 1f, stiffness = 160f),
        label = "aspect",
    )
    // The video only runs while the player is fully open; it holds still while the sheet moves.
    val settled by remember { derivedStateOf { sheetProgress() >= 0.999f } }
    Box(
        Modifier
            // Full width; square in lyrics mode, so it shrinks into the thumbnail.
            .layout { m, c ->
                val w = c.maxWidth
                val full = geometry.coverHeight(w.toFloat(), aspect.value, 28.dp.toPx())
                val h = lerp(full, w.toFloat(), progress()).roundToInt().coerceAtLeast(1)
                val placeable = m.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .onGloballyPositioned {
                val w = it.size.width.toFloat().coerceAtLeast(1f)
                sizePx = w
                val full = geometry.coverHeight(w, aspect.value, with(density) { 28.dp.toPx() })
                val next = Rect(0f, geometry.coverTop, w, geometry.coverTop + full)
                if (geometry.big != next) geometry.big = next
            }
            // Morph toward the small thumbnail in the top-left (lyrics mode).
            .graphicsLayer {
                val t = progress()
                val small = SmallArt.toPx()
                transformOrigin = TransformOrigin(0f, 0f)
                val s = lerp(1f, small / sizePx, t)
                scaleX = s
                scaleY = s
                translationX = lerp(0f, geometry.small.left, t)
                translationY = lerp(geometry.coverTop, geometry.small.top, t) + lift.value
            }
            .then(if (progress() > 0.5f) Modifier.pressable(scaleTo = 0.95f, onClick = onTapSmall) else Modifier)
            // Swipe the cover up for the lyrics. A downward drag still pulls the whole player down.
            .pointerInput(Unit) {
                val tracker = VelocityTracker()
                var travelled = 0f
                var up = false
                detectVerticalDragGestures(
                    onDragStart = { tracker.resetTracking(); travelled = 0f; up = false },
                    onDragEnd = {
                        val v = tracker.calculateVelocity().y
                        if (up) {
                            if (travelled < -size.height * 0.12f || v < -700f) onSwipeUp()
                            scope.launch { lift.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = 380f)) }
                        } else onSheetDragEnd(v)
                    },
                    onDragCancel = {
                        if (up) scope.launch { lift.animateTo(0f, SwipeSpring) } else onSheetDragEnd(0f)
                    },
                ) { change, dy ->
                    change.consume()
                    // The direction of the first movement decides; lyrics mode only ever drags the sheet.
                    if (travelled == 0f) up = dy < 0 && progress() < 0.5f
                    travelled += dy
                    tracker.addPosition(change.uptimeMillis, Offset(0f, travelled))
                    if (up) scope.launch { lift.snapTo(rubber(travelled.coerceAtMost(0f), size.height * 0.5f)) }
                    else onSheetDrag(dy)
                }
            }
            // Swipe the cover: right-to-left = next song, left-to-right = previous (like Spotify).
            .pointerInput(np?.canNext, np?.canPrev) {
                val tracker = VelocityTracker()
                var raw = 0f
                detectHorizontalDragGestures(
                    onDragStart = { tracker.resetTracking(); raw = 0f },
                    onDragCancel = { scope.launch { swipe.animateTo(0f, SwipeSpring) } },
                    onDragEnd = {
                        val v = tracker.calculateVelocity().x
                        val w = size.width.toFloat()
                        val dir = when {
                            (raw < -w * 0.25f || v < -900f) && np?.canNext != false -> 1
                            (raw > w * 0.25f || v > 900f) && np?.canPrev != false -> -1
                            else -> 0
                        }
                        when (dir) {
                            1 -> remote.next()
                            -1 -> remote.previous(toTrack = true)
                        }
                        // The cover glides on from where the finger left it (the track
                        // change's own slide composes with this), or springs back.
                        scope.launch { swipe.animateTo(0f, SwipeSpring, initialVelocity = v) }
                    },
                ) { change, dx ->
                    if (progress() > 0.5f) return@detectHorizontalDragGestures // lyrics mode
                    change.consume()
                    raw += dx
                    tracker.addPosition(change.uptimeMillis, Offset(raw, 0f))
                    val blocked = (raw < 0 && np?.canNext == false) || (raw > 0 && np?.canPrev == false)
                    scope.launch { swipe.snapTo(if (blocked) raw * 0.25f else raw) }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = progress()
                    // ~6dp visible corners at thumbnail size, none edge to edge.
                    shape = RoundedCornerShape(lerp(0f, 6.dp.toPx() * sizePx / SmallArt.toPx(), t))
                    clip = true
                    compositingStrategy = CompositingStrategy.Offscreen
                    // Hidden while the flying copy is animating between mini and full player.
                    val sp = sheetProgress()
                    alpha = if (sp > 0.001f && sp < 0.999f) 0f else 1f
                }
                .coverEdges { 1f - progress() }
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            // Next / previous: covers glide across like a carousel, in the direction of the skip.
            AnimatedContent(
                targetState = face,
                contentKey = { it?.uri },
                transitionSpec = { trackSlide(skipDir()) { w -> w } },
                label = "art",
                modifier = Modifier.graphicsLayer { translationX = swipe.value },
            ) { f ->
                Crossfade(f?.art, animationSpec = tween(350), label = "artLoad") { a ->
                    if (a != null) {
                        Image(a.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.3f), modifier = Modifier.fillMaxSize(0.35f))
                        }
                    }
                }
                val motion = f?.let { rememberMotionArt(it, active) }
                if (motion != null) key(motion.url) {
                    val album = f.albumKey
                    var grab by remember { mutableStateOf<(() -> VideoStill?)?>(null) }
                    MotionCover(
                        motion,
                        play = active && settled && playing,
                        onReady = { frame ->
                            val g = {
                                val w = (geometry.big.width / 2).roundToInt().coerceAtLeast(1)
                                frame(w, (w * if (motion.tall) TallAspect else 1f).roundToInt())
                                    ?.let { VideoStill(album, it.asImageBitmap()) }
                            }
                            grab = g
                            geometry.grab = g
                            // Only the part of the frame that will be visible: its edges are what must match.
                            val aspectNow = if (motion.tall) TallAspect else 1f
                            frame(144, (144 * aspectNow).roundToInt())?.let { b ->
                                val visible = geometry.coverHeight(sizePx, aspectNow, with(density) { 28.dp.toPx() }) / sizePx
                                val rows = (144 * visible).roundToInt().coerceIn(1, b.height)
                                val from = ((b.height - rows) * CoverBias).roundToInt()
                                onVideoBackdrop(album, Backdrop.from(android.graphics.Bitmap.createBitmap(b, 0, from, b.width, rows)))
                            }
                            tallAlbum = album.takeIf { motion.tall }
                        },
                        onGone = { if (geometry.grab === grab) geometry.grab = null },
                        bias = { lerp(CoverBias, 0.5f, progress()) },
                    )
                }
            }
        }
    }
}

/** The album's animated cover, once found. Not looked up in power saving mode. */
@Composable
private fun rememberMotionArt(f: TrackFace, active: Boolean): MotionArt? {
    val context = LocalContext.current
    val motion by produceState(MotionArtRepository.cached(f.artist, f.album), f.albumKey, active) {
        value = MotionArtRepository.cached(f.artist, f.album)
        if (!active || MotionArtRepository.isKnown(f.artist, f.album)) return@produceState
        if (context.getSystemService(android.os.PowerManager::class.java).isPowerSaveMode) return@produceState
        delay(500) // skipping through songs shouldn't look every one of them up
        value = MotionArtRepository.find(f.artist, f.album)
    }
    return motion
}

/** Title + artist next to the thumbnail while lyrics are showing. */
@Composable
private fun LyricsHeader(np: NowPlaying?, liked: Boolean, onLike: () -> Unit, onArtist: (String, String) -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().padding(top = 8.dp).height(SmallArt).padding(start = SmallArt + 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(np?.title ?: "", style = Type.Headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                artistLine(np, np?.artist ?: "", onArtist),
                style = Type.Subhead, color = Color.White.copy(alpha = 0.6f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
                .pressable(enabled = np != null, scaleTo = 0.85f, onClick = onLike),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, "Like", tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun LyricsView(lyrics: Lyrics?, np: NowPlaying?, active: Boolean, onSeek: (Long) -> Unit, modifier: Modifier) {
    Box(modifier) {
        when (lyrics) {
            null -> LyricsMessage(if (np == null) "Nothing is playing." else "Loading lyrics…")
            Lyrics.NotFound -> LyricsMessage("Lyrics aren't available for this song.")
            Lyrics.Instrumental -> LyricsMessage("♪  Instrumental")
            is Lyrics.Plain -> PlainLyrics(lyrics.lines)
            is Lyrics.Synced -> key(lyrics) { SyncedLyrics(lyrics.lines, np, active, onSeek) }
        }
    }
}

@Composable
private fun BoxScope.LyricsMessage(text: String) {
    Text(
        text,
        style = Type.Title3,
        color = Color.White.copy(alpha = 0.55f),
        textAlign = TextAlign.Center,
        modifier = Modifier.align(Alignment.Center).padding(bottom = 60.dp),
    )
}

private val LyricStyle = TextStyle(fontSize = 29.sp, fontWeight = FontWeight.Bold, lineHeight = 35.sp, letterSpacing = (-0.5).sp)

/** Fades lyrics out at the top and bottom edges. */
private fun Modifier.edgeFade(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.07f to Color.Black,
                0.82f to Color.Black,
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }

@Composable
private fun PlainLyrics(lines: List<String>) {
    LazyColumn(Modifier.fillMaxSize().edgeFade(), contentPadding = PaddingValues(top = 16.dp, bottom = 120.dp)) {
        itemsIndexed(lines) { _, line ->
            Text(
                line,
                style = LyricStyle.copy(fontSize = 24.sp, lineHeight = 31.sp),
                color = Color.White.copy(alpha = if (line.isBlank()) 0f else 0.85f),
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun SyncedLyrics(lines: List<LyricLine>, np: NowPlaying?, active: Boolean, onSeek: (Long) -> Unit) {
    val now = rememberClock(active && np != null && !np.paused, intervalMs = 100)
    // Small lead so a line lights up as it's sung, not after.
    val position = (np?.positionAt(now) ?: 0L) + 180
    val active = remember(lines, position) {
        var lo = 0
        var hi = lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (lines[mid].timeMs <= position) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        ans
    }

    val listState = rememberLazyListState()
    var autoScrolling by remember { mutableStateOf(false) }
    var userScrolledAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling && !autoScrolling) userScrolledAt = SystemClock.elapsedRealtime()
        }
    }
    val userBrowsing = SystemClock.elapsedRealtime() - userScrolledAt < 3500

    // Glide the active line to ~22% from the top with a soft, critically damped spring.
    LaunchedEffect(active) {
        if (active < 0 || SystemClock.elapsedRealtime() - userScrolledAt < 3500) return@LaunchedEffect
        val viewport = listState.layoutInfo.viewportSize.height
        val anchor = (viewport * 0.22f).toInt()
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == active }
        autoScrolling = true
        try {
            if (info != null) {
                listState.animateScrollBy((info.offset - anchor).toFloat(), spring(dampingRatio = 1f, stiffness = 80f))
            } else {
                listState.scrollToItem(active, -anchor)
            }
        } finally {
            autoScrolling = false
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().edgeFade(),
        contentPadding = PaddingValues(top = 24.dp, bottom = 320.dp),
    ) {
        itemsIndexed(lines, key = { i, l -> "$i@${l.timeMs}" }) { i, line ->
            val isActive = i == active
            val target = when {
                isActive -> 1f
                userBrowsing -> 0.6f
                else -> 0.32f
            }
            val alpha by animateFloatAsState(target, tween(450), label = "lyricAlpha")
            val scale by animateFloatAsState(if (isActive) 1f else 0.965f, spring(dampingRatio = 1f, stiffness = 220f), label = "lyricScale")
            val blur by animateDpAsState(
                if (isActive || userBrowsing || kotlin.math.abs(i - active) > 6) 0.dp else 1.6.dp,
                tween(450),
                label = "lyricBlur",
            )
            Text(
                line.text.ifEmpty { "•  •  •" },
                style = LyricStyle,
                color = Color.White,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        this.alpha = alpha
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .then(if (blur > 0.dp) Modifier.blur(blur, BlurredEdgeTreatment.Unbounded) else Modifier)
                    .pressable(scaleTo = 0.97f) { onSeek(line.timeMs) }
                    .padding(vertical = 11.dp),
            )
        }
    }
}

@Composable
private fun TitleRow(
    np: NowPlaying?,
    face: TrackFace?,
    skipDir: () -> Int,
    geometry: ArtGeometry,
    onArtist: (String, String) -> Unit,
    onAdd: () -> Unit,
    addButton: Array<LayoutCoordinates?>,
    addHidden: () -> Boolean,
) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        AnimatedContent(
            targetState = face,
            contentKey = { it?.uri },
            // Same direction as the cover, a shorter throw (the text isn't clipped).
            transitionSpec = { trackSlide(skipDir()) { w -> w / 3 } },
            label = "title",
            modifier = Modifier.weight(1f),
        ) { f ->
            val title = f?.title ?: "Not Playing"
            val artist = f?.artist.orEmpty()
            Column {
                Text(
                    title,
                    style = Type.Title3.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    modifier = Modifier.sharedPart(geometry, "title").basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2500),
                )
                Text(
                    artistLine(np, artist, onArtist),
                    style = Type.Title3.copy(fontWeight = FontWeight.Normal),
                    color = Color.White.copy(alpha = 0.6f),
                    maxLines = 1,
                    modifier = Modifier.sharedPart(geometry, "artist").basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 2500),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        val shareUrl = np?.uri?.let { spotifyLink(it) }
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
                .graphicsLayer { alpha = if (shareUrl != null) 1f else 0.4f }
                .pressable(enabled = shareUrl != null, scaleTo = 0.85f) {
                    val n = np ?: return@pressable
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TITLE, n.title)
                        putExtra(Intent.EXTRA_TEXT, "${n.title} · ${n.artist}\n$shareUrl")
                    }
                    context.startActivity(Intent.createChooser(send, "Share song"))
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.IosShare, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        // Add to a playlist or Liked Songs. The panel grows out of this button (it hides meanwhile).
        val canAdd = np?.uri?.startsWith("spotify:track:") == true
        Box(
            Modifier
                .size(34.dp)
                .onGloballyPositioned { addButton[0] = it }
                .graphicsLayer { alpha = if (addHidden()) 0f else if (canAdd) 1f else 0.4f }
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f))
                .pressable(enabled = canAdd, scaleTo = 0.85f, onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add to playlist", tint = Color.White, modifier = Modifier.size(21.dp))
        }
    }
}

/** open.spotify.com link for a track or episode (local files can't be shared). */
internal fun spotifyLink(uri: String): String? {
    val parts = uri.split(':')
    if (parts.size != 3 || parts[0] != "spotify" || parts[1] !in setOf("track", "episode")) return null
    return "https://open.spotify.com/${parts[1]}/${parts[2]}"
}

/** The track the cover and title are showing; lags the real track until its cover is loaded. */
@Immutable
data class TrackFace(val uri: String, val title: String, val artist: String, val album: String, val art: Artwork?) {
    val albumKey: String get() = MotionArtRepository.key(artist, album)
}

@Composable
private fun rememberTrackFace(np: NowPlaying?, art: Artwork?): TrackFace? {
    fun matching(n: NowPlaying, a: Artwork?) = a?.takeIf { n.imageUrl == null || it.key == n.imageUrl }
    var face by remember { mutableStateOf(np?.let { TrackFace(it.uri, it.title, it.artist, it.album, matching(it, art)) }) }
    LaunchedEffect(np?.uri, np?.title, np?.artist, np?.album, np?.imageUrl, art) {
        val n = np
        if (n == null) { face = null; return@LaunchedEffect }
        val a = matching(n, art)
        val cur = face
        if (cur != null && cur.uri == n.uri) {
            face = cur.copy(title = n.title, artist = n.artist, album = n.album, art = a ?: cur.art)
            return@LaunchedEffect
        }
        // New track: give its cover a moment to load (this effect restarts the moment it does),
        // so picture and title slide together instead of a blank square sliding in.
        if (a == null && cur != null && n.imageUrl != null) delay(450)
        face = TrackFace(n.uri, n.title, n.artist, n.album, a)
    }
    return face
}

private val SwipeSpring = spring<Float>(dampingRatio = 1f, stiffness = 420f)

/** Spotify-style track change: old slides out, new slides in, in the skip's direction. */
private fun trackSlide(dir: Int, distance: (Int) -> Int): ContentTransform {
    val move = spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = IntOffset.VisibilityThreshold)
    val grow = spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = 0.001f)
    return ContentTransform(
        targetContentEnter = slideInHorizontally(move) { dir * distance(it) } + fadeIn(tween(260, delayMillis = 40)) + scaleIn(grow, initialScale = 0.94f),
        initialContentExit = slideOutHorizontally(move) { -dir * distance(it) } + fadeOut(tween(220)) + scaleOut(grow, targetScale = 0.94f),
        sizeTransform = SizeTransform(clip = false),
    )
}

@Composable
private fun rememberClock(running: Boolean, intervalMs: Long = 200): Long {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(running) {
        now = SystemClock.elapsedRealtime()
        while (running) {
            delay(intervalMs)
            now = SystemClock.elapsedRealtime()
        }
    }
    return now
}

@Composable
private fun Progress(np: NowPlaying?, active: Boolean, onSeek: (Long) -> Unit) {
    val now = rememberClock(active && np != null && !np.paused)
    val duration = np?.durationMs ?: 0L
    val position = np?.positionAt(now) ?: 0L
    GlassSlider(
        value = if (duration > 0) position.toFloat() / duration else 0f,
        enabled = np?.canSeek == true && duration > 0,
        onCommit = { onSeek((it * duration).toLong()) },
    ) { dragValue ->
        val shown = dragValue?.let { (it * duration).toLong() } ?: position
        Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(format(shown), style = Type.Caption, color = Color.White.copy(alpha = if (dragValue != null) 0.9f else 0.5f))
            Spacer(Modifier.weight(1f))
            Text("-" + format((duration - shown).coerceAtLeast(0)), style = Type.Caption, color = Color.White.copy(alpha = if (dragValue != null) 0.9f else 0.5f))
        }
    }
}

/**
 * Thin track that thickens and stretches slightly while dragged, then springs back.
 * [footer] receives the in-progress drag value (or null).
 */
@Composable
fun GlassSlider(
    value: Float,
    enabled: Boolean,
    onCommit: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onChange: ((Float) -> Unit)? = null,
    footer: @Composable (Float?) -> Unit = {},
) {
    var dragValue by remember { mutableStateOf<Float?>(null) }
    var width by remember { mutableFloatStateOf(1f) }
    val active = dragValue != null
    val trackHeight by animateDpAsState(if (active) 12.dp else 6.dp, Motion.bouncy(), label = "h")
    val stretch by animateFloatAsState(if (active) 1.025f else 1f, Motion.bouncy(), label = "stretch")
    val fillAlpha by animateFloatAsState(if (active) 1f else 0.62f, Motion.smooth(), label = "fill")
    val shown = (dragValue ?: value).coerceIn(0f, 1f)

    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(26.dp)
                .onSizeChanged { width = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { dragValue = (it.x / width).coerceIn(0f, 1f) },
                        onDragEnd = { dragValue?.let(onCommit); dragValue = null },
                        onDragCancel = { dragValue = null },
                    ) { change, dx ->
                        change.consume()
                        val v = ((dragValue ?: 0f) + dx / width).coerceIn(0f, 1f)
                        dragValue = v
                        onChange?.invoke(v)
                    }
                }
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { onCommit((it.x / width).coerceIn(0f, 1f)) }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .graphicsLayer { scaleX = stretch }
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.22f)),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(shown)
                        .background(Color.White.copy(alpha = fillAlpha)),
                )
            }
        }
        footer(dragValue)
    }
}

@Composable
private fun Transport(np: NowPlaying?, remote: RemoteController, geometry: ArtGeometry) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TransportButton(enabled = np?.canPrev != false, onClick = remote::previous) {
            Icon(Icons.Rounded.FastRewind, "Previous", Modifier.size(46.dp))
        }
        TransportButton(size = 84, enabled = np != null, onClick = remote::togglePlay) {
            AnimatedContent(
                targetState = np?.paused != false,
                transitionSpec = {
                    (scaleIn(Motion.bouncy(), initialScale = 0.5f) + fadeIn(tween(120)))
                        .togetherWith(scaleOut(tween(140), targetScale = 0.5f) + fadeOut(tween(100)))
                },
                label = "playPause",
            ) { paused ->
                Icon(
                    if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    if (paused) "Play" else "Pause",
                    Modifier.sharedPart(geometry, "play").size(62.dp),
                )
            }
        }
        TransportButton(enabled = np?.canNext != false, onClick = remote::next) {
            Icon(Icons.Rounded.FastForward, "Next", Modifier.sharedPart(geometry, "next").size(46.dp))
        }
    }
}

/** Transport button: shrinks and shows a soft circular glass highlight while pressed. */
@Composable
private fun TransportButton(
    size: Int = 72,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.84f else 1f, Motion.press(), label = "s")
    val halo by animateFloatAsState(if (pressed) 0.16f else 0f, if (pressed) tween(60) else tween(380), label = "halo")
    Box(
        Modifier
            .size(size.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.35f }
            .clip(CircleShape)
            .background(Color.White.copy(alpha = halo))
            .clickable(interaction, indication = null, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** System media volume (Spotify plays on this phone, so this is the playback volume). */
@Composable
private fun VolumeSlider(active: Boolean) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = remember { audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }
    var level by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    // Follow hardware volume buttons.
    LaunchedEffect(active) {
        while (active) {
            delay(400)
            if (!dragging) level = audio.getStreamVolume(AudioManager.STREAM_MUSIC) / max.toFloat()
        }
    }
    fun apply(v: Float) {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).roundToInt(), 0)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Rounded.VolumeDown, null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(18.dp))
        GlassSlider(
            value = level,
            enabled = true,
            onCommit = { level = it; apply(it); dragging = false },
            onChange = { dragging = true; level = it; apply(it) },
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
        )
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun BottomControls(np: NowPlaying?, remote: RemoteController, active: Boolean, lyricsOn: Boolean, onLyrics: () -> Unit) {
    // Lyrics on the left, the device in the middle, playback modes on the right.
    Box(Modifier.fillMaxWidth()) {
        ToggleChip(active = lyricsOn, enabled = true, onClick = onLyrics) {
            Icon(Icons.Rounded.Lyrics, "Lyrics", Modifier.size(22.dp))
        }
        OutputButton(remote, active, Modifier.align(Alignment.TopCenter))
        Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ToggleChip(active = np?.shuffle == true, enabled = np != null, onClick = remote::toggleShuffle) {
                Icon(Icons.Rounded.Shuffle, "Shuffle", Modifier.size(22.dp))
            }
            ToggleChip(active = (np?.repeatMode ?: 0) != 0, enabled = np != null, onClick = remote::cycleRepeat) {
                Icon(if (np?.repeatMode == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat", Modifier.size(22.dp))
            }
        }
    }
}

/** What the music is playing on, with its name below. Tap to switch devices. */
@Composable
private fun OutputButton(remote: RemoteController, active: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val connect by remote.connectOutput.collectAsStateWithLifecycle()
    val here by produceState(AudioOutput.Phone, active) {
        if (active) audioOutputs(context).collect { value = it }
    }
    val output = connect ?: here
    Column(
        modifier.pressable(scaleTo = 0.9f) { openOutputSwitcher(context) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(32.dp), contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = output.kind,
                transitionSpec = {
                    (scaleIn(Motion.bouncy(), initialScale = 0.5f) + fadeIn(tween(120)))
                        .togetherWith(scaleOut(tween(140), targetScale = 0.5f) + fadeOut(tween(100)))
                },
                contentAlignment = Alignment.Center,
                label = "output",
            ) { kind ->
                CompositionLocalProvider(LocalContentColor provides Color.White.copy(alpha = if (output.name != null) 0.9f else 0.6f)) {
                    OutputIcon(kind, "Playing on ${output.name ?: "this phone"}. Change device")
                }
            }
        }
        // The line is always there, so nothing shifts when headphones connect.
        Text(
            output.name.orEmpty(),
            style = Type.Caption,
            color = Color.White.copy(alpha = 0.6f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp).widthIn(min = 64.dp, max = 220.dp),
        )
    }
}

@Composable
private fun ToggleChip(active: Boolean, enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    val bg by animateColorAsState(if (active) Color.White.copy(alpha = 0.9f) else Color.Transparent, Motion.smooth(), label = "chipBg")
    val fg by animateColorAsState(if (active) Color.Black.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.6f), Motion.smooth(), label = "chipFg")
    Box(
        Modifier
            .size(40.dp, 32.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(bg)
            .pressable(enabled = enabled, scaleTo = 0.85f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) { content() }
    }
}

/** Makes the artist name tappable: opens the artist's page. */
/**
 * The artist line with each name separately tappable: on a song with several artists, tapping a
 * name opens that artist's page. Falls back to plain text when there are no artist IDs (podcasts).
 */
@Composable
private fun artistLine(np: NowPlaying?, text: String, onArtist: (String, String) -> Unit): AnnotatedString {
    val artists = np?.artists.orEmpty()
    if (artists.isEmpty() || np?.artist != text) return AnnotatedString(text)
    val pressed = TextLinkStyles(pressedStyle = SpanStyle(color = Color.White))
    return buildAnnotatedString {
        artists.forEachIndexed { i, a ->
            if (i > 0) append(", ")
            withLink(LinkAnnotation.Clickable(a.id, pressed) { onArtist(a.id, a.name) }) { append(a.name) }
        }
    }
}

fun format(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
