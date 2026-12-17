package dev.mono.remote.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * "Liquid glass": a real backdrop blur of whatever is behind (API 31+), a translucent tint,
 * a soft top sheen and a bright specular rim that fades around the edge.
 */
fun Modifier.liquidGlass(
    state: HazeState,
    shape: Shape,
    palette: MonoPalette,
    elevation: Dp = 18.dp,
): Modifier = this
    .shadow(elevation, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.55f))
    .clip(shape)
    .hazeEffect(state) {
        backgroundColor = palette.bg
        // Blur a downscaled copy: visually identical for a frosted look, far cheaper per frame.
        inputScale = HazeInputScale.Auto
        blurRadius = 26.dp
        noiseFactor = 0.03f
        tints = listOf(HazeTint(palette.glassTint))
        fallbackTint = HazeTint(palette.glassFallback)
    }
    .background(
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.10f),
            0.5f to Color.White.copy(alpha = 0.03f),
            1f to Color.White.copy(alpha = 0.06f),
        ),
    )
    .border(
        width = 0.8.dp,
        brush = Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.55f),
            0.35f to Color.White.copy(alpha = 0.08f),
            0.7f to Color.White.copy(alpha = 0.05f),
            1f to Color.White.copy(alpha = 0.28f),
            start = Offset.Zero,
            end = Offset.Infinite,
        ),
        shape = shape,
    )

/** Just the frosted blur + tint of [liquidGlass], for surfaces that draw their own edge. */
fun Modifier.glassBlur(state: HazeState, palette: MonoPalette): Modifier = this.hazeEffect(state) {
    backgroundColor = palette.bg
    inputScale = HazeInputScale.Auto
    blurRadius = 26.dp
    noiseFactor = 0.03f
    tints = listOf(HazeTint(palette.glassTint))
    fallbackTint = HazeTint(palette.glassFallback)
}

/** Springy press-to-shrink, no ripple. */
fun Modifier.pressable(
    enabled: Boolean = true,
    scaleTo: Float = 0.94f,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) scaleTo else 1f, Motion.press(), label = "press")
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interaction, indication = null, enabled = enabled, onClick = onClick)
}

/** List-row press: a quick grey highlight, like a table cell. */
fun Modifier.rowPress(onClick: () -> Unit): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg by animateColorAsState(
        if (pressed) Color.White.copy(alpha = 0.09f) else Color.Transparent,
        if (pressed) tween(0) else tween(320),
        label = "row",
    )
    this
        .background(bg)
        .clickable(interaction, indication = null, onClick = onClick)
}

/** Square artwork with a hairline edge and a placeholder note. */
@Composable
fun Art(
    url: String?,
    modifier: Modifier = Modifier,
    corner: Dp = 8.dp,
    liked: Boolean = false,
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(corner)
    Box(
        modifier
            .clip(shape)
            .background(
                if (liked) Brush.linearGradient(listOf(Color(0xFFFF6B88), Accent, Color(0xFF8E2DE2)))
                else Brush.linearGradient(listOf(p.elevated, p.surface)),
            )
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (liked) Icons.Rounded.Favorite else Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = if (liked) Color.White else p.tertiary,
            modifier = Modifier.fillMaxSize(0.38f),
        )
        if (url != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(220).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Small glyph button with press feedback. */
@Composable
fun GlyphButton(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    tint: Color = Color.White,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier.pressable(enabled = enabled, scaleTo = 0.82f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = if (enabled) tint else tint.copy(alpha = 0.35f), modifier = Modifier.size(size))
    }
}

/** Animated "now playing" bars. Freeze when paused. */
@Composable
fun PlayingBars(playing: Boolean, modifier: Modifier = Modifier, color: Color = Accent) {
    val t = rememberInfiniteTransition(label = "bars")
    val speeds = listOf(520, 380, 610)
    val heights = speeds.mapIndexed { i, ms ->
        t.animateFloat(
            initialValue = 0.25f + i * 0.1f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(ms, easing = LinearEasing), RepeatMode.Reverse),
            label = "bar$i",
        )
    }
    Row(modifier.height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
        heights.forEachIndexed { i, h ->
            val frac = if (playing) h.value else 0.3f + i * 0.15f
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight(frac)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(color),
            )
        }
    }
}
