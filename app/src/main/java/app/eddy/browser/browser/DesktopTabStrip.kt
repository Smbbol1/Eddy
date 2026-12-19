package app.eddy.browser.browser

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlinx.coroutines.withTimeoutOrNull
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
    tabWidthDp: Float = 165f,
    onSelectTab: (BrowserTab) -> Unit,
    onCloseTab: (BrowserTab) -> Unit,
    onNewTab: () -> Unit,
    onToggleTabLock: (BrowserTab) -> Unit = {},
    isTabLocked: (BrowserTab) -> Boolean = { it.pinnedInRam },
    onMoveTab: (BrowserTab, BrowserTab) -> Unit = { _, _ -> },
    onFloatTab: (BrowserTab) -> Unit = {},
    onEditActiveTab: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var draggedTabId by remember { mutableStateOf<String?>(null) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val currentTabs by rememberUpdatedState(tabs)
    val currentOnCloseTab by rememberUpdatedState(onCloseTab)
    val swapThresholdPx = with(LocalDensity.current) { (64f * (heightDp.coerceIn(2f, 28f) / 28f).coerceIn(0.2f, 1f)).dp.toPx() }
    val closeThresholdPx = with(LocalDensity.current) { 28.dp.toPx() }
    val favicons = LocalFavicons.current
    val activeIndex = tabs.indexOfFirst { it.id == selectedId }
    val clampedHeight = heightDp.coerceIn(2f, 28f)
    val clampedTabWidth = tabWidthDp.coerceIn(2f, 165f)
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
                    val willClose = isDragging && dragOffsetY < -closeThresholdPx
                    val tabShape = RoundedCornerShape((6f * scale).dp)
                    Row(
                        modifier = Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                translationX = if (isDragging) dragOffsetX else 0f
                                translationY = if (isDragging) dragOffsetY.coerceAtMost(0f) else 0f
                                alpha = if (willClose) 0.45f else 1f
                                scaleX = if (isDragging) 1.05f else 1f
                                scaleY = if (isDragging) 1.05f else 1f
                            }
                            .width((clampedTabWidth * scale).coerceAtLeast(2f).dp)
                            .fillMaxHeight()
                            .clip(tabShape)
                            .background(bgColor)
                            .pointerInput(tab.id) { awaitEachGesture { val d = awaitFirstDown(requireUnconsumed = false); val h = withTimeoutOrNull(2000L) { while (true) { val e = awaitPointerEvent(); val c = e.changes.firstOrNull { it.id == d.id }; if (c == null || !c.pressed || (c.position - d.position).getDistance() > 24f) return@withTimeoutOrNull false } }; if (h == null) onFloatTab(tab) } }
                                .pointerInput(tab.id) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggedTabId = tab.id
                                        dragOffsetX = 0f
                                        dragOffsetY = 0f
                                    },
                                    onDragEnd = {
                                        val shouldClose = dragOffsetY < -closeThresholdPx
                                        val targetTab = currentTabs.firstOrNull { it.id == tab.id } ?: tab
                                        draggedTabId = null
                                        dragOffsetX = 0f
                                        dragOffsetY = 0f
                                        if (shouldClose) {
                                            currentOnCloseTab(targetTab)
                                        }
                                    },
                                    onDragCancel = {
                                        draggedTabId = null
                                        dragOffsetX = 0f
                                        dragOffsetY = 0f
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffsetX += dragAmount.x
                                        dragOffsetY += dragAmount.y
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
                        Box(modifier = Modifier.size((20f * scale).coerceAtLeast(2f).dp).clip(RoundedCornerShape((4f * scale).dp)).clickable { if (isSelected) onEditActiveTab() else onSelectTab(tab) }, contentAlignment = Alignment.Center) {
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
                        }
                        Spacer(modifier = Modifier.width((4f * scale).dp))
                        val locked = isTabLocked(tab)
                        Text(
                            text = tab.displayTitle("Nueva pestaña"),
                            color = contentColor,
                            fontSize = (11.5f * scale).coerceAtLeast(2f).sp,
                            lineHeight = (13f * scale).coerceAtLeast(2f).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = (2f * scale).dp)
                        )
                        Box(
                            modifier = Modifier
                                .size((20f * scale).coerceAtLeast(2f).dp)
                                .clip(RoundedCornerShape((4f * scale).dp))
                                .clickable { onToggleTabLock(tab) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (locked) Icons.Default.Lock else Icons.Default.LockOpen,
                                contentDescription = if (locked) "Desbloquear RAM" else "Mantener en RAM",
                                tint = if (locked) androidx.compose.ui.graphics.Color(0xFFFFB300) else contentColor.copy(alpha = 0.65f),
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
