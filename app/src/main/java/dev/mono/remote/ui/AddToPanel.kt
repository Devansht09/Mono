package dev.mono.remote.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.mono.remote.data.NeedsPermission
import dev.mono.remote.data.Collection
import dev.mono.remote.data.RemoteController
import kotlinx.coroutines.launch
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.pow
import kotlin.math.roundToInt

/** The song an action applies to. */
data class SongRef(val uri: String, val title: String, val artist: String, val imageUrl: String?)

private enum class AddState { Adding, Added, Failed }

/** Open/close progress of the "Add to" panel, hoisted so its origin can hide while it's out. */
@Stable
class PanelState {
    val t = Animatable(0f)
    var open by mutableStateOf(false)
        private set

    /** True while any part of the panel is on screen (the origin it grew from should hide). */
    val showing: Boolean get() = open || t.value > 0f

    suspend fun animateOpen() {
        open = true
        t.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 320f))
    }

    /** Gone at once (e.g. the player was closed underneath it). */
    suspend fun dismissNow() {
        open = false
        t.snapTo(0f)
    }

    suspend fun animateClose() {
        open = false
        t.animateTo(0f, spring(dampingRatio = 1f, stiffness = 360f))
    }
}

/** Where the panel grows from, in the panel's own coordinates, and what it looks like there. */
class PanelOrigin(
    val rect: () -> Rect,
    val cornerPx: () -> Float,
    val color: Color,
    /** Centre of the + icon at the origin: the icon travels from here and turns into the ×. */
    val icon: () -> Offset,
    /** Size of the + at the origin, in dp (0 = it grows out of nothing). */
    val iconSize: () -> Float = { 21f },
)

/**
 * The morphing glass panel. Nothing fades: it *is* its origin (same rect, radius and colour) and
 * grows out of it, its contents scaling with it, while the + icon travels to the corner and turns
 * 45° into the close ×. Closing runs it backwards.
 */
