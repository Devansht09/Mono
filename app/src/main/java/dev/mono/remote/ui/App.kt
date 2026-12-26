package dev.mono.remote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import dev.mono.remote.data.MotionArtRepository
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import dev.mono.remote.data.Collection
import dev.mono.remote.data.Connection
import dev.mono.remote.data.RemoteController
import dev.mono.remote.data.SpotifyApi
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Rounded.Home),
    Library("Library", Icons.Rounded.LibraryMusic),
    Search("Search", Icons.Rounded.Search),
}

enum class ShelfKind(val title: String) { Playlists("Playlists"), Albums("Albums") }

sealed interface Route {
    val id: String
    val title: String

    data object Root : Route {
        override val id = "root"
        override val title = ""
    }

    data class Shelf(val kind: ShelfKind) : Route {
        override val id get() = "shelf-$kind"
        override val title get() = kind.title
    }

    data class Detail(val collection: Collection) : Route {
        override val id get() = "detail-${collection.uri}-${collection.id}"
        override val title get() = collection.title
    }

    data class Artist(val artistId: String, val name: String) : Route {
        override val id get() = "artist-$artistId"
        override val title get() = name
    }

    data object Downloads : Route {
        override val id = "downloads"
        override val title = "Downloads"
    }
}

private data class NavKey(val tab: Tab, val depth: Int, val route: Route) {
    val saveKey get() = "${tab.name}/$depth/${route.id}"
}

private val PushSpring = spring(dampingRatio = 1f, stiffness = 380f, visibilityThreshold = IntOffset(1, 1))

/** Where the mini player's artwork sits on screen (root coordinates). */
@Stable
class MiniArtAnchor {
    var rect by mutableStateOf(Rect.Zero)
    /** The whole mini-player pill, which the full player morphs into. */
    var pill by mutableStateOf(Rect.Zero)
    /** The pill's shared elements (title, artist, play, next) in root coordinates. */
    val parts = HashMap<String, Rect>()
}

/**
 * The player's morph between the mini-player pill (t = 0) and full screen (t = 1): the surface
 * rectangle, its corner radius, and the transform applied to the player's contents.
 */
private object Morph {
    fun surface(t: Float, pill: Rect, w: Float, h: Float): Rect {
        val p = if (pill.isEmpty) Rect(0f, h - 1f, w, h) else pill
        return lerp(p, Rect(0f, 0f, w, h), t)
    }

    /**
     * The player's layout is a rigid miniature of itself (never squashed) that always fits
     * inside the morphing surface, centred in it: so every element stays on screen and has a
     * real place to travel from / to.
     */
    fun contentScale(surface: Rect, w: Float, h: Float) =
        minOf(surface.width / w, surface.height / h).coerceAtLeast(0.001f)

    fun contentOrigin(surface: Rect, w: Float, h: Float): Offset {
        val k = contentScale(surface, w, h)
        return Offset(surface.left + (surface.width - w * k) / 2f, surface.top + (surface.height - h * k) / 2f)
    }

    /** Player-only parts (scrubber, volume, header) — nothing in the pill to become. */
    fun contentAlpha(t: Float): Float {
        val x = ((t - 0.25f) / 0.6f).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** The glass pill becomes the player's backdrop over the first stretch. */
    fun surfaceAlpha(t: Float): Float {
        val x = (t / 0.3f).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** Maps a rect in full-screen player coordinates to where it is drawn on the surface. */
    fun mapContent(r: Rect, surface: Rect, w: Float, h: Float): Rect {
        val k = contentScale(surface, w, h)
        val o = contentOrigin(surface, w, h)
        return Rect(o.x + r.left * k, o.y + r.top * k, o.x + r.right * k, o.y + r.bottom * k)
    }
}

/** A rounded rectangle at an arbitrary position inside the layer (used to clip the morphing surface). */
private class RoundRectAt(private val rect: Rect, private val radius: Float) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density,
    ) = androidx.compose.ui.graphics.Outline.Rounded(
        androidx.compose.ui.geometry.RoundRect(rect, androidx.compose.ui.geometry.CornerRadius(radius)),
    )
}

