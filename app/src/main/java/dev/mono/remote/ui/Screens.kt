package dev.mono.remote.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import android.os.SystemClock
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.HazeInputScale
import androidx.compose.foundation.layout.offset
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.mono.remote.data.ArtistInfo
import dev.mono.remote.data.AuthExpired
import dev.mono.remote.data.Collection
import dev.mono.remote.data.Kind
import dev.mono.remote.data.RemoteController
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.border
import dev.mono.remote.data.SearchResults
import dev.mono.remote.data.Song
import dev.mono.remote.data.SpotifyApi
import kotlinx.coroutines.delay

// ------------------------------------------------------------------ loading helpers

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Err(val message: String) : Load<Nothing>
}

@Composable
fun <T> rememberLoad(api: SpotifyApi, vararg keys: Any?, block: suspend () -> T): State<Load<T>> =
    produceState<Load<T>>(Load.Loading, api.generation, *keys) {
        value = try {
            Load.Ok(block())
        } catch (_: AuthExpired) {
            Load.Loading
        } catch (e: Exception) {
            Load.Err(e.message ?: "Something went wrong")
        }
    }

/** Everything a screen needs from the app shell. */
@Stable
class ScreenEnv(
    val api: SpotifyApi,
    val remote: RemoteController,
    val haze: HazeState,
    val bottomPadding: Dp,
    val push: (Route) -> Unit,
    val pop: () -> Unit,
    val openSettings: () -> Unit,
    /** Whether this screen's tab is on screen (only visible content feeds the glass blur). */
    val isVisible: () -> Boolean = { true },
    /** Changes when the user asks to start typing in Search. */
    val searchFocusTick: () -> Int = { 0 },
    /** Receives the page's header cover (it morphs to/from the cover that opened the page). */
    val heroSink: (LayoutCoordinates?) -> Unit = {},
) {
    /** Same env for one screen in the stack: only the top screen feeds the glass blur. */
    fun forScreen(isTop: () -> Boolean, heroSink: (LayoutCoordinates?) -> Unit) = ScreenEnv(
        api, remote, haze, bottomPadding, push, pop, openSettings,
        isVisible = { isVisible() && isTop() },
        searchFocusTick = searchFocusTick,
        heroSink = heroSink,
    )
}

/**
 * The artwork that was just tapped, in root coordinates: a pushed playlist/album page expands
 * out of it (and shrinks back into it on the way back).
 */
object TapOrigin {
    /** The tapped cover: where it sits and what it shows (the page morphs to/from exactly it). */
    data class Origin(val rect: Rect, val imageUrl: String?, val liked: Boolean, val corner: Dp)

    private var origin: Origin? = null
    private var at = 0L
    fun mark(r: Rect?, imageUrl: String?, liked: Boolean = false, corner: Dp = 10.dp) {
        origin = r?.let { Origin(it, imageUrl, liked, corner) }
        at = SystemClock.uptimeMillis()
    }
    fun take(): Origin? = origin?.takeIf { SystemClock.uptimeMillis() - at < 500 && !it.rect.isEmpty }.also { origin = null }
}

/** Records this element's on-screen bounds into [ref] (read when it's tapped). */
private fun Modifier.boundsInto(ref: Array<Rect?>) = onGloballyPositioned { ref[0] = it.boundsInRoot() }

// ------------------------------------------------------------------ scaffold

/**
 * Large title that scrolls with content; once it's gone a compact glass bar with the small
 * title fades in on top, blurring the list beneath it.
 */
