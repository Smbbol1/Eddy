package app.eddy.browser.browser

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.eddy.browser.ui.components.LocalFavicons

@Composable
fun DesktopTabStrip(
    tabs: List<BrowserTab>,
    selectedId: String?,
    heightDp: Float,
    onSelectTab: (BrowserTab) -> Unit,
    onCloseTab: (BrowserTab) -> Unit,
    onNewTab: () -> Unit,
    onMoveTab: (BrowserTab, BrowserTab) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var draggedTabId by remember { mutableStateOf<String?>(null) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    val currentTabs by rememberUpdatedState(tabs)
    val swapThresholdPx = with(LocalDensity.current) { (64f * (heightDp.coerceIn(2f, 28f) / 28f).coerceIn(0.2f, 1f)).dp.toPx() }
    val favicons = LocalFavicons.current
    val activeIndex = tabs.indexOfFirst { it.id == selectedId }
    val clampedHeight = heightDp.coerceIn(2f, 28f)
    val scale = (clampedHeight / 28f).coerceIn(0.05f, 1f)

    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem(activeIndex)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(clampedHeight.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (clampedHeight >= 5f) {
            LazyRow(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                horizontalArrangement = Arrangement.spacedBy((2f * scale).dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val isSelected = tab.id == selectedId
                    val bgColor = if (isSelected) {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.55f)
                    }
                    val contentColor = if (isSelected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val host = tab.host
                    val cachedIcon by produceState(favicons?.peek(host), host, tab.favicon) {
                        value = tab.favicon ?: favicons?.load(host) ?: if (host.isNotBlank()) favicons?.fetch(host) else null
                    }
                    val favicon = tab.favicon ?: cachedIcon

                    val isDragging = draggedTabId == tab.id
                    val tabShape = RoundedCornerShape((6f * scale).dp)
                    Row(
                        modifier = Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                translationX = if (isDragging) dragOffsetX else 0f
                                scaleX = if (isDragging) 1.05f else 1f
                                scaleY = if (isDragging) 1.05f else 1f
                            }
                            .widthIn(min = (90f * scale).coerceAtLeast(36f).dp, max = (165f * scale).coerceAtLeast(60f).dp)
                            .fillMaxHeight()
                            .clip(tabShape)
                            .background(bgColor)
                            .pointerInput(tab.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggedTabId = tab.id
                                        dragOffsetX = 0f
                                    },
                                    onDragEnd = {
                                        draggedTabId = null
                                        dragOffsetX = 0f
                                    },
                                    onDragCancel = {
                                        draggedTabId = null
                                        dragOffsetX = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetX += dragAmount.x
                                        val list = currentTabs
                                        val idx = list.indexOfFirst { it.id == tab.id }
                                        if (idx >= 0) {
                                            if (dragOffsetX > swapThresholdPx && idx < list.lastIndex) {
                                                onMoveTab(list[idx], list[idx + 1])
                                                dragOffsetX -= swapThresholdPx
                                            } else if (dragOffsetX < -swapThresholdPx && idx > 0) {
                                                onMoveTab(list[idx], list[idx - 1])
                                                dragOffsetX += swapThresholdPx
                                            }
                                        }
                                    }
                                )
                            }
                            .then(
                                if (isSelected) {
                                    Modifier.border(1.5.dp, androidx.compose.ui.graphics.Color(0xFFE53935), tabShape)
                                } else {
                                    Modifier
                                }
                            )
                            .clickable { onSelectTab(tab) }
                            .padding(start = (6f * scale).dp, end = (2f * scale).dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val iconSize = (14f * scale).coerceAtLeast(2f).dp
                        if (favicon != null) {
                            Image(
                                bitmap = favicon!!.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.size(iconSize)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Public,
                                contentDescription = null,
                                tint = contentColor,
                                modifier = Modifier.size(iconSize)
                            )
                        }
                        Spacer(modifier = Modifier.width((4f * scale).dp))
                        Text(
                            text = tab.displayTitle("Nueva pestaña"),
                            color = contentColor,
                            fontSize = (11.5f * scale).coerceAtLeast(2f).sp,
                            lineHeight = (13f * scale).coerceAtLeast(2f).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        val closeProgress = remember(tab.id) { Animatable(0f) }
                        val currentTab by rememberUpdatedState(tab)
                        val currentOnClose by rememberUpdatedState(onCloseTab)
                        Box(
                            modifier = Modifier
                                .size((20f * scale).coerceAtLeast(4f).dp)
                                .pointerInput(tab.id) {
                                    detectTapGestures(
                                        onPress = {
                                            coroutineScope {
                                                val closeJob = launch {
                                                    closeProgress.snapTo(0f)
                                                    closeProgress.animateTo(
                                                        targetValue = 1f,
                                                        animationSpec = tween(durationMillis = 2000, easing = LinearEasing)
                                                    )
                                                    currentOnClose(currentTab)
                                                }
                                                tryAwaitRelease()
                                                if (closeJob.isActive) {
                                                    closeJob.cancel()
                                                    closeProgress.snapTo(0f)
                                                }
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (closeProgress.value > 0f) {
                                CircularProgressIndicator(
                                    progress = { closeProgress.value },
                                    modifier = Modifier.size((18f * scale).coerceAtLeast(4f).dp),
                                    strokeWidth = (1.5f * scale).coerceAtLeast(1f).dp,
                                    color = androidx.compose.ui.graphics.Color(0xFFE53935),
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Cerrar pestaña",
                                tint = contentColor,
                                modifier = Modifier.size((12f * scale).coerceAtLeast(2f).dp)
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(clampedHeight.dp)
                    .clickable { onNewTab() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Nueva pestaña",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size((16f * scale).coerceAtLeast(2f).dp)
                )
            }
        }
    }
}