@Composable
fun MonoApp(
    api: SpotifyApi,
    remote: RemoteController,
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    onLogout: () -> Unit,
) {
    val p = LocalPalette.current
    val haze = rememberHazeState()
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val stacks = remember { Tab.entries.associateWith { mutableStateListOf<Route>(Route.Root) } }
    var settingsOpen by remember { mutableStateOf(false) }
    val holder = rememberSaveableStateHolder()
    val stack = stacks.getValue(tab)

    // ---- Player sheet: one number drives everything (0 = mini player, 1 = full screen).
    // Bounded: a spring can't overshoot past closed/open (negative corner radii would crash).
    val sheet = remember { Animatable(0f).apply { updateBounds(0f, 1f) } }
    var screenHeight by remember { mutableFloatStateOf(1f) }
    var screenWidth by remember { mutableFloatStateOf(1f) }
    var playerMounted by remember { mutableStateOf(false) } // built on first open, then kept warm
    val playerVisible by remember { derivedStateOf { sheet.value > 0.001f } }
    val playerOpen = sheet.targetValue > 0.5f
    val miniAnchor = remember { MiniArtAnchor() }
    val artGeometry = remember { ArtGeometry().also { g -> g.sheetProgress = { sheet.value } } }
    val sheetSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 300f)

    fun settleSheet(open: Boolean, velocityPxPerSec: Float = 0f) {
        if (open) playerMounted = true
        if (sheet.value >= 0.999f) artGeometry.captureVideo()
        scope.launch {
            sheet.animateTo(if (open) 1f else 0f, sheetSpring, initialVelocity = -velocityPxPerSec / screenHeight)
        }
    }
    fun dragSheet(dy: Float) {
        playerMounted = true
        if (sheet.value >= 0.999f) artGeometry.captureVideo()
        scope.launch { sheet.snapTo((sheet.value - dy / screenHeight).coerceIn(0f, 1f)) }
    }
    fun endDrag(velocityY: Float) {
        val open = when {
            velocityY < -900f -> true
            velocityY > 900f -> false
            else -> sheet.value > 0.5f
        }
        settleSheet(open, velocityY)
    }

    BackHandler(enabled = playerOpen || settingsOpen || stack.size > 1) {
        when {
            settingsOpen -> settingsOpen = false
            playerOpen -> settleSheet(false)
            else -> stack.removeAt(stack.lastIndex)
        }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Tabs stay alive once visited (like a native tab bar): switching never rebuilds a screen.
    val visited = remember { mutableStateListOf(tab) }
    if (tab !in visited) visited.add(tab)
    val currentTab by rememberUpdatedState(tab)
    // Bumped when Search is tapped while already open: focuses the search field.
    var searchFocusTick by remember { mutableIntStateOf(0) }
    val origins = remember { Tab.entries.associateWith { HashMap<Int, TapOrigin.Origin>() } }
    val envs = remember(navBottom) {
        Tab.entries.associateWith { t ->
            val s = stacks.getValue(t)
            ScreenEnv(
                api = api,
                remote = remote,
                haze = haze,
                bottomPadding = navBottom + 150.dp,
                push = { route ->
                    // Opened from a tapped cover? Expand out of it; otherwise a normal push.
                    val from = TapOrigin.take()
                    val depth = s.size + 1
                    if (from != null && route is Route.Detail) origins.getValue(t)[depth] = from
                    else origins.getValue(t).remove(depth)
                    s.add(route)
                },
                pop = { if (s.size > 1) s.removeAt(s.lastIndex) },
                openSettings = { settingsOpen = true },
                isVisible = { currentTab == t },
                searchFocusTick = { searchFocusTick },
            )
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged {
                screenHeight = it.height.toFloat().coerceAtLeast(1f)
                screenWidth = it.width.toFloat().coerceAtLeast(1f)
            },
    ) {
        // ---- App content: recedes like a card while the player is up (transform only: cheap).
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = sheet.value
                    val s = lerp(1f, 0.93f, t)
                    scaleX = s
                    scaleY = s
                    shape = RoundedCornerShape(lerp(0f, 26f, t).dp)
                    clip = t > 0.001f
                }
                .background(p.bg),
        ) {
            visited.forEach { t ->
                key(t) {
                    val selected = t == tab
                    // New tab fades in quickly; the old one disappears at once (no double drawing).
                    val alpha by animateFloatAsState(
                        if (selected) 1f else 0f,
                        if (selected) tween(150) else snap(),
                        label = "tab",
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .zIndex(if (selected) 1f else 0f)
                            .graphicsLayer { this.alpha = alpha },
                    ) {
                        TabHost(t, stacks.getValue(t), holder, envs.getValue(t), origins.getValue(t))
                    }
                }
            }
            // Dim (a flat scrim is far cheaper than fading the whole layer).
            if (playerVisible) {
                Box(Modifier.fillMaxSize().zIndex(2f).graphicsLayer { alpha = sheet.value * 0.55f }.background(Color.Black))
            }
        }

        // ---- Floating chrome: mini player + tab bar
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, bottom = navBottom + 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MiniPlayer(
                remote = remote,
                haze = haze,
                anchor = miniAnchor,
                progress = { sheet.value },
                onOpen = { settleSheet(true) },
                onDrag = ::dragSheet,
                onDragEnd = ::endDrag,
            )
            TabBar(
                tab = tab,
                haze = haze,
                onSelect = { t ->
                    if (t == tab) {
                        // Tap the active tab again: pop to its root (and, on Search, start typing).
                        val s = stacks.getValue(t)
                        while (s.size > 1) s.removeAt(s.lastIndex)
                        if (t == Tab.Search) searchFocusTick++
                    } else {
                        tab = t
                    }
                },
            )
        }

        ConnectionBanner(remote, haze, Modifier.align(Alignment.TopCenter))

        // ---- Full player: composed once, then morphed (GPU transforms + clip only).
        if (playerMounted) {
            // The pill's glass, stretched to the morphing surface. At 0 it *is* the mini player
            // (same rect, radius, material); the player's backdrop then slowly takes over on top,
            // so one continuous shape grows out of the pill and shrinks back into it.
            val density = LocalDensity.current
            val morphShape = remember {
                object : androidx.compose.ui.graphics.Shape {
                    override fun createOutline(
                        size: androidx.compose.ui.geometry.Size,
                        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                        density: androidx.compose.ui.unit.Density,
                    ): androidx.compose.ui.graphics.Outline {
                        val r = density.run { lerp(30.dp.toPx(), 40.dp.toPx(), sheet.value) }
                            .coerceAtMost(minOf(size.width, size.height) / 2f)
                        return androidx.compose.ui.graphics.Outline.Rounded(
                            androidx.compose.ui.geometry.RoundRect(Rect(Offset.Zero, size), androidx.compose.ui.geometry.CornerRadius(r)),
                        )
                    }
                }
            }
            Box(
                Modifier
                    .layout { measurable, c ->
                        val t = sheet.value
                        val r = Morph.surface(t, miniAnchor.pill, c.maxWidth.toFloat(), c.maxHeight.toFloat())
                        // Only needed while the backdrop is still see-through.
                        val show = t > 0.001f && Morph.surfaceAlpha(t) < 0.999f
                        val pl = measurable.measure(
                            if (show) androidx.compose.ui.unit.Constraints.fixed(r.width.roundToInt(), r.height.roundToInt())
                            else androidx.compose.ui.unit.Constraints.fixed(0, 0),
                        )
                        layout(c.maxWidth, c.maxHeight) { pl.place(r.left.roundToInt(), r.top.roundToInt()) }
                    }
                    .liquidGlass(haze, morphShape, p),
            )
            Box(
                Modifier
                    // While closed the player still sits in the tree (kept warm), and its scaled
                    // content lands right over the mini player, stealing taps. Park it off-screen
                    // for hit-testing until it starts opening (placement only: no recomposition).
                    .offset { if (sheet.value <= 0.001f) IntOffset(0, 100_000) else IntOffset.Zero }
                    .fillMaxSize()
                    .graphicsLayer {
                        val t = sheet.value
                        val r = Morph.surface(t, miniAnchor.pill, size.width, size.height)
                        // Fully hidden at t = 0: skipped by the renderer.
                        alpha = if (t <= 0.001f) 0f else 1f
                        val radius = if (t >= 0.999f) 0f else lerp(30.dp.toPx(), 40.dp.toPx(), t)
                        shape = RoundRectAt(r, radius)
                        clip = true
                    },
            ) {
                NowPlayingScreen(
                    remote = remote,
                    active = playerVisible,
                    progress = { sheet.value },
                    backdropAlpha = { Morph.surfaceAlpha(sheet.value) },
                    surface = { Morph.surface(sheet.value, miniAnchor.pill, screenWidth, screenHeight) },
                    foreground = {
                        val t = sheet.value
                        val r = Morph.surface(t, miniAnchor.pill, size.width, size.height)
                        val k = Morph.contentScale(r, size.width, size.height)
                        val o = Morph.contentOrigin(r, size.width, size.height)
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = k
                        scaleY = k
                        translationX = o.x
                        translationY = o.y
                        alpha = Morph.contentAlpha(t)
                    },
                    geometry = artGeometry,
                    onDrag = ::dragSheet,
                    onDragEnd = ::endDrag,
                    onDismiss = { settleSheet(false) },
                    onArtist = { id, name ->
                        settleSheet(false)
                        stacks.getValue(tab).add(Route.Artist(id, name))
                    },
                )
            }
            FlyingArtwork(remote, miniAnchor, artGeometry, progress = { sheet.value }, screenWidth = { screenWidth }, screenHeight = { screenHeight })
            FlyingParts(remote, miniAnchor, artGeometry, progress = { sheet.value }, screenWidth = { screenWidth }, screenHeight = { screenHeight })
        }

        SettingsSheet(
            open = settingsOpen,
            api = api,
            themeMode = themeMode,
            onThemeChange = onThemeChange,
            onLogout = { settingsOpen = false; onLogout() },
            onReconnect = { settingsOpen = false; remote.reconnectSpotify() },
            onClose = { settingsOpen = false },
        )

        // Hold-a-song menu: above everything, including the player.
        SongMenuOverlay(remote, haze)
    }
}

