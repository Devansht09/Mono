package dev.mono.remote.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import dev.chrisbanes.haze.HazeState
import dev.mono.remote.data.Collection
import dev.mono.remote.data.NeedsPermission
import dev.mono.remote.data.RemoteController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What was held. */
sealed interface HoldSubject {
    val title: String
    val subtitle: String
    val imageUrl: String?

    data class Song(val song: SongRef) : HoldSubject {
        override val title get() = song.title
        override val subtitle get() = song.artist
        override val imageUrl get() = song.imageUrl
    }

    data class Playlist(val playlist: Collection, val canEdit: Boolean) : HoldSubject {
        override val title get() = playlist.title
        override val subtitle get() = playlist.subtitle
        override val imageUrl get() = playlist.imageUrl
    }
}

/** How the held thing looks in its list: a table row, or a square-art tile (Home shelves). */
sealed interface HoldStyle {
    data object Row : HoldStyle
    data class Tile(val artSize: Dp) : HoldStyle
}

/**
 * Hold a song or a playlist anywhere in a list: it lifts out of the page and a menu unfolds from
 * it. Songs: Add to Playlist, Liked Songs, Share. Playlists: Add Songs, Delete. The + item grows
 * into a panel, which later collapses back down into the held item.
 */
object SongMenu {
    class Target(
        val subject: HoldSubject,
        /** The item's bounds in the window. */
        val row: Rect,
        /** Identifies the item, so it can hide while its lifted copy is out. */
        val token: Any,
        val style: HoldStyle,
        val onOpen: () -> Unit,
    )

    var target by mutableStateOf<Target?>(null)
}

/** Row press for songs: tap plays, hold opens [SongMenu]. Same grey highlight as [rowPress]. */
fun Modifier.songPress(song: SongRef, onClick: () -> Unit): Modifier =
    holdPress(
        subject = { if (song.uri.startsWith("spotify:track:")) HoldSubject.Song(song) else null },
        style = HoldStyle.Row,
        onClick = onClick,
    )

/**
 * Tap does [onClick]; hold lifts the item out with its menu. Rows get the grey table-cell
 * highlight, tiles the springy shrink of [pressable].
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.holdPress(subject: () -> HoldSubject?, style: HoldStyle, onClick: () -> Unit): Modifier = composed {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val token = remember { Any() }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val bg by animateColorAsState(
        if (pressed && style == HoldStyle.Row) Color.White.copy(alpha = 0.09f) else Color.Transparent,
        if (pressed) tween(0) else tween(320),
        label = "row",
    )
    val scale by animateFloatAsState(if (pressed && style is HoldStyle.Tile) 0.95f else 1f, Motion.press(), label = "press")
    this
        .onGloballyPositioned { bounds = it.boundsInWindow() }
        // The lifted copy stands in for this item while the menu is out.
        .graphicsLayer {
            alpha = if (SongMenu.target?.token === token) 0f else 1f
            scaleX = scale
            scaleY = scale
        }
        .background(bg)
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
            onLongClick = {
                val s = subject() ?: return@combinedClickable
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                SongMenu.target = SongMenu.Target(s, bounds, token, style, onClick)
            },
        )
}

private val MenuWidth = 250.dp
private val MenuItemHeight = 50.dp
/** Roughly the menu's glass sheen: a panel starts from this so the hand-over is seamless. */
private val MenuColor = Color.White.copy(alpha = 0.05f)
private val Destructive = Color(0xFFFF453A)

private class MenuEntry(
    val label: String,
    val icon: ImageVector,
    val tint: Color = Color.White,
    val busy: Boolean = false,
    val highlight: Color = Color.Transparent,
    val onClick: () -> Unit,
)