@Composable
fun TitledList(
    env: ScreenEnv,
    title: String,
    largeTitle: Boolean = true,
    backLabel: String? = null,
    collapseAfterItem: Int = 0,
    /** First item draws under the status bar (e.g. an artist photo). */
    heroHeader: Boolean = false,
    /** Fade the small centred title in once scrolled (off for pages whose header says it all). */
    compactTitle: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val p = LocalPalette.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val threshold = with(LocalDensity.current) { 44.dp.toPx() }
    val collapsed by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > collapseAfterItem ||
                (listState.firstVisibleItemIndex == collapseAfterItem && listState.firstVisibleItemScrollOffset > threshold)
        }
    }
    val barAlpha by animateFloatAsState(if (collapsed) 1f else 0f, tween(200), label = "bar")

    Box(Modifier.fillMaxSize().background(p.bg)) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().then(if (env.isVisible()) Modifier.hazeSource(env.haze) else Modifier),
            contentPadding = PaddingValues(top = if (heroHeader) 0.dp else top + 44.dp, bottom = env.bottomPadding),
        ) {
            if (largeTitle) {
                item(key = "__title") {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(title, style = Type.LargeTitle, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        trailing?.invoke()
                    }
                }
            }
            content()
        }

        // Top chrome: no bar, just a soft fade of the background so content dissolves under the
        // status bar. On large-title screens one title glides from top-left (large) to
        // top-centre (compact) as the list scrolls.
        val density = LocalDensity.current
        // The fade behind the status bar eases in once the list passes a small threshold.
        val glideAt = with(density) { 28.dp.toPx() }
        val docked by remember {
            derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > glideAt }
        }
        val glide = animateFloatAsState(
            if (docked) 1f else 0f,
            tween(560, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)),
            label = "titleGlide",
        )
        val collapse: () -> Float = { if (largeTitle) glide.value else barAlpha }
        // Scroll edge: the list frosts as it slides under the status bar, the blur thinning out
        // downward instead of ending in a line, with a little shade for the title on top.
        Box(
            Modifier
                .fillMaxWidth()
                .height(top + 72.dp)
                .graphicsLayer { alpha = if (largeTitle) collapse() else barAlpha }
                .hazeEffect(env.haze) {
                    backgroundColor = p.bg
                    inputScale = HazeInputScale.Auto
                    blurRadius = 20.dp
                    noiseFactor = 0f
                    tints = listOf(HazeTint(p.bg.copy(alpha = 0.45f)))
                    fallbackTint = HazeTint(p.bg.copy(alpha = 0.92f))
                    mask = Brush.verticalGradient(
                        0f to Color.Black,
                        0.55f to Color.Black,
                        1f to Color.Transparent,
                    )
                }
                .background(
                    Brush.verticalGradient(
                        0f to p.bg.copy(alpha = 0.55f),
                        0.5f to p.bg.copy(alpha = 0.2f),
                        1f to p.bg.copy(alpha = 0f),
                    ),
                ),
        )
        Box(Modifier.fillMaxWidth().height(top + 44.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = top).height(44.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (backLabel != null) {
                    // A floating glass button, like the system's own back button.
                    GlassBox(
                        env.haze,
                        CircleShape,
                        Modifier.padding(start = 6.dp).size(40.dp).pressable(scaleTo = 0.88f, onClick = env.pop),
                        elevation = 10.dp,
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.ChevronLeft, "Back to $backLabel", tint = Color.White, modifier = Modifier.size(30.dp).offset(x = (-1).dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                if (!largeTitle) trailing?.invoke()
            }
            if (!largeTitle && compactTitle) {
                Text(
                    title,
                    style = Type.Headline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 96.dp)
                        .height(44.dp)
                        .padding(top = 11.dp)
                        .graphicsLayer { alpha = barAlpha },
                )
            }
        }
    }
}

private fun Modifier.matchParentSizeCompat() = this.fillMaxSize()