/**
 * While the sheet moves, the artwork is drawn here (above everything) and travels from the mini
 * player's thumbnail to the full-width cover. One picture throughout: its frame grows, and its
 * bottom edge dissolves as it opens. An animated cover flies as the frame it stopped on.
 */
@Composable
private fun FlyingArtwork(
    remote: RemoteController,
    mini: MiniArtAnchor,
    geometry: ArtGeometry,
    progress: () -> Float,
    screenWidth: () -> Float,
    screenHeight: () -> Float,
) {
    val art by remote.artwork.collectAsStateWithLifecycle()
    val np by remote.nowPlaying.collectAsStateWithLifecycle()
    val note = rememberVectorPainter(Icons.Rounded.MusicNote)
    val album = np?.let { MotionArtRepository.key(it.artist, it.album) }
    androidx.compose.foundation.Canvas(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val t = progress()
                alpha = if (t <= 0.001f || t >= 0.999f) 0f else 1f
                compositingStrategy = CompositingStrategy.Offscreen
            },
    ) {
        val t = progress()
        if (t <= 0.001f || t >= 0.999f || geometry.big.isEmpty || mini.rect.isEmpty) return@Canvas
        val lyrics = geometry.lyricsT()
        val surface = Morph.surface(t, mini.pill, screenWidth(), screenHeight())
        // Edge to edge on the morphing surface, whatever its width is right now.
        val coverTop = surface.top + geometry.big.top * t
        val cover = Rect(
            surface.left, coverTop, surface.right,
            // A tall cover only gets its extra height near the end, clear of the title before that.
            coverTop + surface.width * lerp(1f, geometry.big.height / geometry.big.width, t * t),
        )
        val thumb = Morph.mapContent(geometry.small, surface, screenWidth(), screenHeight())
        // Runs ahead of the sheet as it opens, so the cover soon spans its width.
        val grown = lerp(t, 1f - (1f - t) * (1f - t), t)
        // Moves relative to the surface, so it stays pinned to its top corner while it grows.
        val r = lerp(
            mini.rect.translate(-mini.pill.topLeft),
            lerp(cover, thumb, lyrics).translate(-surface.topLeft),
            grown,
        ).translate(surface.topLeft)
        val corner = lerp(mini.rect.width / 2f, geometry.smallCornerPx * lyrics, t)
        val bias = lerp(0.5f, lerp(CoverBias, 0.5f, lyrics), t)
        val outline = Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(r, androidx.compose.ui.geometry.CornerRadius(corner)))
        }
        clipPath(outline) {
            drawRect(Color(0xFF2C2C2E), r.topLeft, r.size)
            val a = art
            if (a != null) drawCropped(a.image, r, bias)
            else {
                val side = r.width * 0.35f
                translate(r.center.x - side / 2, r.center.y - side / 2) {
                    with(note) { draw(Size(side, side), alpha = 0.3f, colorFilter = ColorFilter.tint(Color.White)) }
                }
            }
            // One picture all the way; it only gives way to the still cover at thumbnail size.
            geometry.still?.takeIf { it.albumKey == album }?.let { drawCropped(it.image, r, bias, alpha = (t / 0.12f).coerceAtMost(1f)) }
        }
        coverEdges(r, grown * (1f - lyrics))
    }
}