@Composable
fun MorphPanel(
    state: PanelState,
    origin: PanelOrigin,
    title: String,
    subtitle: String,
    /** Draw a dim behind the panel (off when the host already dims the screen). */
    drawScrim: Boolean = true,
    /** Blur source behind the panel, for the same frosted glass as the rest of the app. */
    haze: HazeState? = null,
    onClose: () -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    if (!state.showing) return
    BackHandler(state.open, onClose)
    val density = LocalDensity.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val t = state.t
    // Measured, so the × lands exactly in the middle of the close button's circle.
    val frameCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val closeCoords = remember { arrayOfNulls<LayoutCoordinates>(1) }
    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { frameCoords[0] = it }) {
        Box(
            Modifier
                .fillMaxSize()
                .then(if (drawScrim) Modifier.drawBehind { drawRect(Color.Black.copy(alpha = 0.45f * t.value.coerceIn(0f, 1f))) } else Modifier)
                .clickable(remember { MutableInteractionSource() }, indication = null, enabled = state.open, onClick = onClose),
        )
        val margin = 10.dp
        val panelW = maxWidth - margin * 2
        val panelH = maxHeight * 0.62f
        val target = with(density) {
            Rect(Offset(margin.toPx(), (maxHeight - bottomInset - margin - panelH).toPx()), Size(panelW.toPx(), panelH.toPx()))
        }
        val corner = with(density) { 28.dp.toPx() }
        val pal = LocalPalette.current
        // With a blur source the glass tint comes from the blur; otherwise the solid fallback.
        val panelColor = if (haze != null) Color.Transparent else pal.glassFallback
        val rimPx = with(density) { 0.8.dp.toPx() }
        // Estimate until measured (header: 16dp top padding, 14dp end padding, centred row).
        val closeGuess = with(density) { Offset(target.right - (14 + 15).dp.toPx(), target.top + (16 + 22).dp.toPx()) }
        fun closeCenter(): Offset {
            val f = frameCoords[0]
            val c = closeCoords[0]
            return if (f != null && c != null && f.isAttached && c.isAttached) f.localBoundingBoxOf(c, clipBounds = false).center else closeGuess
        }

        /**
         * The panel's current rect. It widens a little ahead of growing tall, so it unfolds out of
         * its origin instead of stretching along a straight line (and folds back the same way).
         */
        fun current(p: Float): Rect {
            val o = origin.rect()
            val c = p.coerceIn(0f, 1f)
            val over = p - c // keep the spring's overshoot
            val ph = 1f - (1f - c).pow(1.7f) + over
            val pv = c.pow(1.3f) + over
            return Rect(
                lerp(o.left, target.left, ph), lerp(o.top, target.top, pv),
                lerp(o.right, target.right, ph), lerp(o.bottom, target.bottom, pv),
            )
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = t.value
                    val r = current(p)
                    shape = RectShape(r, lerp(origin.cornerPx(), corner, p.coerceIn(0f, 1f)))
                    clip = true
                }
                .then(if (haze != null) Modifier.hazeEffect(haze) {
                    backgroundColor = pal.bg
                    inputScale = HazeInputScale.Auto
                    blurRadius = 26.dp
                    noiseFactor = 0.03f
                    tints = listOf(HazeTint(pal.glassTint))
                    fallbackTint = HazeTint(pal.glassFallback)
                } else Modifier)
                .drawBehind {
                    val p = t.value.coerceIn(0f, 1f)
                    drawRect(lerp(origin.color, panelColor, p))
                    // The app's glass: a soft sheen and a bright rim, arriving as the panel grows.
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.10f * p),
                            0.5f to Color.White.copy(alpha = 0.03f * p),
                            1f to Color.White.copy(alpha = 0.06f * p),
                        ),
                    )
                    val r = current(t.value)
                    drawOutline(
                        RectShape(r, lerp(origin.cornerPx(), corner, p)).createOutline(size, layoutDirection, this),
                        Brush.linearGradient(
                            0f to Color.White.copy(alpha = 0.55f),
                            0.35f to Color.White.copy(alpha = 0.08f),
                            0.7f to Color.White.copy(alpha = 0.05f),
                            1f to Color.White.copy(alpha = 0.28f),
                            start = r.topLeft,
                            end = r.bottomRight,
                        ),
                        alpha = p,
                        style = Stroke(rimPx * 2),
                    )
                },
        ) {
            // The panel's contents at full size, scaled and moved with the shape.
            Column(
                Modifier
                    .offset { IntOffset(target.left.roundToInt(), target.top.roundToInt()) }
                    .size(panelW, panelH)
                    .graphicsLayer {
                        val r = current(t.value)
                        val s = (r.width / target.width).coerceAtLeast(0.01f)
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = s
                        scaleY = s
                        translationX = r.left - target.left
                        translationY = r.top - target.top
                        // Too small to read near the origin: the contents clear out there, so the
                        // shape lands back on its origin as just glass and the +, not a tiny panel.
                        val k = ((t.value - 0.15f) / 0.4f).coerceIn(0f, 1f)
                        alpha = k * k * (3f - 2f * k)
                    }
                    .clickable(remember { MutableInteractionSource() }, indication = null) {},
            ) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(title, style = Type.Title3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (subtitle.isNotEmpty()) Text(
                            subtitle,
                            style = Type.Footnote, color = Color.White.copy(alpha = 0.55f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // The close button's icon is the travelling + (drawn on top, below).
                    Box(Modifier.size(30.dp).onGloballyPositioned { closeCoords[0] = it }.clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).pressable(scaleTo = 0.85f, onClick = onClose))
                }
                body()
            }
        }

        // The + itself: travels from its origin to the close button, turning into an ×.
        val iconPx = with(density) { 21.dp.toPx() }
        Icon(
            Icons.Rounded.Add,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(21.dp)
                .graphicsLayer {
                    val p = t.value
                    val c = androidx.compose.ui.geometry.lerp(origin.icon(), closeCenter(), p)
                    translationX = c.x - iconPx / 2
                    translationY = c.y - iconPx / 2
                    rotationZ = 45f * p
                    val s = lerp(origin.iconSize() / 21f, 18f / 21f, p.coerceIn(0f, 1f))
                    scaleX = s
                    scaleY = s
                },
        )
    }
}



