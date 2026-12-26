package dev.mono.remote.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.mono.remote.data.OutputKind

/** The playback device's glyph, drawn in the current content colour. */
@Composable
fun OutputIcon(kind: OutputKind, description: String) {
    when (kind) {
        OutputKind.Phone -> Glyph(description) { airPlay(it) }
        OutputKind.AirPods -> Glyph(description) { c -> bothEars { airPod(c) } }
        OutputKind.AirPodsPro -> Glyph(description) { c -> bothEars { airPodPro(c) } }
        OutputKind.AirPodsMax -> Glyph(description) { airPodsMax(it) }
        OutputKind.Headphones -> Icon(Icons.Rounded.Headphones, description, Modifier.size(24.dp))
        OutputKind.Speaker -> Icon(Icons.Rounded.Speaker, description, Modifier.size(24.dp))
        OutputKind.Car -> Icon(Icons.Rounded.DirectionsCar, description, Modifier.size(24.dp))
        OutputKind.Tv -> Icon(Icons.Rounded.Tv, description, Modifier.size(24.dp))
        OutputKind.Computer -> Icon(Icons.Rounded.Computer, description, Modifier.size(24.dp))
    }
}

/** Draws on a 24 x 24 grid, scaled up to the icon's size. */
@Composable
private fun Glyph(description: String, draw: DrawScope.(Color) -> Unit) {
    val color = LocalContentColor.current
    Canvas(
        Modifier
            .size(28.dp)
            // Offscreen: the gaps between parts are cut out.
            .graphicsLayer { alpha = color.alpha; compositingStrategy = CompositingStrategy.Offscreen },
        contentDescription = description,
    ) {
        scale(size.width / 24f, pivot = Offset.Zero) { draw(color.copy(alpha = 1f)) }
    }
}

private fun DrawScope.bothEars(left: DrawScope.() -> Unit) {
    left()
    scale(-1f, 1f, pivot = Offset(12f, 12f)) { left() }
}

private fun DrawScope.slot(center: Offset, length: Float, width: Float, degrees: Float) = rotate(degrees, center) {
    drawRoundRect(
        Color.Black, Offset(center.x - length / 2, center.y - width / 2), Size(length, width),
        CornerRadius(width / 2), blendMode = BlendMode.Clear,
    )
}

/** Left AirPod Pro: round body, silicone tip facing out, short detached stem. */
private fun DrawScope.airPodPro(c: Color) {
    val body = Path().apply {
        moveTo(8.0f, 4.6f)
        cubicTo(10.2f, 4.6f, 11.6f, 6.2f, 11.6f, 8.2f)
        cubicTo(11.6f, 10.4f, 10.0f, 12.1f, 7.6f, 12.7f)
        lineTo(6.0f, 12.7f)
        lineTo(3.9f, 8.1f)
        cubicTo(4.5f, 6.0f, 6.0f, 4.6f, 8.0f, 4.6f)
        close()
    }
    drawPath(body, c)
    slot(Offset(8.8f, 7.3f), 2.0f, 0.95f, -42f)
    // The tip, with a gap around it.
    drawCircle(Color.Black, 3.45f, Offset(3.7f, 10.7f), blendMode = BlendMode.Clear)
    drawCircle(c.copy(alpha = 0.5f), 2.85f, Offset(3.7f, 10.7f))
    slot(Offset(2.8f, 11.1f), 1.7f, 0.85f, 50f)
    drawRoundRect(c, Offset(5.8f, 13.4f), Size(2.75f, 6.1f), CornerRadius(0.8f))
}

/** Left AirPod: smooth body flowing into a longer stem, no silicone tip. */
private fun DrawScope.airPod(c: Color) {
    val body = Path().apply {
        moveTo(7.2f, 3.4f)
        cubicTo(9.6f, 3.4f, 11.2f, 5.0f, 11.2f, 7.2f)
        lineTo(11.2f, 19.4f)
        cubicTo(11.2f, 20.2f, 10.7f, 20.7f, 9.9f, 20.7f)
        cubicTo(9.1f, 20.7f, 8.6f, 20.2f, 8.6f, 19.4f)
        lineTo(8.6f, 11.2f)
        cubicTo(7.6f, 12.2f, 5.6f, 12.6f, 4.0f, 11.6f)
        cubicTo(2.2f, 10.5f, 1.6f, 8.2f, 2.6f, 6.2f)
        cubicTo(3.5f, 4.4f, 5.2f, 3.4f, 7.2f, 3.4f)
        close()
    }
    drawPath(body, c)
    slot(Offset(4.7f, 8.2f), 2.6f, 1.05f, 62f)
    slot(Offset(9.1f, 6.2f), 1.5f, 0.8f, 45f)
}

/** AirPods Max: thin headband, tall rounded cups. */
private fun DrawScope.airPodsMax(c: Color) {
    val band = Path().apply {
        moveTo(4.6f, 11.6f)
        cubicTo(4.6f, 5.6f, 7.4f, 3.2f, 12f, 3.2f)
        cubicTo(16.6f, 3.2f, 19.4f, 5.6f, 19.4f, 11.6f)
    }
    drawPath(band, c, style = Stroke(1.5f, cap = StrokeCap.Round))
    bothEars {
        drawRoundRect(c, Offset(2.0f, 11.2f), Size(4.0f, 9.4f), CornerRadius(1.9f))
        drawRoundRect(c.copy(alpha = 0.5f), Offset(6.6f, 11.8f), Size(1.9f, 8.2f), CornerRadius(0.95f))
    }
}

/** Sound waves over a triangle: music on this phone, tap to send it elsewhere. */
private fun DrawScope.airPlay(c: Color) {
    val center = Offset(12f, 11.4f)
    for (radius in floatArrayOf(8.7f, 5.8f, 2.9f)) {
        drawArc(
            c, startAngle = 135f, sweepAngle = 270f, useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius), size = Size(radius * 2, radius * 2),
            style = Stroke(1.55f, cap = StrokeCap.Round),
        )
    }
    val triangle = Path().apply { moveTo(12f, 13.6f); lineTo(17.3f, 20.2f); lineTo(6.7f, 20.2f); close() }
    val soft = Stroke(3.4f, join = StrokeJoin.Round)
    drawPath(triangle, Color.Black, style = soft, blendMode = BlendMode.Clear)
    drawPath(triangle, c)
    drawPath(triangle, c, style = Stroke(1.2f, join = StrokeJoin.Round))
}
