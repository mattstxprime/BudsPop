package com.matias.budspop.overlay

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.matias.budspop.R
import com.matias.budspop.audio.AudioRouter
import com.matias.budspop.battery.BatteryState
import com.matias.budspop.battery.BatteryStateRepository
import com.matias.budspop.data.BudsConfig
import com.matias.budspop.data.CardMediaMode
import com.matias.budspop.data.DismissMode
import com.matias.budspop.data.ThemeMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun ColorOsOverlayRoot(
    batteryState: BatteryState,
    config: BudsConfig,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val systemDark = isSystemInDarkTheme()
    val isDark = when (config.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (config.useDynamicColor) {
        if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        MaterialTheme.colorScheme
    }

    val accent = colorScheme.primary
    val dynamicGlowTriple = Triple(colorScheme.primary, colorScheme.secondary, colorScheme.tertiary)
    val configuration = LocalConfiguration.current
    val screenHeightDp = configuration.screenHeightDp
    val screenWidthDp = configuration.screenWidthDp
    val cardHeight = (screenHeightDp * 0.38f).coerceIn(220f, 340f).dp
    val horizontalPad = if (screenWidthDp >= 600) 24.dp else 14.dp

    // Observe unified live StateFlow so real L/R/Case updates appear in real time
    val liveState by BatteryStateRepository.batteryFlow.collectAsState()
    val effectiveBattery = liveState ?: batteryState

    // Synchronized reveal clocks starting on the exact same frame
    val enterProgress = remember { Animatable(0f) }
    val shaderProgress = remember { Animatable(0f) }
    var shaderTime by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var isDismissing by remember { mutableStateOf(false) }
    var infoRevealed by remember { mutableStateOf(false) }

    fun triggerDismiss() {
        if (isDismissing) return
        isDismissing = true
        scope.launch {
            launch { shaderProgress.animateTo(0f, tween(240)) }
            enterProgress.animateTo(0f, tween(240))
            onDismiss()
        }
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        Log.d("BudsPopTrigger", "Animation started for '${effectiveBattery.deviceName}'")
        val revealMs = config.revealDurationMs.toInt().coerceIn(300, 1500)
        launch {
            shaderProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = revealMs, easing = FastOutSlowInEasing)
            )
        }
        launch {
            val springStiffness = (320f * (750f / revealMs.toFloat())).coerceIn(110f, 450f)
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.74f,
                    stiffness = springStiffness
                )
            )
        }
        launch {
            val delayMs = config.dataDelayMs.coerceIn(0L, 5000L)
            if (delayMs > 0L) delay(delayMs)
            infoRevealed = true
        }
        val startNanos = withFrameNanos { it }
        while (isActive) {
            withFrameNanos { frameNanos ->
                shaderTime = (frameNanos - startNanos) / 1_000_000_000f
                if (config.enableBlurEffect) {
                    OverlayController.updateBlurProgress(shaderProgress.value)
                }
            }
        }
    }

    LaunchedEffect(config.dismissMode, config.displayDurationMs, config.dataDelayMs) {
        if (config.dismissMode == DismissMode.AUTO_TIMER) {
            delay(config.dataDelayMs.coerceIn(0L, 5000L) + config.displayDurationMs)
            if (!isDismissing) {
                isDismissing = true
                launch { shaderProgress.animateTo(0f, tween(240)) }
                enterProgress.animateTo(0f, tween(240))
                onDismiss()
            }
        }
    }

    val pushPx = with(density) { 40.dp.toPx() }
    val cardShape = RoundedCornerShape(32.dp)

    MaterialTheme(colorScheme = colorScheme) {
        // Root edge-to-edge Box covering 100% of physical screen
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { triggerDismiss() }
                .then(
                    if (config.enableBlurEffect) {
                        Modifier.progressiveBlurVeil(
                            isDark = isDark,
                            progressProvider = { shaderProgress.value.coerceIn(0f, 1f) }
                        )
                    } else Modifier
                )
                .then(
                    if (config.enableAuraEffect) {
                        Modifier.organicEdgeGlow(
                            config = config,
                            isDark = isDark,
                            dynamicColors = dynamicGlowTriple,
                            progressProvider = { shaderProgress.value.coerceIn(0f, 1f) },
                            timeProvider = { shaderTime }
                        )
                    } else Modifier
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            // Layer 1: Adaptive ColorOS-style floating video/glass card anchored at bottom
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .navigationBarsPadding()
                    .padding(horizontal = horizontalPad, vertical = 14.dp)
                    .height(cardHeight)
                    .graphicsLayer {
                        val p = enterProgress.value
                        val clamped = p.coerceAtLeast(0f)
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        val scale = 0.12f + 0.88f * clamped
                        scaleX = scale
                        scaleY = scale
                        translationY = (1f - p) * pushPx + dragOffsetY
                        alpha = (clamped / 0.25f).coerceIn(0f, 1f) * config.cardOpacity
                    }
                    .clip(cardShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (config.dismissMode == DismissMode.ON_INTERACT) {
                            triggerDismiss()
                        }
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dragOffsetY > 85f) triggerDismiss() else dragOffsetY = 0f
                            },
                            onVerticalDrag = { _, dragAmount ->
                                dragOffsetY = (dragOffsetY + dragAmount).coerceAtLeast(0f)
                            }
                        )
                    }
            ) {
                // Slot 0: Background Video Loop / Custom Image / Cinematic Mesh Shader
                CardBackgroundMediaLayer(
                    config = config,
                    isDark = isDark,
                    dynamicColors = dynamicGlowTriple,
                    isDismissing = isDismissing,
                    timeProvider = { shaderTime },
                    modifier = Modifier.fillMaxSize()
                )

                // Slot 1: Vertical readability gradient scrim + subtle 0.5dp top inner highlight
                val scrimBrush = if (isDark) {
                    Brush.verticalGradient(
                        0.0f to Color(0x660B0D12),
                        0.38f to Color(0x180B0D12),
                        0.68f to Color(0x880B0D12),
                        1.0f to Color(0xD80B0D12)
                    )
                } else {
                    Brush.verticalGradient(
                        0.0f to Color(0x77FFFFFF),
                        0.38f to Color(0x1AFFFFFF),
                        0.68f to Color(0x99F4F6FA),
                        1.0f to Color(0xE0F4F6FA)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(scrimBrush)
                )

                // Ultra-thin 0.5.dp top-only glass specular highlight
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.horizontalGradient(
                                0.0f to Color.Transparent,
                                0.25f to Color.White.copy(alpha = if (isDark) 0.35f else 0.70f),
                                0.75f to Color.White.copy(alpha = if (isDark) 0.35f else 0.70f),
                                1.0f to Color.Transparent
                            )
                        )
                )

                // Slot 2: Foreground Content (Header + Bottom Battery Row)
                val primaryText = if (isDark) Color(0xFFF8FAFC) else Color(0xFF0F172A)
                val secondaryText = if (isDark) Color(0xFFD4D4D8) else Color(0xFF334155)

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    AnimatedVisibility(
                        visible = infoRevealed,
                        enter = fadeIn(tween(380)) + slideInVertically(tween(380)) { -it / 4 },
                        exit = fadeOut(tween(150))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = effectiveBattery.deviceName,
                                color = primaryText,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.BluetoothAudio,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = stringResource(R.string.status_connected),
                                    color = secondaryText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = infoRevealed,
                        enter = fadeIn(tween(380)) + slideInVertically(tween(380)) { it / 3 },
                        exit = fadeOut(tween(150))
                    ) {
                        BatteryRowSection(
                            batteryState = effectiveBattery,
                            accent = accent,
                            primaryText = primaryText,
                            secondaryText = secondaryText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CardBackgroundMediaLayer(
    config: BudsConfig,
    isDark: Boolean,
    dynamicColors: Triple<Color, Color, Color>,
    isDismissing: Boolean,
    timeProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val videoPath = config.customVideoPath?.takeIf { File(it).exists() }
    val imagePath = config.customImagePath?.takeIf { File(it).exists() }

    when {
        config.mediaMode == CardMediaMode.VIDEO && videoPath != null -> {
            FullBleedVideoBackground(
                videoPath = videoPath,
                enableAudioOnBudsOnly = config.enableVideoAudioOnBudsOnly,
                isDismissing = isDismissing,
                modifier = modifier
            )
        }
        config.mediaMode == CardMediaMode.IMAGE && imagePath != null -> {
            val context = LocalContext.current
            val imageLoader = remember(context) {
                ImageLoader.Builder(context)
                    .components { add(ImageDecoderDecoder.Factory()) }
                    .build()
            }
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(File(imagePath))
                    .crossfade(false)
                    .build(),
                imageLoader = imageLoader,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        }
        else -> {
            Box(
                modifier = modifier.cinematicCardMesh(
                    config = config,
                    isDark = isDark,
                    dynamicColors = dynamicColors,
                    timeProvider = timeProvider
                )
            )
        }
    }
}

@Composable
private fun FullBleedVideoBackground(
    videoPath: String,
    enableAudioOnBudsOnly: Boolean,
    isDismissing: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    var videoWidth by remember { mutableStateOf(0) }
    var videoHeight by remember { mutableStateOf(0) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var connectedBtDevice by remember {
        mutableStateOf(if (enableAudioOnBudsOnly) AudioRouter.findConnectedBluetoothOutput(audioManager) else null)
    }

    val player = remember(videoPath) {
        ExoPlayer.Builder(context).build().apply {
            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()
            setAudioAttributes(attrs, false)
            setMediaItem(MediaItem.fromUri(Uri.fromFile(File(videoPath))))
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 0f
            prepare()
            playWhenReady = true
        }
    }

    // Monitor Bluetooth audio output devices in real time
    DisposableEffect(enableAudioOnBudsOnly, player) {
        if (!enableAudioOnBudsOnly) {
            player.volume = 0f
            onDispose { }
        } else {
            val callback = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    connectedBtDevice = AudioRouter.findConnectedBluetoothOutput(audioManager)
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    connectedBtDevice = AudioRouter.findConnectedBluetoothOutput(audioManager)
                }
            }
            audioManager.registerAudioDeviceCallback(callback, null)
            connectedBtDevice = AudioRouter.findConnectedBluetoothOutput(audioManager)
            onDispose {
                audioManager.unregisterAudioDeviceCallback(callback)
            }
        }
    }

    // Route & fade video audio strictly to Bluetooth earbuds, never phone speaker
    LaunchedEffect(enableAudioOnBudsOnly, connectedBtDevice, isDismissing) {
        val bt = connectedBtDevice
        if (!enableAudioOnBudsOnly || bt == null) {
            player.volume = 0f
        } else if (isDismissing) {
            val startVol = player.volume
            for (step in 1..6) {
                player.volume = (startVol * (1f - step / 6f)).coerceAtLeast(0f)
                delay(35L)
            }
            player.volume = 0f
        } else {
            runCatching { player.setPreferredAudioDevice(bt) }
            val startVol = player.volume
            for (step in 1..10) {
                player.volume = startVol + (1f - startVol) * (step / 10f)
                delay(40L)
            }
        }
    }

    fun applyCenterCrop(tv: TextureView, vw: Int, vh: Int) {
        if (vw <= 0 || vh <= 0 || tv.width <= 0 || tv.height <= 0) return
        val viewW = tv.width.toFloat()
        val viewH = tv.height.toFloat()
        val scale = maxOf(viewW / vw.toFloat(), viewH / vh.toFloat())
        val scaledW = vw * scale
        val scaledH = vh * scale
        val matrix = Matrix().apply {
            setScale(scaledW / viewW, scaledH / viewH, viewW / 2f, viewH / 2f)
        }
        tv.setTransform(matrix)
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoWidth = videoSize.width
                videoHeight = videoSize.height
                textureViewRef?.let { applyCenterCrop(it, videoWidth, videoHeight) }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    AndroidView(
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = true
                textureViewRef = this
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        player.setVideoSurface(Surface(st))
                        applyCenterCrop(this@apply, videoWidth, videoHeight)
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                        applyCenterCrop(this@apply, videoWidth, videoHeight)
                    }
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                        player.setVideoSurface(null)
                        return true
                    }
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                }
            }
        },
        modifier = modifier
    )
}