/** "Add to" panel: Liked Songs, a new playlist, or any playlist the user can add to. */
@Composable
fun AddToPanel(
    state: PanelState,
    song: SongRef?,
    origin: PanelOrigin,
    remote: RemoteController,
    /** Draw a dim behind the panel (off when the host already dims the screen). */
    drawScrim: Boolean = true,
    /** Blur source behind the panel, for the same frosted glass as the rest of the app. */
    haze: HazeState? = null,
    onClose: () -> Unit,
) {
    if (!state.showing) return

    val songUri = song?.uri
    val states = remember(songUri) { mutableStateMapOf<String, AddState>() }
    val scope = rememberCoroutineScope()
    var playlists by remember(songUri) { mutableStateOf<List<Collection>?>(null) }
    LaunchedEffect(songUri) { playlists = runCatching { remote.api.addablePlaylists() }.getOrDefault(emptyList()) }
    /** The login predates playlist editing: offer to sign in again. */
    var needsPermission by remember { mutableStateOf(false) }
    // "New Playlist": the row turns into a name field.
    var naming by remember(songUri) { mutableStateOf(false) }
    var newName by remember(songUri) { mutableStateOf("") }
    var creating by remember(songUri) { mutableStateOf(false) }
    var createFailed by remember(songUri) { mutableStateOf(false) }
    fun create() {
        val name = newName.trim().ifEmpty { "My Playlist" }
        if (creating) return
        creating = true
        createFailed = false
        scope.launch {
            val made = try {
                remote.api.createPlaylist(name, songUri)
            } catch (_: NeedsPermission) {
                needsPermission = true; null
            } catch (_: Exception) { null }
            creating = false
            if (made != null) {
                playlists = listOf(made) + playlists.orEmpty()
                states[made.uri] = AddState.Added
                naming = false
                newName = ""
            } else if (!needsPermission) createFailed = true
        }
    }
    // Liked state: live for the playing song, looked up for any other.
    val currentUri by remote.currentUri.collectAsStateWithLifecycle()
    val currentLiked by remote.liked.collectAsStateWithLifecycle()
    var otherLiked by remember(songUri) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(songUri) { if (songUri != null) otherLiked = runCatching { remote.isLiked(songUri) }.getOrNull() }
    val isLiked = if (songUri != null && songUri == currentUri) currentLiked else otherLiked == true

    MorphPanel(
        state = state,
        origin = origin,
        title = "Add to",
        subtitle = song?.let { "${it.title} · ${it.artist}" } ?: "",
        drawScrim = drawScrim,
        haze = haze,
        onClose = onClose,
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            item(key = "liked") {
                AddRow(
                    title = "Liked Songs",
                    subtitle = if (isLiked) "Saved" else "Your favourites",
                    art = {
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(6.dp))
                                .background(Brush.linearGradient(listOf(Color(0xFFFF6B88), Accent, Color(0xFF8E2DE2)))),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Icons.Rounded.Favorite, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
                    },
                    trailing = {
                        Icon(
                            if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            if (isLiked) "Remove from Liked Songs" else "Add to Liked Songs",
                            tint = if (isLiked) Accent else Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    onClick = {
                        val uri = songUri ?: return@AddRow
                        otherLiked = !isLiked
                        remote.setLiked(uri, !isLiked)
                    },
                )
            }
            item(key = "header") {
                Text(
                    "PLAYLISTS", style = Type.Caption, color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp),
                )
            }
            if (needsPermission) item(key = "permission") {
                AddRow(
                    title = "Allow editing playlists",
                    subtitle = "Spotify needs to give Mono permission once. Tap to sign in.",
                    art = {
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(Accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.LockOpen, null, tint = Accent, modifier = Modifier.size(22.dp))
                        }
                    },
                    trailing = {},
                    onClick = { remote.api.requestPermissions() },
                )
            }
            item(key = "new") {
                NewPlaylistRow(
                    naming = naming,
                    name = newName,
                    creating = creating,
                    failed = createFailed,
                    onStart = { naming = true },
                    onName = { newName = it },
                    onCreate = ::create,
                    onCancel = { naming = false; newName = "" },
                )
            }
            when (val list = playlists) {
                null -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White.copy(alpha = 0.6f), strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }
                }
                else -> if (list.isEmpty()) item(key = "empty") {
                    Text(
                        "You don't have any playlists you can add to.",
                        style = Type.Footnote, color = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                } else items(list, key = { it.uri }) { c ->
                    val st = states[c.uri]
                    AddRow(
                        title = c.title,
                        subtitle = when (st) {
                            AddState.Added -> "Added"
                            AddState.Failed -> "Couldn't add. Tap to retry."
                            else -> c.subtitle
                        },
                        art = { Art(c.imageUrl, Modifier.size(48.dp), corner = 6.dp) },
                        trailing = {
                            when (st) {
                                AddState.Adding -> CircularProgressIndicator(color = Color.White.copy(alpha = 0.7f), strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                AddState.Added -> Icon(Icons.Rounded.Check, "Added", tint = Accent, modifier = Modifier.size(22.dp))
                                else -> Icon(Icons.Rounded.Add, "Add", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(22.dp))
                            }
                        },
                        onClick = {
                            val uri = songUri ?: return@AddRow
                            if (st == AddState.Adding || st == AddState.Added) return@AddRow
                            states[c.uri] = AddState.Adding
                            scope.launch {
                                val ok = try {
                                    remote.api.addToPlaylist(c, uri)
                                } catch (_: NeedsPermission) {
                                    needsPermission = true; false
                                } catch (_: Exception) { false }
                                states[c.uri] = if (ok) AddState.Added else AddState.Failed
                            }
                        },
                    )
                }
            }
        }
    }
}

