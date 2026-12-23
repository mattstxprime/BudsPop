package com.matias.budspop.overlay

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.VisualMode
import java.io.File

object ImageAssetCache {
    @Volatile
    private var defaultBitmap: ImageBitmap? = null

    fun prewarm(context: Context) {
        if (defaultBitmap != null) return
        Thread {
            getDefaultBitmap(context.applicationContext)
        }.start()
    }

    fun getDefaultBitmap(context: Context): ImageBitmap? {
        defaultBitmap?.let { return it }
        return runCatching {
            context.assets.open("images/redmi_buds_6_play.png").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }.getOrNull()?.also { defaultBitmap = it }
    }
}

@Composable
fun VisualShowcaseContent(
    config: BudsConfig,
    modifier: Modifier = Modifier
) {
    when (config.visualMode) {
        VisualMode.VIDEO -> {
            val videoPath = config.customVideoPath
            if (videoPath != null && File(videoPath).exists()) {
                VideoLoopView(videoPath = videoPath, modifier = modifier)
            } else {
                Fast2DImageView(customImagePath = config.customImagePath, modifier = modifier)
            }
        }
        VisualMode.IMAGE -> {
            Fast2DImageView(customImagePath = config.customImagePath, modifier = modifier)
        }
    }
}

@Composable
fun Fast2DImageView(
    customImagePath: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val customFile = remember(customImagePath) {
        customImagePath?.let { File(it) }?.takeIf { it.exists() }
    }

    if (customFile == null) {
        // Pre-decoded ImageBitmap in RAM -> 0ms I/O, 120fps GPU draw
        val bitmap = remember { ImageAssetCache.getDefaultBitmap(context) }
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "Buds",
                contentScale = ContentScale.Fit,
                modifier = modifier
            )
        }
    } else {
        val imageLoader = remember(context) {
            ImageLoader.Builder(context)
                .components { add(ImageDecoderDecoder.Factory()) }
                .build()
        }
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(customFile)
                .crossfade(false)
                .build(),
            imageLoader = imageLoader,
            contentDescription = "Buds",
            contentScale = ContentScale.Fit,
            modifier = modifier
        )
    }
}

@Composable
fun VideoLoopView(
    videoPath: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val player = remember(videoPath) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(videoPath))))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    Box(
        modifier = modifier.edgeFadeMask(),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: android.graphics.SurfaceTexture, w: Int, h: Int) {
                            player.setVideoSurface(Surface(st))
                        }
                        override fun onSurfaceTextureSizeChanged(st: android.graphics.SurfaceTexture, w: Int, h: Int) = Unit
                        override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture): Boolean {
                            player.setVideoSurface(null)
                            return true
                        }
                        override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) = Unit
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun Modifier.edgeFadeMask(): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        drawRect(
            brush = Brush.verticalGradient(
                0.0f to Color.Transparent,
                0.08f to Color.Black,
                0.88f to Color.Black,
                1.0f to Color.Transparent
            ),
            blendMode = BlendMode.DstIn
        )
        drawRect(
            brush = Brush.horizontalGradient(
                0.0f to Color.Transparent,
                0.06f to Color.Black,
                0.94f to Color.Black,
                1.0f to Color.Transparent
            ),
            blendMode = BlendMode.DstIn
        )
    }