@Composable
private fun BatteryRowSection(
    batteryState: BatteryState,
    accent: Color,
    primaryText: Color,
    secondaryText: Color
) {
    if (batteryState.hasDetailedLevels || batteryState.forceDetailedLayout) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BatteryItem(
                label = stringResource(R.string.battery_left),
                icon = Icons.Rounded.Headphones,
                percent = batteryState.left,
                accent = accent,
                primaryText = primaryText,
                secondaryText = secondaryText,
                modifier = Modifier.weight(1f)
            )
            BatteryItem(
                label = stringResource(R.string.battery_right),
                icon = Icons.Rounded.Headphones,
                percent = batteryState.right,
                accent = accent,
                primaryText = primaryText,
                secondaryText = secondaryText,
                modifier = Modifier.weight(1f)
            )
            BatteryItem(
                label = stringResource(R.string.battery_case),
                icon = Icons.Rounded.Inventory2,
                percent = batteryState.case,
                accent = accent,
                primaryText = primaryText,
                secondaryText = secondaryText,
                modifier = Modifier.weight(1f)
            )
        }
    } else {
        val level = batteryState.single
        val animatedSingle by animateFloatAsState(
            targetValue = (level ?: 0) / 100f,
            animationSpec = tween(350),
            label = "singleBattery"
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (level != null) Icons.Rounded.BatteryChargingFull else Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.battery_label),
                    color = secondaryText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            if (level != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(
                        progress = { animatedSingle },
                        modifier = Modifier
                            .width(104.dp)
                            .height(4.dp)
                            .clip(CircleShape),
                        color = batteryColor(level, accent),
                        trackColor = secondaryText.copy(alpha = 0.24f),
                        strokeCap = StrokeCap.Round
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "$level%",
                        color = primaryText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.status_connected),
                    color = primaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun BatteryItem(
    label: String,
    icon: ImageVector,
    percent: Int?,
    accent: Color,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier
) {
    val barColor = if (percent != null) batteryColor(percent, accent) else secondaryText.copy(alpha = 0.28f)
    val animatedProgress by animateFloatAsState(
        targetValue = if (percent != null) percent / 100f else 0f,
        animationSpec = tween(350),
        label = "batteryBar_$label"
    )

    Column(
        modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = secondaryText,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                color = secondaryText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (percent != null) "$percent%" else "--",
            color = primaryText,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .width(64.dp)
                .height(3.5.dp)
                .clip(CircleShape),
            color = barColor,
            trackColor = secondaryText.copy(alpha = 0.22f),
            strokeCap = StrokeCap.Round
        )
    }
}

private fun batteryColor(percent: Int, accent: Color): Color = when {
    percent <= 15 -> Color(0xFFEF4444)
    percent <= 30 -> Color(0xFFF59E0B)
    else -> accent
}