/** Fills [r] with [image], keeping its proportions. [bias] 0.5 shows its middle, 0 its top. */
private fun DrawScope.drawCropped(image: ImageBitmap, r: Rect, bias: Float, alpha: Float = 1f) {
    val s = maxOf(r.width / image.width, r.height / image.height)
    translate(r.center.x - image.width * s / 2f, r.top + (r.height - image.height * s) * bias) {
        scale(s, pivot = Offset.Zero) { drawImage(image, alpha = alpha) }
    }
}

/** One page in a tab's stack, with its own enter/leave animation state. */
private class StackEntry(val key: NavKey, val origin: TapOrigin.Origin?, entered: Boolean) {
    /** 0 = not shown (at its origin cover / off to the right), 1 = fully shown. */
    val presence = Animatable(if (entered) 1f else 0f)
    /** How far the page above has covered this one (it settles back a little). */
    val covered = Animatable(0f)
    /** Whether the page covering this one is expanding out of a cover (vs. sliding in). */
    var coveredByExpand = false
    var leaving by mutableStateOf(false)
    /** The page's own header cover and the page itself (un-morphed coordinates). */
    var hero: LayoutCoordinates? = null
    var page: LayoutCoordinates? = null

    /** Where the header cover sits on the page, if it's on screen right now. */
    fun heroRect(): Rect? {
        val h = hero ?: return null
        val p = page ?: return null
        if (!h.isAttached || !p.isAttached) return null
        val r = p.localBoundingBoxOf(h, clipBounds = false)
        return r.takeIf { !it.isEmpty && it.bottom > 0f && it.top < p.size.height }
    }
}

/**
 * One tab's navigation stack. Pages underneath stay composed (just not drawn), so going back
 * is the exact reverse of going in: nothing reloads, nothing pops in. Opening from a cover
 * expands out of it; going back shrinks into the same cover.
 */
