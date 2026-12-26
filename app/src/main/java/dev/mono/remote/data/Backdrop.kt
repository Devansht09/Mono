package dev.mono.remote.data

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.math.min

/**
 * The cover carried on across the whole screen: mirrored above and below itself and heavily
 * blurred, so the sharp cover can dissolve into it with matching colours all along its edges.
 * Lengths are in cover widths, measured from the cover's top.
 */
class Backdrop(val image: ImageBitmap) {
    companion object {
        const val Above = 0.3f
        const val Below = 2.5f
        private const val W = 72

        /** Brightness (0-255) the part below the cover is held to, for the white text on it. */
        private const val MaxLuma = 112f

        fun from(cover: Bitmap): Backdrop {
            val ch = (W * cover.height / cover.width).coerceAtLeast(2)
            val small = Bitmap.createScaledBitmap(cover, W, ch, true)
            val src = IntArray(W * ch)
            small.getPixels(src, 0, W, 0, 0, W, ch)
            val top = (Above * W).toInt()
            val h = top + (Below * W).toInt()
            var px = IntArray(W * h)
            for (y in 0 until h) {
                // Reflect back and forth over the cover's rows.
                val period = 2 * ch
                val m = Math.floorMod(y - top, period)
                val row = if (m < ch) m else period - 1 - m
                System.arraycopy(src, row * W, px, y * W, W)
            }
            repeat(3) { px = blur(px, W, h, 5) }
            for (y in top + ch * 9 / 10 until h) {
                val k = ((y - top - ch * 0.9f) / (W * 0.22f)).coerceIn(0f, 1f)
                for (i in y * W until (y + 1) * W) {
                    val c = px[i]
                    val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
                    val luma = 0.299f * r + 0.587f * g + 0.114f * b
                    val s = 1f - k * (1f - min(1f, MaxLuma / luma.coerceAtLeast(1f)))
                    px[i] = rgb((r * s).toInt(), (g * s).toInt(), (b * s).toInt())
                }
            }
            return Backdrop(Bitmap.createBitmap(px, W, h, Bitmap.Config.ARGB_8888).asImageBitmap())
        }

        private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

        /** One box-blur pass across and down; edges repeat their last pixel. */
        private fun blur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
            fun pass(s: IntArray, lines: Int, n: Int, at: (line: Int, i: Int) -> Int): IntArray {
                val out = IntArray(s.size)
                val size = 2 * radius + 1
                for (l in 0 until lines) for (i in 0 until n) {
                    var r = 0; var g = 0; var b = 0
                    for (d in -radius..radius) {
                        val c = s[at(l, (i + d).coerceIn(0, n - 1))]
                        r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
                    }
                    out[at(l, i)] = rgb(r / size, g / size, b / size)
                }
                return out
            }
            val across = pass(src, h, w) { l, i -> l * w + i }
            return pass(across, w, h) { l, i -> i * w + l }
        }
    }
}