@Composable
fun SongMenuOverlay(remote: RemoteController, haze: HazeState) {
    val target = SongMenu.target
    val menuT = remember { Animatable(0f) }
    val songPanel = remember { PanelState() }
    val songsPanel = remember { PanelState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    val p = LocalPalette.current
    // What's on screen: outlives [SongMenu.target] while the exit animation runs.
    var shown by remember { mutableStateOf<SongMenu.Target?>(null) }
    var liked by remember { mutableStateOf<Boolean?>(null) }
    /** After a panel opened: it collapses back into the held item when closed. */
    var panelHome by remember { mutableStateOf(false) }
    var overlayPos by remember { mutableStateOf(Offset.Zero) }
    // Delete: first tap arms it, second deletes.
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteError by remember { mutableStateOf<String?>(null) }
    /** Deleted: the card sinks away instead of returning to a place that's gone. */
    var vanish by remember { mutableStateOf(false) }

    LaunchedEffect(target) {
        val tg = target ?: return@LaunchedEffect
        shown = tg
        liked = null
        panelHome = false
        confirmDelete = false
        deleting = false
        deleteError = null
        vanish = false
        menuT.snapTo(0f)
        (tg.subject as? HoldSubject.Song)?.let { s ->
            launch { liked = runCatching { remote.isLiked(s.song.uri) }.getOrNull() }
        }
        menuT.animateTo(1f, spring(dampingRatio = 0.74f, stiffness = 360f))
    }
    val tg = shown ?: return
    val panelShowing = songPanel.showing || songsPanel.showing

    fun finish() {
        SongMenu.target = null
        shown = null
    }
    fun dismissMenu() {
        scope.launch {
            menuT.animateTo(0f, spring(dampingRatio = 1f, stiffness = 420f))
            if (!songPanel.showing && !songsPanel.showing) finish()
        }
    }
    fun openPanel(panel: PanelState) {
        scope.launch {
            launch { menuT.animateTo(0f, spring(dampingRatio = 1f, stiffness = 300f)) }
            panel.animateOpen()
        }
    }
    fun closePanel(panel: PanelState) {
        scope.launch {
            panelHome = true
            panel.animateClose()
            finish()
        }
    }

    BackHandler(menuT.targetValue == 1f && !songPanel.open && !songsPanel.open) { dismissMenu() }

    val entries: List<MenuEntry> = when (val s = tg.subject) {
        is HoldSubject.Song -> {
            val isLiked = liked == true
            listOf(
                MenuEntry("Add to Playlist", Icons.Rounded.Add) { openPanel(songPanel) },
                MenuEntry(
                    if (isLiked) "Remove from Liked Songs" else "Add to Liked Songs",
                    if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    tint = if (isLiked) Accent else Color.White,
                ) {
                    remote.setLiked(s.song.uri, !isLiked)
                    liked = !isLiked
                    dismissMenu()
                },
                MenuEntry("Share", Icons.Rounded.IosShare) {
                    dismissMenu()
                    val link = spotifyLink(s.song.uri) ?: return@MenuEntry
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TITLE, s.song.title)
                        putExtra(Intent.EXTRA_TEXT, "${s.song.title} · ${s.song.artist}\n$link")
                    }
                    context.startActivity(Intent.createChooser(send, "Share song").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
            )
        }
        is HoldSubject.Playlist -> {
            val label = when {
                deleteError != null -> deleteError!!
                confirmDelete -> if (s.canEdit) "Tap again to delete" else "Tap again to remove"
                else -> if (s.canEdit) "Delete Playlist" else "Remove from Library"
            }
            val delete = MenuEntry(
                label = label,
                icon = if (s.canEdit) Icons.Rounded.DeleteOutline else Icons.Rounded.RemoveCircleOutline,
                tint = Destructive,
                busy = deleting,
                highlight = if (confirmDelete) Destructive.copy(alpha = 0.16f) else Color.Transparent,
            ) {
                if (deleting) return@MenuEntry
                if (!confirmDelete) { confirmDelete = true; deleteError = null; return@MenuEntry }
                deleting = true
                scope.launch {
                    val ok = try {
                        remote.api.deletePlaylist(s.playlist)
                    } catch (_: NeedsPermission) {
                        remote.api.requestPermissions(); false
                    } catch (_: Exception) { false }
                    deleting = false
                    if (ok) {
                        vanish = true
                        dismissMenu()
                    } else {
                        confirmDelete = false
                        deleteError = "Couldn't delete. Try again."
                        delay(2500)
                        deleteError = null
                    }
                }
            }
            if (s.canEdit) listOf(MenuEntry("Add Songs", Icons.Rounded.Add) { openPanel(songsPanel) }, delete) else listOf(delete)
        }
    }

    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { overlayPos = it.positionInWindow() }) {
        val dims = with(density) {
            object {
                val w = maxWidth.toPx()
                val h = maxHeight.toPx()
                val inset = if (tg.style == HoldStyle.Row) 10.dp.toPx() else 0f
                val gap = 10.dp.toPx()
                val margin = 12.dp.toPx()
                val menuW = MenuWidth.toPx()
                val menuH = (MenuItemHeight * entries.size).toPx()
                val topLimit = (top + 12.dp).toPx()
                val bottomLimit = h - (bottom + 16.dp).toPx()
                val corner = 18.dp.toPx()
            }
        }
        val row = tg.row.translate(-overlayPos.x, -overlayPos.y)
        // Where the card settles: a little inset from a row, moved up only if the menu can't fit.
        val fitsBelow = row.bottom + dims.gap + dims.menuH <= dims.bottomLimit
        val fitsAbove = row.top - dims.gap - dims.menuH >= dims.topLimit
        val menuBelow = fitsBelow || !fitsAbove
        val shift = if (fitsBelow || fitsAbove) 0f else row.bottom + dims.gap + dims.menuH - dims.bottomLimit
        val cardTarget = Rect(row.left + dims.inset, row.top - shift, row.right - dims.inset, row.bottom - shift)

        fun cardRect(t: Float) = lerp(row, cardTarget, t)
        fun menuRect(): Rect {
            val c = cardTarget
            val y = if (menuBelow) c.bottom + dims.gap else c.top - dims.gap - dims.menuH
            val x = c.left.coerceIn(dims.margin, dims.w - dims.margin - dims.menuW)
            return Rect(Offset(x, y), Size(dims.menuW, dims.menuH))
        }

        // Dim the page. It follows the menu and the panels, so it never blinks between them.
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val k = maxOf(menuT.value, songPanel.t.value, songsPanel.t.value).coerceIn(0f, 1f)
                    drawRect(Color.Black.copy(alpha = 0.5f * k))
                }
                .clickable(remember { MutableInteractionSource() }, indication = null, enabled = !songPanel.open && !songsPanel.open) { dismissMenu() },
        )

        // The lifted item: starts exactly as it sits in the list and rises out of it.
        val t = menuT.value
        val r = if (vanish) cardTarget else cardRect(t)
        Box(
            Modifier
                .offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                .size(with(density) { r.width.toDp() }, with(density) { r.height.toDp() })
                .graphicsLayer {
                    val m = menuT.value
                    val tc = m.coerceIn(0f, 1f)
                    // A slight lift past full size while the spring overshoots; once deleted, it sinks away.
                    val lift = if (vanish) lerp(0.6f, 1.02f, tc) else 1f + (if (tg.style is HoldStyle.Tile) 0.05f else 0.02f) * m
                    scaleX = lift
                    scaleY = lift
                    if (vanish) alpha = tc
                    if (tg.style == HoldStyle.Row) {
                        shape = RoundedCornerShape(lerp(0f, dims.corner, tc))
                        clip = true
                        shadowElevation = lerp(0f, 24.dp.toPx(), tc)
                    }
                }
                .then(
                    if (tg.style == HoldStyle.Row) Modifier
                        // Starts as the opaque page row, clears into the app's frosted glass.
                        .glassBlur(haze, p, thick = true)
                        .drawBehind { drawRect(lerp(p.bg, Color.White.copy(alpha = 0.07f), menuT.value.coerceIn(0f, 1f))) }
                    else Modifier,
                )
                .clickable(remember { MutableInteractionSource() }, indication = null) {
                    tg.onOpen()
                    dismissMenu()
                },
        ) {
            when (val style = tg.style) {
                HoldStyle.Row -> Row(
                    Modifier.fillMaxSize().padding(start = lerp(20f, 12f, t.coerceIn(0f, 1f)).dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Art(tg.subject.imageUrl, Modifier.size(if (tg.subject is HoldSubject.Song) 48.dp else 56.dp), corner = 6.dp)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(tg.subject.title, style = Type.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(tg.subject.subtitle, style = Type.Footnote, color = p.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                is HoldStyle.Tile -> Column(Modifier.width(style.artSize)) {
                    Art(
                        tg.subject.imageUrl,
                        Modifier.size(style.artSize).graphicsLayer {
                            shape = RoundedCornerShape(10.dp)
                            shadowElevation = lerp(0f, 22.dp.toPx(), menuT.value.coerceIn(0f, 1f))
                        },
                        corner = 10.dp,
                    )
                    Text(tg.subject.title, style = Type.Footnote, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 7.dp))
                    Text(tg.subject.subtitle, style = Type.Footnote, color = p.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        // The menu unfolds from the card's corner. Hidden while a panel it turned into is out.
        val m = menuRect()
        if (!panelShowing) {
            val originX = if (m.left > cardTarget.left + 1f) 0.88f else 0.12f
            GlassBox(
                haze,
                RoundedCornerShape(18.dp),
                Modifier
                    .offset { IntOffset(m.left.roundToInt(), m.top.roundToInt()) }
                    .width(MenuWidth)
                    .graphicsLayer {
                        val s = menuT.value.coerceAtLeast(0f)
                        transformOrigin = TransformOrigin(originX, if (menuBelow) 0f else 1f)
                        scaleX = s
                        scaleY = s
                    },
                thick = true,
            ) {
                Column {
                    entries.forEachIndexed { i, e ->
                        if (i > 0) HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.1f))
                        MenuItem(e)
                    }
                }
            }
        }

        // Panels grow out of the menu (the + of the first item becomes their ×), and when
        // closed they collapse back down into the held item.
        val origin = remember(tg, menuBelow, overlayPos, entries.size) {
            with(density) {
                PanelOrigin(
                    rect = { if (panelHome) row else menuRect() },
                    cornerPx = { if (panelHome) 0f else dims.corner },
                    color = MenuColor,
                    icon = {
                        if (panelHome) {
                            if (tg.style == HoldStyle.Row) Offset(row.right - 32.dp.toPx(), row.center.y) else row.center
                        } else menuRect().let { Offset(it.right - 30.dp.toPx(), it.top + MenuItemHeight.toPx() / 2) }
                    },
                    iconSize = { if (panelHome) 0f else 21f },
                )
            }
        }
        (tg.subject as? HoldSubject.Song)?.let { s ->
            AddToPanel(
                state = songPanel,
                song = s.song,
                origin = origin,
                remote = remote,
                drawScrim = false,
                haze = haze,
                onClose = { closePanel(songPanel) },
            )
        }
        (tg.subject as? HoldSubject.Playlist)?.let { s ->
            AddSongsPanel(
                state = songsPanel,
                playlist = s.playlist,
                origin = origin,
                remote = remote,
                haze = haze,
                onClose = { closePanel(songsPanel) },
            )
        }
    }
}

@Composable
private fun MenuItem(e: MenuEntry) {
    val bg by animateColorAsState(e.highlight, tween(220), label = "menuHighlight")
    Row(
        Modifier.fillMaxWidth().height(MenuItemHeight).background(bg).rowPress(e.onClick).padding(start = 16.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(e.label, style = Type.Body, color = if (e.tint == Destructive) Destructive else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (e.busy) {
            CircularProgressIndicator(color = e.tint, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
        } else {
            Icon(e.icon, null, tint = e.tint, modifier = Modifier.size(21.dp))
        }
    }
}