@Composable
private fun TabHost(
    tab: Tab,
    stack: SnapshotStateList<Route>,
    holder: SaveableStateHolder,
    env: ScreenEnv,
    origins: Map<Int, TapOrigin.Origin>,
) {
    val entries = remember {
        mutableStateListOf<StackEntry>().apply {
            stack.forEachIndexed { i, r -> add(StackEntry(NavKey(tab, i + 1, r), origins[i + 1], entered = true)) }
            dropLast(1).forEach { it.coveredByExpand = false }
        }
    }
    // Pages fully covered at start: mark them so they aren't drawn.
    LaunchedEffect(Unit) { entries.dropLast(1).forEach { it.covered.snapTo(1f) } }

    LaunchedEffect(Unit) {
        snapshotFlow { stack.toList() }.collect { routes ->
            val live = entries.filter { !it.leaving }
            var common = 0
            while (common < live.size && common < routes.size && live[common].key.route == routes[common]) common++
            val removed = live.drop(common)
            val added = routes.drop(common).mapIndexed { i, r ->
                val depth = common + i + 1
                StackEntry(NavKey(tab, depth, r), origins[depth], entered = false)
            }

            if (removed.isNotEmpty()) {
                val top = removed.last()
                removed.dropLast(1).forEach { entries.remove(it); holder.removeState(it.key.saveKey) }
                top.leaving = true
                val revealed = live.getOrNull(common - 1)
                if (revealed != null) launch { revealed.covered.animateTo(0f, BackSpec()) }
                launch {
                    top.presence.animateTo(0f, BackSpec())
                    entries.remove(top)
                    holder.removeState(top.key.saveKey)
                }
            }
            if (added.isNotEmpty()) {
                val below = entries.lastOrNull { !it.leaving }
                added.dropLast(1).forEach { it.presence.snapTo(1f); it.covered.snapTo(1f) }
                entries.addAll(added)
                val incoming = added.last()
                if (below != null) {
                    below.coveredByExpand = incoming.origin != null
                    launch { below.covered.animateTo(1f, ExpandSpec()) }
                }
                launch { incoming.presence.animateTo(1f, ExpandSpec()) }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        entries.forEach { e ->
            key(e.key.saveKey) {
                val screenEnv = remember(env, e) {
                    env.forScreen(isTop = { !e.leaving && stack.size == e.key.depth }, heroSink = { e.hero = it })
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val c = e.covered.value
                            if (c >= 0.999f) {
                                alpha = 0f // fully covered: kept alive, not drawn
                                return@graphicsLayer
                            }
                            val p = e.presence.value
                            val w = size.width
                            if (p < 0.999f && e.key.depth > 1) {
                                val from = e.origin?.rect
                                val hero = if (from != null) e.heroRect() else null
                                if (from != null && hero != null) {
                                    // Shared element: the page's own header cover *is* the tapped
                                    // cover at 0, and the window onto the page opens out from it.
                                    // Same picture in the same place throughout: nothing to fade.
                                    val t = p.coerceIn(0f, 1f)
                                    val full = Rect(0f, 0f, w, size.height)
                                    val clipR = lerp(hero, full, t)          // in page coordinates
                                    val shown = lerp(from, full, t)          // on screen
                                    val k = (shown.width / clipR.width).coerceAtLeast(0.01f)
                                    transformOrigin = TransformOrigin(0f, 0f)
                                    scaleX = k
                                    scaleY = k
                                    translationX = shown.left - clipR.left * k
                                    translationY = shown.top - clipR.top * k
                                    val corner = e.origin?.corner?.toPx() ?: 10.dp.toPx()
                                    shape = RoundRectAt(clipR, lerp(corner / k, 0f, t))
                                    clip = true
                                } else if (from != null) {
                                    // Header not on screen (scrolled away): the whole page shrinks.
                                    val t = p.coerceIn(0f, 1f)
                                    val r = lerp(from, Rect(0f, 0f, w, size.height), t)
                                    val k = (r.width / w).coerceAtLeast(0.01f)
                                    transformOrigin = TransformOrigin(0f, 0f)
                                    scaleX = k
                                    scaleY = k
                                    translationX = r.left
                                    translationY = r.top
                                    val corner = e.origin?.corner?.toPx() ?: 10.dp.toPx()
                                    shape = RoundRectAt(Rect(0f, 0f, w, r.height / k), lerp(corner, 0f, t) / k)
                                    clip = true
                                } else {
                                    translationX = (1f - p) * w
                                    shadowElevation = 16.dp.toPx() * p
                                }
                            } else if (c > 0.001f) {
                                // Underneath: settles back as the new page arrives.
                                if (e.coveredByExpand) {
                                    val s = lerp(1f, 0.94f, c)
                                    scaleX = s
                                    scaleY = s
                                    alpha = lerp(1f, 0.45f, c)
                                } else {
                                    translationX = -w / 4f * c
                                    alpha = lerp(1f, 0.6f, c)
                                }
                            }
                        }
                        // Claims every touch on this page, so taps never fall through to the
                        // (invisible) page underneath.
                        .onGloballyPositioned { e.page = it }
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
                        .background(LocalPalette.current.bg),
                ) {
                    holder.SaveableStateProvider(e.key.saveKey) {
                        val parentTitle = stack.getOrNull(e.key.depth - 2)
                            ?.let { if (it is Route.Root) e.key.tab.label else it.title } ?: e.key.tab.label
                        RouteContent(e.key, screenEnv, parentTitle)
                    }
                    // The cover itself, on top of the page while it's small: the page grows out
                    // of the real artwork and shrinks back into exactly it (no flash at the end).
                    val o = e.origin
                    if (o != null) {
                        Art(
                            o.imageUrl,
                            Modifier
                                .fillMaxWidth()
                                .aspectRatio(o.rect.width / o.rect.height.coerceAtLeast(1f))
                                .graphicsLayer {
                                    // Only for the fallback (header scrolled away); otherwise the
                                    // page's own cover does the job.
                                    if (e.heroRect() != null) { alpha = 0f; return@graphicsLayer }
                                    val t = e.presence.value
                                    val x = (1f - t / 0.4f).coerceIn(0f, 1f)
                                    alpha = x * x * (3f - 2f * x)
                                },
                            corner = 0.dp,
                            liked = o.liked,
                        )
                    }
                }
            }
        }
    }
}

/** Container-transform spring: quick to leave, soft to land. */
private fun <T> ExpandSpec() = spring<T>(dampingRatio = 0.9f, stiffness = 260f)

/** Going back: the same motion in reverse, a touch quicker. */
private fun <T> BackSpec() = spring<T>(dampingRatio = 0.92f, stiffness = 320f)

@Composable
private fun RouteContent(key: NavKey, env: ScreenEnv, parentTitle: String) {
    when (val r = key.route) {
        Route.Root -> when (key.tab) {
            Tab.Home -> HomeScreen(env)
            Tab.Library -> LibraryScreen(env)
            Tab.Search -> SearchScreen(env)
        }
        is Route.Shelf -> ShelfScreen(env, r.kind, parentTitle)
        is Route.Detail -> DetailScreen(env, r.collection, parentTitle)
        is Route.Artist -> ArtistScreen(env, r.artistId, r.name, parentTitle)
        Route.Downloads -> DownloadsScreen(env, parentTitle)
    }
}

// ------------------------------------------------------------------ mini player

@Composable
private fun MiniPlayer(
    remote: RemoteController,
    haze: HazeState,
    anchor: MiniArtAnchor,
    progress: () -> Float,
    onOpen: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
) {
    val p = LocalPalette.current
    val np by remote.nowPlaying.collectAsStateWithLifecycle()
    val art by remote.artwork.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(30.dp)

    Box(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .onGloballyPositioned { anchor.pill = it.boundsInRoot() }
            // While morphing, the surface above *is* the pill (same glass), so hide this one.
            .graphicsLayer { alpha = if (progress() > 0.001f) 0f else 1f }
            .pointerInput(Unit) {
                // Swipe up to open, following the finger.
                val tracker = VelocityTracker()
                var travelled = 0f
                detectVerticalDragGestures(
                    onDragStart = { tracker.resetTracking(); travelled = 0f },
                    onDragEnd = { onDragEnd(tracker.calculateVelocity().y) },
                    onDragCancel = { onDragEnd(0f) },
                ) { change, dy ->
                    change.consume()
                    travelled += dy
                    tracker.addPosition(change.uptimeMillis, androidx.compose.ui.geometry.Offset(0f, travelled))
                    onDrag(dy)
                }
            }
            .pressable(scaleTo = 0.97f, onClick = onOpen),
    ) {
    Box(Modifier.matchParentSize().liquidGlass(haze, shape, p))
    Row(Modifier.fillMaxSize().padding(start = 8.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(44.dp)
                .onGloballyPositioned { anchor.rect = it.boundsInRoot() }
                .graphicsLayer { alpha = if (progress() > 0.001f) 0f else 1f }
                .clip(RoundedCornerShape(22.dp))
                .background(p.elevated),
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(art, animationSpec = tween(300), label = "miniArt") { a ->
                if (a != null) Image(a.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else Icon(Icons.Rounded.MusicNote, null, tint = p.secondary, modifier = Modifier.size(20.dp))
            }
        }
        AnimatedContent(
            targetState = np?.let { it.title to it.artist },
            transitionSpec = { fadeIn(tween(250, 50)) togetherWith fadeOut(tween(120)) },
            label = "miniTitle",
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
        ) { t ->
            Column {
                Text(
                    t?.first ?: "Not Playing",
                    style = Type.Subhead.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.miniPart(anchor, "title", progress),
                )
                if (t != null && t.second.isNotBlank()) {
                    Text(
                        t.second,
                        style = Type.Footnote,
                        color = p.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.miniPart(anchor, "artist", progress),
                    )
                }
            }
        }
        GlyphButton(
            if (np?.paused == false) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            "Play or pause",
            Modifier.size(40.dp).miniPart(anchor, "play", progress, iconFraction = 30f / 40f),
            size = 30.dp,
            enabled = np != null,
            onClick = remote::togglePlay,
        )
        GlyphButton(Icons.Rounded.FastForward, "Next", Modifier.size(40.dp).miniPart(anchor, "next", progress, iconFraction = 28f / 40f), size = 28.dp, enabled = np?.canNext == true, onClick = remote::next)
    }
    }
}

/**
 * A pill element with a twin in the full player: its bounds are recorded (for icons, the
 * glyph's square inside the button) and it hides while the twin's overlay flies.
 */
private fun Modifier.miniPart(anchor: MiniArtAnchor, key: String, progress: () -> Float, iconFraction: Float = 1f) = this
    .onGloballyPositioned {
        val b = it.boundsInRoot()
        anchor.parts[key] = if (iconFraction == 1f) b else {
            val half = b.width * iconFraction / 2f
            Rect(b.center.x - half, b.center.y - half, b.center.x + half, b.center.y + half)
        }
    }
    .graphicsLayer { alpha = if (progress() > 0.001f) 0f else 1f }

/**
 * Title, artist, play and next fly between the pill and the player as single elements:
 * each overlay is the player's version laid out at full size, then uniformly scaled and moved
 * so that at 0 it sits exactly on the pill's element and at 1 on the player's (proportions
 * kept: text scales by line height, glyphs by size).
 */
@Composable
private fun FlyingParts(
    remote: RemoteController,
    mini: MiniArtAnchor,
    geometry: ArtGeometry,
    progress: () -> Float,
    screenWidth: () -> Float,
    screenHeight: () -> Float,
) {
    val np by remote.nowPlaying.collectAsStateWithLifecycle()
    val title = np?.title ?: "Not Playing"
    val artist = np?.artist.orEmpty()
    FlyingPart("title", mini, geometry, progress, screenWidth, screenHeight, isText = true) {
        Text(title, style = Type.Title3.copy(fontWeight = FontWeight.Bold), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
    if (artist.isNotBlank()) {
        FlyingPart("artist", mini, geometry, progress, screenWidth, screenHeight, isText = true) {
            Text(
                artist,
                style = Type.Title3.copy(fontWeight = FontWeight.Normal),
                color = Color.White.copy(alpha = 0.6f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    FlyingPart("play", mini, geometry, progress, screenWidth, screenHeight) {
        Icon(if (np?.paused == false) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.fillMaxSize())
    }
    FlyingPart("next", mini, geometry, progress, screenWidth, screenHeight) {
        Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun FlyingPart(
    key: String,
    mini: MiniArtAnchor,
    geometry: ArtGeometry,
    progress: () -> Float,
    screenWidth: () -> Float,
    screenHeight: () -> Float,
    isText: Boolean = false,
    content: @Composable () -> Unit,
) {
    val full = geometry.parts[key] ?: return
    Box(
        Modifier
            // Laid out at the player's full size, pinned to the root's top-left.
            .layout { measurable, _ ->
                val pl = measurable.measure(
                    androidx.compose.ui.unit.Constraints.fixed(
                        full.width.roundToInt().coerceAtLeast(1),
                        full.height.roundToInt().coerceAtLeast(1),
                    ),
                )
                layout(0, 0) { pl.place(0, 0) }
            }
            .graphicsLayer {
                val t = progress()
                val m = mini.parts[key]
                if (t <= 0.001f || t >= 0.999f || m == null || m.isEmpty) {
                    alpha = 0f
                    return@graphicsLayer
                }
                alpha = 1f
                val surface = Morph.surface(t, mini.pill, screenWidth(), screenHeight())
                val target = lerp(m, Morph.mapContent(full, surface, screenWidth(), screenHeight()), t)
                // Uniform scale only: text by line height, glyphs by size.
                val sc = if (isText) target.height / full.height else target.width / full.width
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = sc
                scaleY = sc
                translationX = target.left
                translationY = target.top
            }
            .then(
                if (isText) Modifier.drawWithContent {
                    // Text keeps its proportions, so trim its run to the width it's flying into.
                    val t = progress()
                    val m = mini.parts[key] ?: return@drawWithContent
                    val surface = Morph.surface(t, mini.pill, screenWidth(), screenHeight())
                    val target = lerp(m, Morph.mapContent(full, surface, screenWidth(), screenHeight()), t)
                    val sc = (target.height / full.height).coerceAtLeast(0.01f)
                    clipRect(right = target.width / sc) { this@drawWithContent.drawContent() }
                } else Modifier,
            ),
    ) { content() }
}

// ------------------------------------------------------------------ tab bar

@Composable
private fun TabBar(tab: Tab, haze: HazeState, onSelect: (Tab) -> Unit) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val pillTabs = listOf(Tab.Home, Tab.Library)
    Row(Modifier.fillMaxWidth().height(62.dp), verticalAlignment = Alignment.CenterVertically) {
        // Capsule with the main tabs and a sliding glass lens you can drag between tabs.
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxHeight(),
        ) {
            Box(Modifier.matchParentSize().liquidGlass(haze, RoundedCornerShape(31.dp), p))
            val itemWidth = maxWidth / pillTabs.size
            val itemPx = with(LocalDensity.current) { itemWidth.toPx() }
            val index = pillTabs.indexOf(tab)
            val position = remember { Animatable(index.coerceAtLeast(0).toFloat()) }
            var dragging by remember { mutableStateOf(false) }
            LaunchedEffect(index) {
                if (index >= 0 && !dragging) position.animateTo(index.toFloat(), spring(dampingRatio = 0.7f, stiffness = 360f))
            }
            val lift by animateFloatAsState(if (dragging) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 420f), label = "lift")
            // Liquid stretch: the lens elongates with speed, then settles.
            val stretch = 1f + (abs(position.velocity) * 0.06f).coerceAtMost(0.22f)
            val bubbleAlpha by animateFloatAsState(if (index >= 0 || dragging) 1f else 0f, Motion.smooth(), label = "bubble")
            val maxPos = (pillTabs.size - 1).toFloat()

            fun release() {
                dragging = false
                val target = position.value.roundToInt().coerceIn(0, pillTabs.lastIndex)
                onSelect(pillTabs[target])
                scope.launch { position.animateTo(target.toFloat(), spring(dampingRatio = 0.7f, stiffness = 360f)) }
            }

            Box(
                Modifier
                    .offset { IntOffset((position.value * itemPx).roundToInt(), 0) }
                    .width(itemWidth)
                    .fillMaxHeight()
                    .padding(5.dp)
                    .graphicsLayer {
                        val lifted = 1f + 0.14f * lift
                        scaleX = stretch * lifted
                        scaleY = lifted / stretch.coerceAtMost(1.08f)
                        alpha = bubbleAlpha
                        shadowElevation = 10.dp.toPx() * lift
                        shape = RoundedCornerShape(26.dp)
                        clip = true
                    }
                    .background(p.glassHighlight.copy(alpha = p.glassHighlight.alpha + 0.10f * lift))
                    .border(0.8.dp, Color.White.copy(alpha = 0.35f * lift), RoundedCornerShape(26.dp)),
            )
            val highlighted = if (dragging) position.value.roundToInt().coerceIn(0, pillTabs.lastIndex) else index
            Row(
                Modifier
                    .fillMaxSize()
                    .pointerInput(itemPx) {
                        detectHorizontalDragGestures(
                            onDragStart = { o ->
                                dragging = true
                                scope.launch { position.animateTo((o.x / itemPx - 0.5f).coerceIn(0f, maxPos), spring(1f, 900f)) }
                            },
                            onDragEnd = ::release,
                            onDragCancel = ::release,
                        ) { change, dx ->
                            change.consume()
                            // A little rubber band past the ends.
                            scope.launch { position.snapTo((position.value + dx / itemPx).coerceIn(-0.18f, maxPos + 0.18f)) }
                        }
                    },
            ) {
                pillTabs.forEachIndexed { i, t -> TabItem(t, selected = i == highlighted, Modifier.weight(1f)) { onSelect(t) } }
            }
        }
        Spacer(Modifier.width(12.dp))
        // Separate search orb
        val searchSelected = tab == Tab.Search
        val orbTint by animateColorAsState(if (searchSelected) Accent else Color.White, Motion.smooth(), label = "orb")
        GlassBox(
            haze,
            CircleShape,
            Modifier
                .size(62.dp)
                .pressable(scaleTo = 0.88f) { onSelect(Tab.Search) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Search, "Search", tint = orbTint, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun TabItem(t: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint by animateColorAsState(if (selected) Accent else Color.White, Motion.smooth(), label = "tint")
    val iconScale by animateFloatAsState(if (selected) 1.08f else 1f, Motion.bouncy(), label = "iconScale")
    Column(
        modifier.fillMaxHeight().pressable(scaleTo = 0.9f, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(t.icon, null, tint = tint, modifier = Modifier.size(25.dp).graphicsLayer { scaleX = iconScale; scaleY = iconScale })
        Text(t.label, style = Type.Caption, color = tint, modifier = Modifier.padding(top = 2.dp))
    }
}

// ------------------------------------------------------------------ connection banner

@Composable
private fun ConnectionBanner(remote: RemoteController, haze: HazeState, modifier: Modifier) {
    val conn by remote.connection.collectAsStateWithLifecycle()
    val hasAccess by remote.localAccess.collectAsStateWithLifecycle()
    val dismissed by remote.localPromptDismissed.collectAsStateWithLifecycle()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val failed = conn as? Connection.Failed
    // Without Notification access Mono only has Spotify's servers to go on, and they regularly
    // forget the phone while Spotify is open. Ask once; a failure message takes priority.
    val askAccess = failed == null && !hasAccess && !dismissed
    AnimatedVisibility(
        visible = failed != null || askAccess,
        enter = expandVertically(Motion.smooth()) + fadeIn(),
        exit = shrinkVertically(Motion.smooth()) + fadeOut(),
        modifier = modifier,
    ) {
        GlassBox(
            haze,
            RoundedCornerShape(22.dp),
            Modifier
                .padding(top = top + 50.dp, start = 16.dp, end = 16.dp)
                .pressable(scaleTo = 0.97f, onClick = if (askAccess) remote::openLocalAccessSettings else remote::retry),
            elevation = 14.dp,
            thick = true,
        ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (askAccess) {
                Column(Modifier.weight(1f)) {
                    Text("Always see what Spotify is playing", style = Type.Footnote.copy(fontWeight = FontWeight.SemiBold))
                    Text(
                        "Tap, then turn on Notification access for Mono. It only reads Spotify's player, never your notifications.",
                        style = Type.Footnote, color = Color.White.copy(alpha = 0.7f),
                    )
                }
                Icon(
                    Icons.Rounded.Close, "Not now", tint = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = 10.dp).size(20.dp)
                        .clickable(remember { MutableInteractionSource() }, indication = null, onClick = remote::dismissLocalAccessPrompt),
                )
            } else {
                Text(failed?.message ?: "", style = Type.Footnote, modifier = Modifier.weight(1f))
                Icon(Icons.Rounded.Refresh, "Retry", tint = Accent, modifier = Modifier.padding(start = 10.dp).size(20.dp))
            }
        }
        }
    }
}
