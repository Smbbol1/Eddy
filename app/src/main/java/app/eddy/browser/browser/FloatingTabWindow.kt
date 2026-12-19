package app.eddy.browser.browser

import android.app.Activity
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt

@Composable
fun FloatingTabWindow(vm: BrowserViewModel, tab: BrowserTab, isTransparent: Boolean, onFocus: () -> Unit, onClose: () -> Unit, onExpand: () -> Unit) {
    val cfg = LocalConfiguration.current
    val den = LocalDensity.current
    val res = LocalContext.current.resources
    val sbId = res.getIdentifier("status_bar_height", "dimen", "android")
    val nbId = res.getIdentifier("navigation_bar_height", "dimen", "android")
    val sysTop = if (sbId > 0) res.getDimensionPixelSize(sbId).toFloat() else 0f
    val sysBot = if (nbId > 0) res.getDimensionPixelSize(nbId).toFloat() else 0f
    val minY = maxOf(WindowInsets.statusBars.getTop(den).toFloat(), sysTop, with(den) { 32.dp.toPx() }) + with(den) { 8.dp.toPx() }
    val botY = maxOf(WindowInsets.navigationBars.getBottom(den).toFloat(), sysBot, with(den) { 16.dp.toPx() }) + with(den) { 8.dp.toPx() }
    val maxW = with(den) { cfg.screenWidthDp.dp.toPx() }
    val maxH = (with(den) { cfg.screenHeightDp.dp.toPx() } - botY).coerceAtLeast(minY + 320f)
    var wPx by remember(tab.id) { mutableFloatStateOf((maxW * 0.43f).coerceAtLeast(320f)) }
    var hPx by remember(tab.id) { mutableFloatStateOf((maxH * 0.38f).coerceAtLeast(300f)) }
    var xPx by remember(tab.id) { mutableFloatStateOf(0f) }
    var yPx by remember(tab.id) { mutableFloatStateOf(minY) }
    LaunchedEffect(tab.id, vm.tabs.selectedId) {
        vm.tabs.ensureWebView(tab)
        val w = tab.webView ?: return@LaunchedEffect
        w.visibility = android.view.View.VISIBLE
        w.onResume()
        w.resumeTimers()
        if (w.url.isNullOrBlank() && tab.url.isNotBlank() && tab.url != "about:blank") {
            w.loadUrl(tab.url)
        }
    }
    DisposableEffect(tab.id) {
        onDispose { if (vm.tabs.selectedId != tab.id) tab.webView?.onPause() }
    }
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = Modifier
            .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
            .size(with(den) { wPx.toDp() }, with(den) { hPx.toDp() })
            .shadow(if (isTransparent) 0.dp else 12.dp, shape)
            .clip(shape)
            .border(if (isTransparent) 1.dp else 1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (isTransparent) 0.25f else 1f), shape).pointerInput(isTransparent) { awaitPointerEventScope { while (true) { if (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }) onFocus() } } },
        color = if (isTransparent) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(Modifier.fillMaxSize().alpha(if (isTransparent) 0f else 1f)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .pointerInput(tab.id) {
                        detectDragGestures { ch, d ->
                            ch.consume()
                            xPx = (xPx + d.x).coerceIn(0f, (maxW - wPx).coerceAtLeast(0f))
                            yPx = (yPx + d.y).coerceIn(minY, (maxH - hPx).coerceAtLeast(minY))
                        }
                    }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { val w = tab.webView; if (w != null && w.canGoBack()) w.goBack() }, modifier = Modifier.size(26.dp)) { Icon(Icons.Default.ArrowBack, contentDescription = "Atras", modifier = Modifier.size(15.dp)) }
                IconButton(onClick = { val w = tab.webView; if (w != null && w.canGoForward()) w.goForward() }, modifier = Modifier.size(26.dp)) { Icon(Icons.Default.ArrowForward, contentDescription = "Adelante", modifier = Modifier.size(15.dp)) }
                IconButton(onClick = { val w = tab.webView; if (w != null) { w.onResume(); if (w.url.isNullOrBlank() && tab.url.isNotBlank()) w.loadUrl(tab.url) else w.reload() } }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Refresh, contentDescription = "Actualizar", modifier = Modifier.size(15.dp))
                }
                Spacer(Modifier.width(4.dp))
                Text(
                    text = tab.displayTitle("Pestana flotante"),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onExpand, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.OpenInFull, contentDescription = "Expandir", modifier = Modifier.size(15.dp))
                }
                IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Cerrar", modifier = Modifier.size(16.dp))
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val web = tab.webView
                val act = LocalContext.current
                if (web != null) {
                    key(tab.id, web) {
                        AndroidView(
                            factory = {
                                (web.parent as? ViewGroup)?.removeView(web)
                                web.attachTo(act)
                                web.layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                web
                            },
                            update = { it.alpha = if (isTransparent) 0f else 1f; it.visibility = android.view.View.VISIBLE; it.isFocusable = true; it.isFocusableInTouchMode = true; it.onResume(); it.resumeTimers(); it.requestLayout() },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(28.dp)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                            RoundedCornerShape(topStart = 10.dp)
                        )
                        .pointerInput(tab.id) {
                            detectDragGestures { ch, d ->
                                ch.consume()
                                wPx = (wPx + d.x).coerceIn(320f, (maxW - xPx).coerceAtLeast(320f))
                                hPx = (hPx + d.y).coerceIn(300f, (maxH - yPx).coerceAtLeast(300f))
                            }
                        }
                )
            }
        }
    }
}
