package app.eddy.browser.browser

import android.app.Activity
import android.app.PictureInPictureParams
import android.util.Rational
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.eddy.browser.ui.animation.effectSpring
import app.eddy.browser.ui.animation.spatialSpring
import kotlin.math.roundToInt

@Composable
fun Media3MiniPlayer(
    controller: EddyMediaPlayer,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var scale by remember { mutableFloatStateOf(1f) }
    var showControls by remember { mutableStateOf(true) }

    AnimatedVisibility(
        visible = controller.isActive,
        modifier = modifier,
        enter = slideInVertically(spatialSpring()) { it } + fadeIn(effectSpring()),
        exit = slideOutVertically(spatialSpring()) { it } + fadeOut(effectSpring()),
    ) {
        if (controller.isVideo) {
            BoxWithConstraints {
                val aspect = (controller.videoWidth.toFloat() / controller.videoHeight.coerceAtLeast(1).toFloat())
                    .coerceIn(0.56f, 2.35f)
                val baseWidth = if (aspect >= 1f) 210.dp else 135.dp
                val minWidth = 120.dp
                val maxW = (maxWidth - 24.dp).coerceAtLeast(minWidth)
                val maxH = (maxHeight - 24.dp).coerceAtLeast(minWidth / aspect)
                val effectiveMaxW = minOf(maxW, maxH * aspect).coerceAtLeast(minWidth)
                val cardWidth = (baseWidth * scale).coerceIn(minWidth, effectiveMaxW)
                val cardHeight = cardWidth / aspect
                val density = LocalDensity.current
                val minScale by rememberUpdatedState(minWidth / baseWidth)
                val maxScale by rememberUpdatedState(effectiveMaxW / baseWidth)
                val maxPanX by rememberUpdatedState(with(density) { ((maxWidth - cardWidth) / 2f).coerceAtLeast(0.dp).toPx() })
                val maxPanYUp by rememberUpdatedState(with(density) { (maxHeight - cardHeight - 24.dp).coerceAtLeast(0.dp).toPx() })

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .padding(12.dp)
                        .graphicsLayer {
                            translationX = offsetX
                            translationY = offsetY
                        }
                        .pointerInput(Unit) {
                            detectTransformGestures(panZoomLock = false) { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(minScale, maxScale)
                                offsetX = (offsetX + pan.x).coerceIn(-maxPanX, maxPanX)
                                offsetY = (offsetY + pan.y).coerceIn(-maxPanYUp, 0f)
                            }
                        }
                        .clickable { showControls = !showControls }
                        .width(cardWidth)
                        .height(cardHeight),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        AndroidView(
                            factory = { ctx ->
                                android.view.TextureView(ctx).apply {
                                    controller.attachTextureView(this)
                                }
                            },
                            update = { tv ->
                                controller.attachTextureView(tv)
                            },
                            onRelease = { tv ->
                                controller.detachTextureView(tv)
                            },
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
                        )
                        if (showControls) {
                            VideoFloatingControls(
                                controller = controller,
                                onPiP = {
                                    (context as? app.eddy.browser.MainActivity)?.enterPipNow()
                                },
                                onClose = {
                                    offsetX = 0f; offsetY = 0f; scale = 1f
                                    controller.stopAndRelease()
                                },
                            )
                        }
                    }
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = controller.title.ifBlank { "Reproduciendo en segundo plano" },
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                    )

                    IconButton(
                        onClick = { controller.togglePlayPause() },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = if (controller.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (controller.isPlaying) "Pausar" else "Reproducir",
                        )
                    }

                    IconButton(
                        onClick = { controller.toggleMute() },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = if (controller.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (controller.isMuted) "Activar sonido" else "Silenciar",
                        )
                    }

                    val speedLabel = when (controller.speed) {
                        1.5f -> "1.5x"
                        2.0f -> "2x"
                        else -> "1x"
                    }
                    FilledTonalButton(
                        onClick = { controller.cycleSpeed() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Text(speedLabel, style = MaterialTheme.typography.labelMedium)
                    }

                    IconButton(
                        onClick = { controller.stopAndRelease() },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cerrar reproductor",
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.VideoFloatingControls(
    controller: EddyMediaPlayer,
    onPiP: () -> Unit,
    onClose: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = 0.55f),
        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onPiP, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White, modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Cerrar", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.Black.copy(alpha = 0.55f),
        modifier = Modifier.align(Alignment.BottomCenter).padding(6.dp),
    ) {
        Row(modifier = Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { controller.togglePlayPause() }, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = if (controller.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
            IconButton(onClick = { controller.toggleMute() }, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = if (controller.isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = if (controller.isMuted) "Activar sonido" else "Silenciar",
                    tint = Color.White,
                    modifier = Modifier.size(17.dp),
                )
            }
            val speedLabel = when (controller.speed) { 1.5f -> "1.5x"; 2.0f -> "2x"; else -> "1x" }
            TextButton(onClick = { controller.cycleSpeed() }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp), modifier = Modifier.height(26.dp)) {
                Text(speedLabel, style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
        }
    }
}