@Composable
private fun SectionHeader(text: String, onMore: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onMore != null) Modifier.pressable(scaleTo = 0.98f, onClick = onMore) else Modifier)
            .padding(start = 20.dp, end = 16.dp, top = 22.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = Type.Title2)
        if (onMore != null) {
            Icon(Icons.Rounded.ChevronRight, null, tint = LocalPalette.current.secondary, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun <T> LoadSwitch(load: Load<T>, skeleton: @Composable () -> Unit, content: @Composable (T) -> Unit) {
    when (load) {
        is Load.Loading -> skeleton()
        is Load.Err -> Text(
            load.message,
            style = Type.Footnote,
            color = LocalPalette.current.secondary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        )
        is Load.Ok -> content(load.value)
    }
}

@Composable
private fun shimmerAlpha(): Float {
    val t = rememberInfiniteTransition(label = "shimmer")
    val a by t.animateFloat(0.45f, 0.9f, infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    return a
}

@Composable
private fun CardRowSkeleton(size: Dp = 156.dp) {
    val a = shimmerAlpha()
    val p = LocalPalette.current
    Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        repeat(3) {
            Column {
                Box(Modifier.size(size).graphicsLayer { alpha = a }.clip(RoundedCornerShape(10.dp)).background(p.elevated))
                Box(Modifier.padding(top = 8.dp).size(size * 0.7f, 12.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(p.elevated))
            }
        }
    }
}

@Composable
private fun ListSkeleton(rows: Int = 8) {
    val a = shimmerAlpha()
    val p = LocalPalette.current
    Column {
        repeat(rows) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).graphicsLayer { alpha = a }.clip(RoundedCornerShape(6.dp)).background(p.elevated))
                Column(Modifier.padding(start = 12.dp)) {
                    Box(Modifier.size(170.dp, 12.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(p.elevated))
                    Box(Modifier.padding(top = 8.dp).size(110.dp, 10.dp).graphicsLayer { alpha = a }.clip(CircleShape).background(p.elevated))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ cards & rows

@Composable
private fun Card(
    title: String, subtitle: String, url: String?, size: Dp = 156.dp, liked: Boolean = false,
    /** What a long press lifts out (playlists); null = tap only. */
    hold: (() -> HoldSubject?)? = null,
    onClick: () -> Unit,
) {
    val art = remember { arrayOfNulls<Rect>(1) }
    val tap = { TapOrigin.mark(art[0], url, liked); onClick() }
    Column(
        Modifier.width(size).then(
            if (hold != null) Modifier.holdPress(hold, HoldStyle.Tile(size), tap) else Modifier.pressable(scaleTo = 0.95f, onClick = tap),
        ),
    ) {
        Art(url, Modifier.size(size).boundsInto(art), corner = 10.dp, liked = liked)
        Text(title, style = Type.Footnote, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
        Text(subtitle, style = Type.Footnote, color = LocalPalette.current.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CollectionRow(c: Collection, hold: (() -> HoldSubject?)? = null, onClick: () -> Unit) {
    val p = LocalPalette.current
    val art = remember { arrayOfNulls<Rect>(1) }
    val tap = { TapOrigin.mark(art[0], c.imageUrl, c.kind == Kind.Liked, 6.dp); onClick() }
    Column(if (hold != null) Modifier.holdPress(hold, HoldStyle.Row, tap) else Modifier.rowPress(tap)) {
        Row(Modifier.padding(start = 20.dp, end = 14.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Art(c.imageUrl, Modifier.size(56.dp).boundsInto(art), corner = 6.dp, liked = c.kind == Kind.Liked)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(c.title, style = Type.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (c.subtitle.isNotBlank()) {
                    Text(c.subtitle, style = Type.Footnote, color = p.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = p.tertiary, modifier = Modifier.size(22.dp))
        }
        HorizontalDivider(Modifier.padding(start = 90.dp), thickness = 0.5.dp, color = p.separator)
    }
}

@Composable
private fun SongRow(song: Song, showArt: Boolean, env: ScreenEnv, onClick: () -> Unit) {
    val p = LocalPalette.current
    // Only these two small flows: rows don't redraw on every player status update.
    val currentUri by env.remote.currentUri.collectAsStateWithLifecycle()
    val playing by env.remote.isPlaying.collectAsStateWithLifecycle()
    val isCurrent = currentUri == song.uri
    // Tap plays; hold lifts the song out with Add to Playlist / Liked Songs / Share.
    Column(Modifier.songPress(SongRef(song.uri, song.title, song.artist, song.imageUrl), onClick)) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (showArt) {
                Box(contentAlignment = Alignment.Center) {
                    Art(song.imageUrl, Modifier.size(48.dp), corner = 6.dp)
                    if (isCurrent) {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                            PlayingBars(playing = playing, color = Color.White)
                        }
                    }
                }
            } else {
                Box(Modifier.width(26.dp), contentAlignment = Alignment.CenterStart) {
                    if (isCurrent) PlayingBars(playing = playing)
                    else Text("${song.index + 1}", style = Type.Subhead, color = p.secondary)
                }
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(song.title, style = Type.Body, color = if (isCurrent) Accent else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artist, style = Type.Footnote, color = p.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        HorizontalDivider(Modifier.padding(start = if (showArt) 82.dp else 60.dp), thickness = 0.5.dp, color = p.separator)
    }
}

@Composable
private fun ProfileButton(api: SpotifyApi, onClick: () -> Unit) {
    // Your Spotify profile picture; the generic person icon if there isn't one.
    val avatar by produceState(api.avatarUrl, api.generation) {
        value = runCatching { api.me(); api.avatarUrl }.getOrNull()
    }
    Box(
        Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(LocalPalette.current.elevated)
            .pressable(scaleTo = 0.88f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Person, "Settings", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
        if (avatar != null) {
            coil.compose.AsyncImage(
                model = avatar,
                contentDescription = "Settings",
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

// ------------------------------------------------------------------ Home

@Composable
fun HomeScreen(env: ScreenEnv) {
    val recent by rememberLoad(env.api) { env.api.recentlyPlayed() }
    val playlists by rememberLoad(env.api, env.api.playlistsVersion) { env.api.playlists() }
    val albums by rememberLoad(env.api) { env.api.albums() }
    val name by rememberLoad(env.api) { env.api.me() }
    // Have a station ready before Radio is tapped.
    LaunchedEffect(env.api.generation) {
        kotlinx.coroutines.delay(1500)
        env.remote.radio.prepare()
    }

    TitledList(env, title = "Home", trailing = { ProfileButton(env.api, env.openSettings) }) {
        item {
            val greeting = (name as? Load.Ok)?.value?.substringBefore(' ')
            AnimatedVisibility(greeting != null, enter = fadeIn(tween(400))) {
                Text("Welcome back, $greeting", style = Type.Subhead, color = LocalPalette.current.secondary, modifier = Modifier.padding(horizontal = 20.dp))
            }
        }
        item { SectionHeader("Recently Played") }
        item {
            LoadSwitch(recent, { CardRowSkeleton() }) { songs ->
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    item(key = "__radio") { RadioCard(env.remote) }
                    items(songs, key = { it.uri }) { s ->
                        Card(s.title, s.artist, s.imageUrl, hold = { HoldSubject.Song(SongRef(s.uri, s.title, s.artist, s.imageUrl)) }) {
                            env.remote.playSong(s, null)
                        }
                    }
                }
            }
        }
        item { SectionHeader("Your Playlists") { env.push(Route.Shelf(ShelfKind.Playlists)) } }
        item {
            LoadSwitch(playlists, { CardRowSkeleton() }) { list ->
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(list.filter { it.uri !in env.api.removedPlaylists }, key = { it.uri }) { c ->
                        Card(c.title, c.subtitle, c.imageUrl, hold = playlistHold(env, c)) { env.push(Route.Detail(c)) }
                    }
                }
            }
        }
        item { SectionHeader("Albums") { env.push(Route.Shelf(ShelfKind.Albums)) } }
        item {
            LoadSwitch(albums, { CardRowSkeleton(196.dp) }) { list ->
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(list, key = { it.uri }) { c -> Card(c.title, c.subtitle, c.imageUrl, size = 196.dp) { env.push(Route.Detail(c)) } }
                }
            }
        }
    }
}

/**
 * Mono Radio: a slowly turning wash of colour with a broadcast glyph. Tapping tunes a station
 * of new-to-you songs from your taste; the waves ripple outward while it's being put together.
 */
@Composable
private fun RadioCard(remote: RemoteController, size: Dp = 156.dp) {
    val p = LocalPalette.current
    val loading by remote.radioLoading.collectAsStateWithLifecycle()
    val spin = rememberInfiniteTransition(label = "radio")
    val turn by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "turn")
    val wave by spin.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "wave")
    val pulse by animateFloatAsState(if (loading) 1f else 0f, Motion.smooth(), label = "pulse")
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.width(size).pressable(scaleTo = 0.95f, enabled = !loading, onClick = remote::playRadio)) {
        Box(
            Modifier
                .size(size)
                .clip(shape)
                .drawBehind {
                    // Two colour fields drifting around each other over the accent base.
                    val c = center
                    val r = this.size.minDimension
                    val a = Math.toRadians(turn.toDouble())
                    val o1 = Offset(c.x + r * 0.32f * kotlin.math.cos(a).toFloat(), c.y + r * 0.32f * kotlin.math.sin(a).toFloat())
                    val o2 = Offset(c.x - r * 0.36f * kotlin.math.cos(a * 0.7).toFloat(), c.y - r * 0.3f * kotlin.math.sin(a * 0.7).toFloat())
                    drawRect(Brush.linearGradient(listOf(Color(0xFFFF2D6F), Color(0xFFE0123F), Color(0xFF7A1FD6))))
                    drawRect(Brush.radialGradient(listOf(Color(0xCCFF8A3D), Color.Transparent), o1, r * 0.75f))
                    drawRect(Brush.radialGradient(listOf(Color(0xB35B2BFF), Color.Transparent), o2, r * 0.8f))
                    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.Black.copy(alpha = 0.18f))))
                }
                .border(0.5.dp, Color.White.copy(alpha = 0.14f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(size * 0.46f)) {
                val c = center
                val stroke = 3.2.dp.toPx()
                drawCircle(Color.White, radius = 5.5.dp.toPx(), center = c)
                // Two arcs each side; while tuning they light up from the middle outward.
                listOf(0.5f, 0.92f).forEachIndexed { i, k ->
                    val rad = this.size.minDimension / 2f * k
                    val lit = if (pulse > 0f) {
                        val phase = ((wave - i * 0.3f) % 1f + 1f) % 1f
                        1f - pulse + pulse * (0.35f + 0.65f * (1f - phase))
                    } else 1f
                    val arcSize = androidx.compose.ui.geometry.Size(rad * 2, rad * 2)
                    val tl = Offset(c.x - rad, c.y - rad)
                    val style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    drawArc(Color.White.copy(alpha = lit), 145f, 70f, false, tl, arcSize, style = style)
                    drawArc(Color.White.copy(alpha = lit), -35f, 70f, false, tl, arcSize, style = style)
                }
            }
            Text(
                "RADIO",
                style = Type.Caption.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.6.sp),
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
            )
        }
        Text("Mono Radio", style = Type.Footnote, maxLines = 1, modifier = Modifier.padding(top = 7.dp))
        Text(
            if (loading) "Tuning in…" else "New songs for you",
            style = Type.Footnote, color = p.secondary, maxLines = 1,
        )
    }
}

// ------------------------------------------------------------------ Library

@Composable
fun LibraryScreen(env: ScreenEnv) {
    val p = LocalPalette.current
    val albums by rememberLoad(env.api) { env.api.albums() }
    val liked by rememberLoad(env.api) { env.api.likedCollection() }

    TitledList(env, title = "Library", trailing = { ProfileButton(env.api, env.openSettings) }) {
        item {
            Column {
                HorizontalDivider(Modifier.padding(start = 20.dp), thickness = 0.5.dp, color = p.separator)
                LibraryLink(Icons.AutoMirrored.Rounded.QueueMusic, "Playlists") { env.push(Route.Shelf(ShelfKind.Playlists)) }
                LibraryLink(Icons.Rounded.Album, "Albums") { env.push(Route.Shelf(ShelfKind.Albums)) }
                LibraryLink(Icons.Rounded.MusicNote, "Liked Songs") {
                    (liked as? Load.Ok)?.value?.let { env.push(Route.Detail(it)) }
                }
                LibraryLink(Icons.Rounded.DownloadForOffline, "Downloads") { env.push(Route.Downloads) }
            }
        }
        item { SectionHeader("Recently Added") }
        when (val a = albums) {
            is Load.Ok -> items(a.value.chunked(2), key = { it.first().uri }) { pair ->
                Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    pair.forEach { c ->
                        val art = remember { arrayOfNulls<Rect>(1) }
                        Column(Modifier.weight(1f).pressable(scaleTo = 0.95f) { TapOrigin.mark(art[0], c.imageUrl); env.push(Route.Detail(c)) }) {
                            Art(c.imageUrl, Modifier.fillMaxWidth().aspectRatio(1f).boundsInto(art), corner = 10.dp)
                            Text(c.title, style = Type.Footnote, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
                            Text(c.subtitle, style = Type.Footnote, color = p.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            is Load.Loading -> item { CardRowSkeleton() }
            is Load.Err -> item { Text(a.message, style = Type.Footnote, color = p.secondary, modifier = Modifier.padding(20.dp)) }
        }
    }
}

@Composable
private fun LibraryLink(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.rowPress(onClick)) {
        Row(Modifier.padding(start = 20.dp, end = 14.dp).height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Accent, modifier = Modifier.size(26.dp))
            Text(label, style = Type.Title3.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), modifier = Modifier.weight(1f).padding(start = 16.dp))
            Icon(Icons.Rounded.ChevronRight, null, tint = p.tertiary, modifier = Modifier.size(22.dp))
        }
        HorizontalDivider(Modifier.padding(start = 62.dp), thickness = 0.5.dp, color = p.separator)
    }
}

// ------------------------------------------------------------------ Shelf (all playlists / albums)

@Composable
fun ShelfScreen(env: ScreenEnv, kind: ShelfKind, backLabel: String) {
    val load by rememberLoad(env.api, kind, env.api.playlistsVersion) {
        when (kind) {
            ShelfKind.Playlists -> listOf(env.api.likedCollection()) + env.api.playlists()
            ShelfKind.Albums -> env.api.albums()
        }
    }
    TitledList(env, title = kind.title, backLabel = backLabel) {
        when (val l = load) {
            is Load.Ok -> items(l.value.filter { it.uri !in env.api.removedPlaylists }, key = { it.uri.ifEmpty { it.id } }) { c ->
                CollectionRow(c, hold = playlistHold(env, c)) { env.push(Route.Detail(c)) }
            }
            is Load.Loading -> item { ListSkeleton() }
            is Load.Err -> item { Text(l.message, color = LocalPalette.current.secondary, modifier = Modifier.padding(20.dp)) }
        }
    }
}

// ------------------------------------------------------------------ Detail (playlist / album / liked)

@Composable
fun DetailScreen(env: ScreenEnv, c: Collection, backLabel: String) {
    val p = LocalPalette.current
    val tracks by rememberLoad(env.api, c.uri) { env.api.tracks(c) }

    TitledList(env, title = c.title, largeTitle = false, backLabel = backLabel, collapseAfterItem = 0, compactTitle = false) {
        item(key = "header") {
            DisposableEffect(Unit) { onDispose { env.heroSink(null) } }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Art(
                    c.imageUrl,
                    Modifier
                        .padding(top = 8.dp)
                        .fillMaxWidth(0.68f)
                        .aspectRatio(1f)
                        .onGloballyPositioned { env.heroSink(it) }
                        .shadow(26.dp, RoundedCornerShape(10.dp), ambientColor = Color.Black, spotColor = Color.Black),
                    corner = 10.dp,
                    liked = c.kind == Kind.Liked,
                )
                Text(c.title, style = Type.Title2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp))
                Text(c.subtitle, style = Type.Title3.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = Accent, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = when (c.kind) { Kind.Album -> "Album"; Kind.Playlist -> "Playlist"; Kind.Liked -> "Your Liked Songs" }
                Text(meta.uppercase(), style = Type.Caption, color = p.secondary, modifier = Modifier.padding(top = 6.dp))
                Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PillButton(Icons.Rounded.PlayArrow, "Play", Modifier.weight(1f)) { env.remote.playCollection(c, shuffle = false) }
                    PillButton(Icons.Rounded.Shuffle, "Shuffle", Modifier.weight(1f)) { env.remote.playCollection(c, shuffle = true) }
                }
                HorizontalDivider(thickness = 0.5.dp, color = p.separator)
            }
        }
        when (val t = tracks) {
            is Load.Ok -> items(t.value, key = { "${it.index}:${it.uri}" }) { s ->
                SongRow(s, showArt = c.kind != Kind.Album, env = env) { env.remote.playSong(s, c) }
            }
            is Load.Loading -> item { ListSkeleton() }
            is Load.Err -> item { Text(t.message, color = p.secondary, modifier = Modifier.padding(20.dp)) }
        }
        item {
            (tracks as? Load.Ok)?.value?.let { list ->
                val mins = list.sumOf { it.durationMs } / 60_000
                Text("${list.size} songs, $mins minutes", style = Type.Footnote, color = p.secondary, modifier = Modifier.padding(20.dp))
            }
        }
    }
}

@Composable
private fun PillButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(LocalPalette.current.elevated)
            .pressable(scaleTo = 0.96f, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(22.dp))
        Text(label, style = Type.Headline, color = Accent, modifier = Modifier.padding(start = 6.dp))
    }
}

// ------------------------------------------------------------------ Search

@Composable
fun SearchScreen(env: ScreenEnv) {
    val p = LocalPalette.current
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<Load<SearchResults>?>(null) }
    val focus = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val focusTick = env.searchFocusTick()
    LaunchedEffect(focusTick) {
        if (focusTick == 0) return@LaunchedEffect
        listState.animateScrollToItem(0)
        focusRequester.requestFocus()
        keyboard?.show()
    }

    LaunchedEffect(query, env.api.generation) {
        if (query.isBlank()) { results = null; return@LaunchedEffect }
        delay(280) // debounce typing
        results = Load.Loading
        results = try {
            Load.Ok(env.api.search(query.trim()))
        } catch (_: AuthExpired) {
            null
        } catch (e: Exception) {
            Load.Err(e.message ?: "Search failed")
        }
    }

    TitledList(env, title = "Search", listState = listState) {
        item(key = "field") {
            Row(
                Modifier
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(p.elevated)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Search, null, tint = p.secondary, modifier = Modifier.size(20.dp))
                Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    if (query.isEmpty()) Text("Artists, Songs, Albums and More", style = Type.Body, color = p.secondary, maxLines = 1)
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = Type.Body.copy(color = Color.White),
                        cursorBrush = SolidColor(Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    )
                }
                AnimatedVisibility(query.isNotEmpty(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                    Icon(
                        Icons.Rounded.Cancel, "Clear", tint = p.secondary,
                        modifier = Modifier.size(18.dp).pressable(scaleTo = 0.8f) { query = "" },
                    )
                }
            }
        }

        when (val r = results) {
            null -> item {
                Text(
                    "Search everything on Spotify.",
                    style = Type.Subhead, color = p.secondary, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 80.dp),
                )
            }
            is Load.Loading -> item { ListSkeleton(6) }
            is Load.Err -> item { Text(r.message, color = p.secondary, modifier = Modifier.padding(20.dp)) }
            is Load.Ok -> {
                val res = r.value
                // An artist whose name matches the query is almost certainly what was meant.
                val q = query.trim()
                val top = res.artists.firstOrNull()?.takeIf {
                    it.name.equals(q, ignoreCase = true) || (q.length >= 3 && it.name.startsWith(q, ignoreCase = true))
                }
                val otherArtists = res.artists.filter { it.id != top?.id }
                if (top != null) {
                    item { SectionHeader("Top Result") }
                    item(key = "top" + top.id) { TopArtistResult(top) { env.push(Route.Artist(top.id, top.name)) } }
                    if (otherArtists.isNotEmpty()) {
                        item { SectionHeader("Artists") }
                        item(key = "artists") { ArtistRow(otherArtists) { env.push(Route.Artist(it.id, it.name)) } }
                    }
                }
                if (res.songs.isNotEmpty()) {
                    item { SectionHeader("Songs") }
                    items(res.songs, key = { "s" + it.uri }) { s -> SongRow(s, showArt = true, env = env) { env.remote.playSong(s, null) } }
                }
                if (top == null && otherArtists.isNotEmpty()) {
                    item { SectionHeader("Artists") }
                    item(key = "artists") { ArtistRow(otherArtists) { env.push(Route.Artist(it.id, it.name)) } }
                }
                if (res.albums.isNotEmpty()) {
                    item { SectionHeader("Albums") }
                    items(res.albums, key = { "a" + it.uri }) { c -> CollectionRow(c) { env.push(Route.Detail(c)) } }
                }
                if (res.playlists.isNotEmpty()) {
                    item { SectionHeader("Playlists") }
                    items(res.playlists.filter { it.uri !in env.api.removedPlaylists }, key = { "p" + it.uri }) { c ->
                        CollectionRow(c, hold = playlistHold(env, c)) { env.push(Route.Detail(c)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopArtistResult(a: ArtistInfo, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.elevated)
            .pressable(scaleTo = 0.97f, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Art(a.imageUrl, Modifier.size(84.dp), corner = 42.dp)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(a.name, style = Type.Title2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("Artist", style = Type.Subhead, color = p.secondary)
        }
        Icon(Icons.Rounded.ChevronRight, null, tint = p.tertiary, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun ArtistRow(artists: List<ArtistInfo>, onClick: (ArtistInfo) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        items(artists, key = { it.id }) { a ->
            Column(
                Modifier.width(104.dp).pressable(scaleTo = 0.95f) { onClick(a) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Art(a.imageUrl, Modifier.size(104.dp), corner = 52.dp)
                Text(
                    a.name, style = Type.Footnote, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 7.dp),
                )
            }
        }
    }
}

// ------------------------------------------------------------------ Artist

@Composable
fun ArtistScreen(env: ScreenEnv, artistId: String, name: String, backLabel: String) {
    val p = LocalPalette.current
    val info by rememberLoad(env.api, artistId) { env.api.artist(artistId) }
    val top by rememberLoad(env.api, artistId) { env.api.artistTopSongs(artistId, name) }
    val disco by rememberLoad(env.api, artistId) { env.api.artistDiscography(artistId) }
    val image = (info as? Load.Ok)?.value?.imageUrl

    TitledList(env, title = name, largeTitle = false, backLabel = backLabel, collapseAfterItem = 0, heroHeader = true) {
        item(key = "hero") {
            Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                Art(image, Modifier.fillMaxSize(), corner = 0.dp)
                // Fade the photo into the page.
                Box(
                    Modifier.fillMaxSize().background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.35f),
                            0.25f to Color.Transparent,
                            0.6f to Color.Transparent,
                            1f to p.bg,
                        ),
                    ),
                )
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, style = Type.LargeTitle, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Box(
                        Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Accent)
                            .pressable(scaleTo = 0.9f) {
                                env.remote.playCollection(
                                    Collection(artistId, "spotify:artist:$artistId", name, "", image, Kind.Album),
                                    shuffle = false,
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.PlayArrow, "Play $name", tint = Color.White, modifier = Modifier.size(30.dp))
                    }
                }
            }
        }
        item { SectionHeader("Top Songs") }
        when (val t = top) {
            is Load.Ok -> if (t.value.isEmpty()) {
                item { Text("No songs found.", style = Type.Footnote, color = p.secondary, modifier = Modifier.padding(horizontal = 20.dp)) }
            } else {
                items(t.value, key = { "top" + it.uri }) { s -> SongRow(s, showArt = true, env = env) { env.remote.playSong(s, null) } }
            }
            is Load.Loading -> item { ListSkeleton(5) }
            is Load.Err -> item { Text(t.message, style = Type.Footnote, color = p.secondary, modifier = Modifier.padding(horizontal = 20.dp)) }
        }
        val d = (disco as? Load.Ok)?.value
        val topSongs = (top as? Load.Ok)?.value.orEmpty()
        // Spotify doesn't tell personal apps how popular an album is, so rank releases by how many
        // of the artist's top songs are on them; the rest keep Spotify's newest-first order.
        fun ranked(list: List<Collection>): List<Collection> {
            val hits = topSongs.mapNotNull { it.albumId }.groupingBy { it }.eachCount()
            val firstHit = topSongs.mapNotNull { it.albumId }.distinct()
                .associateWith { id -> topSongs.indexOfFirst { it.albumId == id } }
            return list.sortedWith(compareByDescending<Collection> { hits[it.id] ?: 0 }.thenBy { firstHit[it.id] ?: Int.MAX_VALUE })
        }
        if (d == null && disco is Load.Loading) {
            item { SectionHeader("Top Albums") }
            item { CardRowSkeleton() }
        }
        if (d != null && d.albums.isNotEmpty()) {
            item { SectionHeader("Top Albums") }
            item(key = "albums") {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(ranked(d.albums), key = { it.uri }) { c -> Card(c.title, releaseYear(c), c.imageUrl) { env.push(Route.Detail(c)) } }
                }
            }
        }
        if (d != null && d.singles.isNotEmpty()) {
            item { SectionHeader("Singles & EPs") }
            item(key = "singles") {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(d.singles, key = { it.uri }) { c -> Card(c.title, releaseYear(c), c.imageUrl, size = 132.dp) { env.push(Route.Detail(c)) } }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

private fun releaseYear(c: Collection): String = c.year ?: c.subtitle

/** Long-press subject for a playlist (Liked Songs and albums have none). */
private fun playlistHold(env: ScreenEnv, c: Collection): () -> HoldSubject? = {
    if (c.kind == Kind.Playlist) HoldSubject.Playlist(c, env.api.canEdit(c)) else null
}

// ------------------------------------------------------------------ Downloads

/**
 * Spotify keeps downloads inside its own app and doesn't expose them to other apps through any
 * API, so this page explains that and offers a shortcut into Spotify.
 */
@Composable
fun DownloadsScreen(env: ScreenEnv, backLabel: String) {
    val p = LocalPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    TitledList(env, title = "Downloads", backLabel = backLabel) {
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Rounded.DownloadForOffline, null, tint = Accent, modifier = Modifier.size(64.dp))
                Text("Downloads live in Spotify", style = Type.Title2, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp))
                Text(
                    "Spotify doesn't let other apps see which songs are downloaded, so Mono can't list them here. " +
                        "Your downloads still play offline when you start them from Mono.",
                    style = Type.Subhead,
                    color = p.secondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Box(
                    Modifier
                        .padding(top = 26.dp)
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.elevated)
                        .pressable(scaleTo = 0.96f) {
                            context.packageManager.getLaunchIntentForPackage("com.spotify.music")?.let { context.startActivity(it) }
                        }
                        .padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Open Spotify", style = Type.Headline, color = Accent)
                }
            }
        }
    }
}