/** "New Playlist": tap, and the row becomes a name field; Done creates it with the song in it. */
@Composable
private fun NewPlaylistRow(
    naming: Boolean,
    name: String,
    creating: Boolean,
    failed: Boolean,
    onStart: () -> Unit,
    onName: (String) -> Unit,
    onCreate: () -> Unit,
    onCancel: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(naming) { if (naming) runCatching { focus.requestFocus() } }
    val tile: @Composable () -> Unit = {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(Color.White.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(24.dp)) }
    }
    if (!naming) {
        AddRow(title = "New Playlist", subtitle = "Create one with this song", art = tile, trailing = {}, onClick = onStart)
        return
    }
    Column {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            tile()
            Column(Modifier.weight(1f)) {
                Box {
                    if (name.isEmpty()) Text("Playlist name", style = Type.Body, color = Color.White.copy(alpha = 0.4f))
                    BasicTextField(
                        value = name,
                        onValueChange = onName,
                        singleLine = true,
                        enabled = !creating,
                        textStyle = Type.Body.copy(color = Color.White),
                        cursorBrush = SolidColor(Accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { onCreate() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                Text(
                    if (failed) "Couldn't create it. Try again." else "Private · this song goes in first",
                    style = Type.Footnote, color = if (failed) Accent else Color.White.copy(alpha = 0.55f), maxLines = 1,
                )
            }
            if (creating) {
                CircularProgressIndicator(color = Color.White.copy(alpha = 0.7f), strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            } else {
                Text("Cancel", style = Type.Subhead, color = Color.White.copy(alpha = 0.6f), modifier = Modifier.pressable(scaleTo = 0.9f, onClick = onCancel))
                Text("Create", style = Type.Subhead.copy(fontWeight = FontWeight.SemiBold), color = Accent, modifier = Modifier.pressable(scaleTo = 0.9f, onClick = onCreate))
            }
        }
        HorizontalDivider(Modifier.padding(start = 82.dp), thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
    }
}

@Composable
internal fun AddRow(
    title: String,
    subtitle: String,
    art: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Column(Modifier.rowPress(onClick)) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            art()
            Column(Modifier.weight(1f)) {
                Text(title, style = Type.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = Type.Footnote, color = Color.White.copy(alpha = 0.55f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            trailing()
        }
        HorizontalDivider(Modifier.padding(start = 82.dp), thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
    }
}

/** A rounded rectangle at an arbitrary rect inside the layer (the morphing panel's outline). */
internal class RectShape(private val r: Rect, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(r, CornerRadius(radius.coerceAtLeast(0f))))
}
