package com.matias.budspop.overlay

import android.content.Context
import android.net.Uri
import android.opengl.Matrix
import android.view.Choreographer
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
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
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.View
import com.google.android.filament.android.UiHelper
import com.google.android.filament.utils.ModelViewer
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.VisualMode
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer

object GlbAssetCache {
    @Volatile
    private var defaultBytes: ByteArray? = null

    fun prewarm(context: Context) {
        if (defaultBytes != null) return
        Thread {
            getDefaultBytes(context.applicationContext)
        }.start()
    }

    fun getDefaultBytes(context: Context): ByteArray? {
        defaultBytes?.let { return it }
        return runCatching {
            context.assets.open("models/default_buds.glb").use { it.readBytes() }
        }.getOrNull()?.also { defaultBytes = it }
    }
}

@Composable
fun VisualShowcaseContent(
    config: BudsConfig,
    modifier: Modifier = Modifier
) {
    when (config.visualMode) {
        VisualMode.MODEL_3D -> Filament3DView(
            customModelPath = config.customModelPath,
            modifier = modifier
        )
        VisualMode.VIDEO -> {
            val videoPath = config.customVideoPath
            if (videoPath != null && File(videoPath).exists()) {
                VideoLoopView(videoPath = videoPath, modifier = modifier)
            } else {
                Filament3DView(customModelPath = config.customModelPath, modifier = modifier)
            }
        }
        VisualMode.IMAGE -> {
            val imagePath = config.customImagePath
            if (imagePath != null && File(imagePath).exists()) {
                ImageShowcaseView(imagePath = imagePath, modifier = modifier)
            } else {
                Filament3DView(customModelPath = config.customModelPath, modifier = modifier)
            }
        }
    }
}

@Composable
fun Filament3DView(
    customModelPath: String?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val textureView = remember {
        TextureView(context).apply {
            isOpaque = false
        }
    }

    DisposableEffect(customModelPath) {
        val engine = Engine.create()
        val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK).apply {
            isOpaque = false
        }
        val modelViewer = ModelViewer(
            textureView = textureView,
            engine = engine,
            uiHelper = uiHelper
        )

        modelViewer.scene.skybox = null
        modelViewer.view.blendMode = View.BlendMode.TRANSLUCENT
        modelViewer.renderer.clearOptions = modelViewer.renderer.clearOptions.apply {
            clear = true
        }

        val keyLight = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(1.0f, 0.98f, 0.95f)
            .intensity(110_000.0f)
            .direction(-0.4f, -0.7f, -0.6f)
            .build(engine, keyLight)
        modelViewer.scene.addEntity(keyLight)

        val fillLight = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL)
            .color(0.8f, 0.9f, 1.0f)
            .intensity(45_000.0f)
            .direction(0.6f, 0.3f, 0.5f)
            .build(engine, fillLight)
        modelViewer.scene.addEntity(fillLight)

        val ibl = IndirectLight.Builder()
            .irradiance(1, floatArrayOf(0.6f, 0.62f, 0.68f))
            .intensity(34_000.0f)
            .build(engine)
        modelViewer.scene.indirectLight = ibl

        val glbBytes = loadGlbBytes(context, customModelPath)
        val baseTransform = FloatArray(16)
        var hasBaseTransform = false

        if (glbBytes != null) {
            modelViewer.loadModelGlb(ByteBuffer.wrap(glbBytes))
            modelViewer.transformToUnitCube()
            modelViewer.asset?.let { asset ->
                val tm = engine.transformManager
                val inst = tm.getInstance(asset.root)
                if (inst != 0) {
                    tm.getTransform(inst, baseTransform)
                    hasBaseTransform = true
                }
            }
        }

        val rotMatrix = FloatArray(16)
        val finalMatrix = FloatArray(16)
        val startNanos = System.nanoTime()
        var disposed = false

        val frameCallback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (disposed) return
                Choreographer.getInstance().postFrameCallback(this)

                if (hasBaseTransform) {
                    val elapsedSec = (frameTimeNanos - startNanos) / 1_000_000_000.0f
                    val angleDeg = (elapsedSec * 32.0f) % 360.0f
                    Matrix.setIdentityM(rotMatrix, 0)
                    Matrix.rotateM(rotMatrix, 0, angleDeg, 0f, 1f, 0f)
                    Matrix.multiplyMM(finalMatrix, 0, rotMatrix, 0, baseTransform, 0)

                    modelViewer.asset?.let { asset ->
                        val tm = engine.transformManager
                        val inst = tm.getInstance(asset.root)
                        if (inst != 0) {
                            tm.setTransform(inst, finalMatrix)
                        }
                    }
                }
                modelViewer.render(frameTimeNanos)
            }
        }
        Choreographer.getInstance().postFrameCallback(frameCallback)

        onDispose {
            disposed = true
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            modelViewer.destroyModel()
            modelViewer.scene.remove(keyLight)
            modelViewer.scene.remove(fillLight)
            engine.destroyEntity(keyLight)
            engine.destroyEntity(fillLight)
            EntityManager.get().destroy(keyLight)
            EntityManager.get().destroy(fillLight)
            engine.destroyIndirectLight(ibl)
            uiHelper.detach()
        }
    }

    AndroidView(
        factory = { textureView },
        modifier = modifier
    )
}

private fun loadGlbBytes(context: Context, customPath: String?): ByteArray? {
    if (customPath != null) {
        val file = File(customPath)
        if (file.exists()) {
            return runCatching { file.readBytes() }.getOrNull()
        }
    }
    return GlbAssetCache.getDefaultBytes(context)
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

@Composable
fun ImageShowcaseView(
    imagePath: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageLoader = remember(context) {
        ImageLoader.Builder(context)
            .components { add(ImageDecoderDecoder.Factory()) }
            .build()
    }

    val scale = remember { Animatable(0.92f) }
    val alpha = remember { Animatable(0f) }
    val offsetY = remember { Animatable(18f) }

    LaunchedEffect(imagePath) {
        launch { alpha.animateTo(1f, tween(220)) }
        launch {
            scale.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow))
        }
        launch {
            offsetY.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow))
        }
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(File(imagePath))
                .crossfade(false)
                .build(),
            imageLoader = imageLoader,
            contentDescription = "Buds visual",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                    translationY = offsetY.value
                }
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
