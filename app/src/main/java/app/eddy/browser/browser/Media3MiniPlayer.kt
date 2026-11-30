package app.eddy.browser.browser

import android.app.Activity
import android.app.PictureInPictureParams
import android.util.Rational
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import app.eddy.browser.ui.animation.effectSpring
import app.eddy.browser.ui.animation.spatialSpring

@Composable
fun Media3MiniPlayer(
    controller: EddyMediaController,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var pipExpanded by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = controller.isActive,
        modifier = modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
        enter = slideInVertically(spatialSpring()) { it } + fadeIn(effectSpring()),
        exit = slideOutVertically(spatialSpring()) { it } + fadeOut(effectSpring()),
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            tonalElevation = 4.dp,
            shadowElevation = 6.dp,
        ) {
            Column(Modifier.fillMaxWidth()) {
                if (pipExpanded && controller.hasVideo) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                player = controller.getOrCreatePlayer()
                            }
                        },
                        update = { view ->
                            if (view.player == null) view.player = controller.getOrCreatePlayer()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
                    )
                }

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
                        text = controller.mediaTitle.ifBlank { "Reproduciendo en segundo plano" },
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

                    val speedLabel = when (controller.playbackSpeed) {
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

                    if (controller.hasVideo) {
                        IconButton(
                            onClick = {
                                pipExpanded = !pipExpanded
                                if (pipExpanded) {
                                    (context as? Activity)?.let { act ->
                                        runCatching {
                                            act.enterPictureInPictureMode(
                                                PictureInPictureParams.Builder()
                                                    .setAspectRatio(Rational(16, 9))
                                                    .build()
                                            )
                                        }
                                    }
                                }
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PictureInPictureAlt,
                                contentDescription = "PiP",
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            pipExpanded = false
                            controller.stopAndRelease()
                        },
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
