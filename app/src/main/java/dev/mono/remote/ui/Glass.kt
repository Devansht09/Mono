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
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.foundation.layout.BoxScope
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import dev.chrisbanes.haze.HazeEffectScope
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * Liquid Glass. Layered the way Apple's material is:
 *  1. the backdrop, blurred and tinted (Haze), its colours lifted (vibrancy);
 *  2. a lens: near the rim the glass bends light, so the backdrop is pulled in and slightly
 *     magnified, with a faint colour split (Android 13+, an AGSL shader);
 *  3. a specular rim that catches light from the top left, and a softer kick on the far edge.
 *
 * The lens refracts everything drawn inside it, so put this on a surface with no content
 * (`Box(Modifier.matchParentSize().liquidGlass(...))` behind the content): see [GlassBox].
 * [thick] is the denser variant for panels and menus full of text.
 */
fun Modifier.liquidGlass(
    state: HazeState,
    shape: Shape,
    palette: MonoPalette,
    elevation: Dp = 18.dp,
    thick: Boolean = false,
): Modifier = composed {
    val lens = remember { GlassLens.create() }
    this
        .shadow(elevation, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.55f))
        .graphicsLayer {
            this.shape = shape
            clip = true
            renderEffect = lens?.effect(this, shape.createOutline(size, LayoutDirection.Ltr, this))
        }
        .hazeEffect(state) { glassMaterial(palette, thick) }
        .then(if (lens != null && lens.refracts) Modifier.glassSheen() else Modifier.glassSheen().glassRim(shape))
}

/** A box whose background is [liquidGlass]; [content] sits on the glass, untouched by the lens. */
@Composable
fun GlassBox(
    haze: HazeState,
    shape: Shape,
    modifier: Modifier = Modifier,
    elevation: Dp = 18.dp,
    thick: Boolean = false,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier, contentAlignment = contentAlignment) {
        Box(Modifier.matchParentSize().liquidGlass(haze, shape, LocalPalette.current, elevation, thick))
        content()
    }
}

/** The blur and tint shared by every glass surface (panels that draw their own edge use it too). */
fun HazeEffectScope.glassMaterial(palette: MonoPalette, thick: Boolean = false) {
    backgroundColor = palette.bg
    // Blur a downscaled copy: visually identical for a frosted look, far cheaper per frame.
    inputScale = HazeInputScale.Auto
    blurRadius = if (thick) 28.dp else 18.dp
    noiseFactor = 0.02f
    tints = if (thick) listOf(HazeTint(palette.glassTint), HazeTint(palette.glassThick)) else listOf(HazeTint(palette.glassTint))
    fallbackTint = HazeTint(palette.glassFallback)
}

/** Just the frosted blur + tint of [liquidGlass], for surfaces that draw their own edge. */
fun Modifier.glassBlur(state: HazeState, palette: MonoPalette, thick: Boolean = false): Modifier =
    this.hazeEffect(state) { glassMaterial(palette, thick) }

/** Light falling on the top of the glass. */
private fun Modifier.glassSheen() = background(
    Brush.verticalGradient(
        0f to Color.White.copy(alpha = 0.08f),
        0.45f to Color.White.copy(alpha = 0.015f),
        1f to Color.White.copy(alpha = 0.035f),
    ),
)

