package dev.mono.remote.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import dev.mono.remote.data.MotionArt
import java.io.File
import kotlin.math.roundToInt

/** Height of a tall animated cover relative to its width. */
const val TallAspect = 4f / 3f

/** Animated covers loop, so they're kept on disk: each one is downloaded once, not once per loop. */
@OptIn(UnstableApi::class)
private object MotionCache {
    private var cache: SimpleCache? = null

    @Synchronized
    fun source(context: Context): CacheDataSource.Factory {
        val app = context.applicationContext
        val c = cache ?: SimpleCache(
            File(app.cacheDir, "motion"),
            LeastRecentlyUsedCacheEvictor(200L * 1024 * 1024),
            StandaloneDatabaseProvider(app),
        ).also { cache = it }
        return CacheDataSource.Factory()
            .setCache(c)
            .setUpstreamDataSourceFactory(DefaultHttpDataSource.Factory().setUserAgent("Mono/1.0"))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}

/**
 * The album's animated cover, on top of the still one: silent and looping. Invisible until its
 * first frame is ready, so a slow or failed download just leaves the still cover.
 */
@OptIn(UnstableApi::class)
@Composable
fun MotionCover(
    art: MotionArt,
    play: Boolean,
    /** Called once with the video's view when its first frame is showing. */
    onReady: (grab: (width: Int, height: Int) -> Bitmap?) -> Unit,
    onGone: () -> Unit,
    /** Which part shows when it's cropped: 0 = its top, 0.5 = its middle. */
    bias: () -> Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    val currentOnReady by rememberUpdatedState(onReady)
    val currentOnGone by rememberUpdatedState(onGone)
    val view = remember { TextureView(context) }
    val player = remember {
        // Mobile data gets a lighter stream.
        val metered = context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(HlsMediaSource.Factory(MotionCache.source(context)))
            .build().apply {
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .setMaxVideoBitrate(if (metered) 1_800_000 else 5_500_000)
                    // Always the same variant, so every loop comes from the cache.
                    .setForceHighestSupportedBitrate(true)
                    .build()
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                setVideoTextureView(view)
                setMediaItem(MediaItem.fromUri(art.url))
            }
    }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                if (ready) return
                ready = true
                currentOnReady { w, h -> if (view.isAvailable) view.getBitmap(w, h) else null }
            }
        }
        player.addListener(listener)
        onDispose {
            currentOnGone()
            player.removeListener(listener)
            player.release()
        }
    }
    // In the background the video decoder is given back; the last frame stays up meanwhile.
    LifecycleStartEffect(player) {
        player.prepare()
        onStopOrDispose { player.stop() }
    }
    LaunchedEffect(player, play) { player.playWhenReady = play }

    val shown by animateFloatAsState(if (ready) 1f else 0f, tween(500), label = "motion")
    AndroidView(
        factory = { view },
        modifier = modifier
            // The video's own shape, centred and cropped by the cover around it.
            .layout { m, c ->
                val w = c.maxWidth
                val h = maxOf(c.maxHeight, (w * if (art.tall) TallAspect else 1f).roundToInt())
                val vw = if (art.tall) maxOf(w, (h / TallAspect).roundToInt()) else maxOf(w, h)
                val pl = m.measure(Constraints.fixed(vw, h))
                layout(w, c.maxHeight) { pl.place((w - vw) / 2, ((c.maxHeight - h) * bias()).roundToInt()) }
            }
            // Never fully transparent: the view has to draw once for the video to start.
            .graphicsLayer { alpha = shown.coerceAtLeast(0.01f) },
    )
}

/** How much of a tall cover's surplus is cropped off its top on the full player (the rest at the bottom). */
const val CoverBias = 0.15f

/**
 * Dissolves the full-width cover into the [dev.mono.remote.data.Backdrop] behind it, quickly at
 * the top and slowly at the bottom. [amount] 0 leaves the plain picture. Needs an offscreen layer.
 */
fun DrawScope.coverEdges(r: Rect, amount: Float) {
    if (amount <= 0f || r.isEmpty) return
    fun keep(a: Float) = Color.Black.copy(alpha = 1f - amount * (1f - a))
    drawRect(
        Brush.verticalGradient(
            0f to keep(0f),
            0.03f to keep(0.35f),
            0.07f to keep(0.85f),
            0.10f to Color.Black,
            0.72f to Color.Black,
            0.80f to keep(0.85f),
            0.88f to keep(0.5f),
            0.95f to keep(0.15f),
            1f to keep(0f),
            startY = r.top, endY = r.bottom,
        ),
        // A pixel over on each side, so no hairline of the picture survives.
        topLeft = r.topLeft - Offset(1f, 1f),
        size = androidx.compose.ui.geometry.Size(r.width + 2f, r.height + 2f),
        blendMode = BlendMode.DstIn,
    )
}

fun Modifier.coverEdges(amount: () -> Float): Modifier = drawWithContent {
    drawContent()
    coverEdges(Rect(Offset.Zero, size), amount())
}