/** Drawn rim, for phones without the lens shader. */
private fun Modifier.glassRim(shape: Shape) = border(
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

/**
 * The glass's optics as a RenderEffect over its own layer: vibrancy on Android 12+, plus the
 * lens and specular rim on Android 13+. Effects are rebuilt only when the size or corner changes.
 */
private class GlassLens private constructor(val refracts: Boolean) {
    private var shader: Any? = null
    private var cached: androidx.compose.ui.graphics.RenderEffect? = null
    private var key = Triple(0f, 0f, -1f)

    fun effect(d: Density, outline: Outline): androidx.compose.ui.graphics.RenderEffect? {
        val b = outline.bounds
        val w = b.width
        val h = b.height
        if (w < 1f || h < 1f) return null
        val radius = when (outline) {
            is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
            is Outline.Rectangle -> 0f
            else -> minOf(w, h) / 2f
        }.coerceAtMost(minOf(w, h) / 2f)
        val k = Triple(w, h, radius)
        if (k == key && cached != null) return cached
        key = k
        val saturate = android.graphics.RenderEffect.createColorFilterEffect(
            android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(1.7f) }),
        )
        cached = if (refracts && Build.VERSION.SDK_INT >= 33) {
            lens(d, w, h, radius, saturate)
        } else {
            saturate
        }.asComposeRenderEffect()
        return cached
    }

    @RequiresApi(33)
    private fun lens(d: Density, w: Float, h: Float, radius: Float, inner: android.graphics.RenderEffect): android.graphics.RenderEffect {
        val s = (shader as? RuntimeShader) ?: RuntimeShader(LENS_SKSL).also { shader = it }
        val minSide = minOf(w, h)
        // The bend reaches about 40% into small shapes, at most 24dp into big ones.
        val rim = minOf(minSide * 0.42f, with(d) { 24.dp.toPx() })
        s.setFloatUniform("size", w, h)
        s.setFloatUniform("radius", radius)
        s.setFloatUniform("rim", rim)
        s.setFloatUniform("depth", rim * 0.55f)
        s.setFloatUniform("line", with(d) { 1.1.dp.toPx() })
        s.setFloatUniform("light", 0.55f)
        return android.graphics.RenderEffect.createChainEffect(
            android.graphics.RenderEffect.createRuntimeShaderEffect(s, "content"),
            inner,
        )
    }

    companion object {
        fun create(): GlassLens? = when {
            Build.VERSION.SDK_INT >= 33 -> GlassLens(refracts = true)
            Build.VERSION.SDK_INT >= 31 -> GlassLens(refracts = false)
            else -> null
        }
    }
}

/**
 * AGSL. Signed distance to the rounded rect gives the rim normal; samples are pulled inward
 * along it with a convex (circular) profile, red and blue a little apart. The rim highlight is
 * brightest where the edge faces the light.
 */
private const val LENS_SKSL = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float rim;
uniform float depth;
uniform float line;
uniform float light;

float sdf(float2 p) {
    float2 h = size * 0.5;
    float2 q = abs(p - h) - (h - radius);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}

half4 main(float2 p) {
    float d = sdf(p);
    if (d > 1.0) return half4(0.0);
    float2 e = float2(0.75, 0.0);
    float2 g = float2(sdf(p + e.xy) - sdf(p - e.xy), sdf(p + e.yx) - sdf(p - e.yx));
    float gl = length(g);
    float2 n = gl > 0.0001 ? g / gl : float2(0.0, 0.0);

    // 0 in the flat middle, 1 right at the edge.
    float x = clamp(1.0 + d / rim, 0.0, 1.0);
    float bend = 1.0 - sqrt(max(1.0 - x * x, 0.0));
    float2 off = n * (bend * depth);

    half4 c = content.eval(p - off);
    c.r = content.eval(p - off * 1.10).r;
    c.b = content.eval(p - off * 0.90).b;

    float2 L = float2(-0.55, -0.835);
    float f = dot(n, L);
    float spec = pow(max(f, 0.0), 2.0) + 0.5 * pow(max(-f, 0.0), 2.0);
    float band = 1.0 - smoothstep(0.0, line * 2.0, -d);
    float glow = x * x * x * 0.16;
    float hl = light * (band * (0.28 + 0.72 * spec) + glow * (0.35 + 0.65 * spec));
    c.rgb = c.rgb + half3(hl) * (1.0 - c.rgb * 0.5);
    c.a = max(c.a, half(hl));

    float cover = clamp(0.5 - d, 0.0, 1.0);
    return c * half(cover);
}
"""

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
