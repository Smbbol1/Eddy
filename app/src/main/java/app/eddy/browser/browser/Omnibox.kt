package app.eddy.browser.browser

import app.eddy.browser.R
import app.eddy.browser.util.plural
import app.eddy.browser.util.str
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Bookmark
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HeadsetOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveModerator
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.eddy.browser.ui.animation.effectSpring
import app.eddy.browser.ui.animation.rememberHaptics
import app.eddy.browser.ui.animation.spatialSpring
import app.eddy.browser.ui.components.EddyIconButton
import app.eddy.browser.ui.components.SiteIcon
import app.eddy.browser.ui.theme.Dimens
import app.eddy.browser.ui.theme.UrlTextStyle
import app.eddy.browser.util.UrlUtils

private val PillShape = RoundedCornerShape(0.dp)

@Composable
fun BrowserBar(
    settings: app.eddy.browser.data.models.Settings,
    tab: BrowserTab?,
    tabCount: Int,
    compact: Boolean,
    onToggleMedia3: () -> Unit = {},
    onBack: () -> Unit,
    onForward: () -> Unit = {},
    onCleanRam: () -> Unit = {},
    onTurboClean: () -> Unit = {},
    numpadActive: Boolean = false,
    onToggleNumpad: () -> Unit = {},
    onSwapToolbarIcons: (String, String) -> Unit = { _, _ -> },
    onSwapToolbarIcons: (String, String) -> Unit = { _, _ -> },
    onOpenQuickPhrases: () -> Unit = {},
    onEdit: () -> Unit,
    onExpand: () -> Unit,
    onSiteInfo: () -> Unit,
    onStop: () -> Unit,
    onNewTab: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val customRow2Height = settings.row2HeightDp.coerceIn(2f, 28f).dp
    val scale2 = (settings.row2HeightDp.coerceIn(2f, 28f) / 28f).coerceIn(0.05f, 1f)
    val height by animateDpAsState(if (compact) Dimens.omniboxHeightCompact else customRow2Height, spatialSpring(), label = "barHeight")
    val progress by animateFloatAsState(if (tab?.isLoading == true) tab.progress / 100f else 0f, effectSpring(), label = "progress")
    val context = LocalContext.current
    val loadingColor = MaterialTheme.colorScheme.primary
    val home = tab == null || tab.isHome
    val label = when {
        tab == null || tab.isHome -> str(R.string.search_or_type_url)
        tab.error != null -> UrlUtils.displayHost(tab.url).ifEmpty { str(R.string.page_unavailable) }
        tab.host.isNotEmpty() -> tab.host
        else -> tab.url.ifEmpty { str(R.string.search_or_type_url) }
    }

    Surface(
        modifier = modifier.fillMaxWidth().height(if (compact) height else customRow2Height).clip(PillShape),
        shape = PillShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Box(
            Modifier.fillMaxSize()
                .drawWithContent {
                    drawContent()
                    if (progress > 0f && progress < 1f) {
                        drawRect(loadingColor, Offset(0f, size.height - Dimens.progressHeight.toPx()), Size(size.width * progress, Dimens.progressHeight.toPx()))
                    }
                },
        ) {
            if (compact) {
                Text(
                    label, Modifier.align(Alignment.Center).clickable(role = Role.Button, onClickLabel = str(R.string.show_toolbar), onClick = onExpand).fillMaxSize().wrapContentSize(),
                    style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            } else if (settings.row2HeightDp >= 5f) {
                val iconGap = settings.toolbarIconSpacingDp.coerceIn(0f, 100f).dp
                Row(
                    Modifier.fillMaxSize().padding(horizontal = (4f * scale2).dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(iconGap),
                ) {
                    Row(
                        Modifier.weight(1f, fill = true).widthIn(min = (28f * scale2).coerceAtLeast(24f).dp).fillMaxHeight().clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = str(R.string.edit_address), onClick = onEdit),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (tab != null && !home) SecurityButton(tab, tab.incognito, scale2, onSiteInfo)
                        else Icon(
                            if (tab?.incognito == true) Icons.Rounded.VisibilityOff else Icons.Rounded.Search, null,
                            Modifier.padding(horizontal = (6f * scale2).dp).size((16f * scale2).coerceAtLeast(2f).dp), tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            label, Modifier.weight(1f),
                            style = UrlTextStyle.copy(fontSize = (13f * scale2).coerceAtLeast(2f).sp, lineHeight = (15f * scale2).coerceAtLeast(2f).sp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (home) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        )
                        if (tab != null && !home && settings.showBlockingBadge && tab.shieldShown) BlockedBadge(tab.blockedCount, tab.siteBlockingOff, scale2, onSiteInfo)
                        if (tab?.isLoading == true) {
                            Box(Modifier.size((24f * scale2).coerceAtLeast(4f).dp).clickable(onClick = onStop), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Close, str(R.string.stop_loading), Modifier.size((16f * scale2).coerceAtLeast(2f).dp))
                            }
                        }
                    }
                    val hapticsBar = LocalHapticFeedback.current
                    var swapSourceId by remember { mutableStateOf<String?>(null) }
                    val defaultIds = remember { listOf("reload","media3","back","forward","clean_ram","turbo_clean","new_tab","paste","quick_phrases","numpad","voice","send","tabs","menu") }
                    val orderedIds = remember(settings.toolbarIconOrder) {
                        settings.toolbarIconOrder.filter { it in defaultIds } + defaultIds.filter { it !in settings.toolbarIconOrder }
                    }
                    @OptIn(ExperimentalFoundationApi::class)
                    @Composable
                    fun SwapSlot(id: String, enabled: Boolean = true, onTap: () -> Unit, content: @Composable () -> Unit) {
                        val isSelected = swapSourceId == id
                        val slotShape = RoundedCornerShape((6f * scale2).coerceAtLeast(2f).dp)
                        Box(
                            Modifier
                                .size((26f * scale2).coerceAtLeast(4f).dp)
                                .clip(slotShape)
                                .then(if (isSelected) Modifier.border(1.5.dp, androidx.compose.ui.graphics.Color(0xFFE53935), slotShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)) else Modifier)
                                .combinedClickable(
                                    onClick = {
                                        val src = swapSourceId
                                        if (src != null) {
                                            if (src != id) onSwapToolbarIcons(src, id)
                                            swapSourceId = null
                                        } else if (enabled) {
                                            onTap()
                                        }
                                    },
                                    onLongClick = {
                                        hapticsBar.performHapticFeedback(HapticFeedbackType.LongPress)
                                        swapSourceId = if (swapSourceId == id) null else id
                                    }
                                ),
                            contentAlignment = Alignment.Center,
                        ) { content() }
                    }
                    val hapticsBar = LocalHapticFeedback.current
                    var swapSourceId by remember { mutableStateOf<String?>(null) }
                    val defaultIds = remember { listOf("reload","media3","back","forward","clean_ram","turbo_clean","new_tab","paste","quick_phrases","numpad","voice","send","tabs","menu") }
                    val orderedIds = remember(settings.toolbarIconOrder) { settings.toolbarIconOrder.filter { it in defaultIds } + defaultIds.filter { it !in settings.toolbarIconOrder } }
                    @OptIn(ExperimentalFoundationApi::class)
                    @Composable
                    fun SwapSlot(id: String, enabled: Boolean = true, onTap: () -> Unit, content: @Composable () -> Unit) {
                        val isSel = swapSourceId == id
                        val sh = RoundedCornerShape((6f * scale2).coerceAtLeast(2f).dp)
                        Box(Modifier.size((26f * scale2).coerceAtLeast(4f).dp).clip(sh).then(if (isSel) Modifier.border(1.5.dp, androidx.compose.ui.graphics.Color(0xFFE53935), sh).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)) else Modifier).combinedClickable(onClick = { val src = swapSourceId; if (src != null) { if (src != id) onSwapToolbarIcons(src, id); swapSourceId = null } else if (enabled) onTap() }, onLongClick = { hapticsBar.performHapticFeedback(HapticFeedbackType.LongPress); swapSourceId = if (swapSourceId == id) null else id }), contentAlignment = Alignment.Center) { content() }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(iconGap)) {
                        val canBack = tab != null && (tab.canGoBack || !tab.isHome)
                        val canForward = tab?.canGoForward == true
                        val canReload = tab != null && !home
                        val media3On = settings.media3BackgroundPlayer
                        orderedIds.forEach { id ->
                            when (id) {
                                "reload" -> SwapSlot("reload", canReload, onStop) { Icon(Icons.Rounded.Refresh, str(R.string.reload), Modifier.size((17f * scale2).coerceAtLeast(2f).dp), tint = if (canReload) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)) }
                                "media3" -> SwapSlot("media3", true, onToggleMedia3) { Icon(if (media3On) Icons.Rounded.Headphones else Icons.Rounded.HeadsetOff, "Reproductor Media3", Modifier.size((16f * scale2).coerceAtLeast(2f).dp), tint = if (media3On) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)) }
                                "back" -> SwapSlot("back", canBack, onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, str(R.string.back), Modifier.size((18f * scale2).coerceAtLeast(2f).dp), tint = if (canBack) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)) }
                                "forward" -> SwapSlot("forward", canForward, onForward) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, str(R.string.go), Modifier.size((18f * scale2).coerceAtLeast(2f).dp), tint = if (canForward) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)) }
                                "clean_ram" -> SwapSlot("clean_ram", true, onCleanRam) { Icon(Icons.Rounded.CleaningServices, "Limpiar RAM", Modifier.size((16f * scale2).coerceAtLeast(2f).dp), tint = MaterialTheme.colorScheme.primary) }
                                "turbo_clean" -> SwapSlot("turbo_clean", true, onTurboClean) { Icon(Icons.Rounded.Bolt, "Turbo liberar memoria", Modifier.size((17f * scale2).coerceAtLeast(2f).dp), tint = MaterialTheme.colorScheme.tertiary) }
                                "new_tab" -> if (settings.showNewTabButton) SwapSlot("new_tab", true, onNewTab) { Icon(Icons.Rounded.Add, str(R.string.new_tab), Modifier.size((18f * scale2).coerceAtLeast(2f).dp)) }
                                "paste" -> SwapSlot("paste", !home, { SmartClipboardHelper.pasteDirectToPage(context, tab, settings.pasteTxtThreshold) }) { Icon(Icons.Rounded.ContentPaste, "Pegar directamente", Modifier.size((16f * scale2).coerceAtLeast(2f).dp), tint = if (!home) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)) }
                                "quick_phrases" -> SwapSlot("quick_phrases", !home, onOpenQuickPhrases) { Icon(Icons.Rounded.Check, "Escribir ok", Modifier.size((17f * scale2).coerceAtLeast(2f).dp), tint = if (!home) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)) }
                                "numpad" -> SwapSlot("numpad", !home, onToggleNumpad) { Icon(Icons.Rounded.Tag, "Teclado numérico rápido", Modifier.size((17f * scale2).coerceAtLeast(2f).dp), tint = when { home -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f); numpadActive -> MaterialTheme.colorScheme.primary; else -> MaterialTheme.colorScheme.onSurface }) }
                                "voice" -> SwapSlot("voice", true, {}) { ToolbarContinuousVoiceButton(tab = tab, scale = scale2, onInterceptTap = { val src = swapSourceId; if (src != null) { if (src != "voice") onSwapToolbarIcons(src, "voice"); swapSourceId = null; true } else false }, onLongPress = { hapticsBar.performHapticFeedback(HapticFeedbackType.LongPress); swapSourceId = if (swapSourceId == "voice") null else "voice" }) }
                                "send" -> SwapSlot("send", !home, { SmartClipboardHelper.triggerSubmitOnPage(tab) }) { Icon(Icons.AutoMirrored.Rounded.Send, "Enviar mensaje", Modifier.size((16f * scale2).coerceAtLeast(2f).dp), tint = if (!home) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)) }
                                "tabs" -> SwapSlot("tabs", true, onTabs) { TabCountButton(tabCount, tab?.incognito == true, scale2, { val src = swapSourceId; if (src != null) { if (src != "tabs") onSwapToolbarIcons(src, "tabs"); swapSourceId = null } else onTabs() }) }
                                "menu" -> SwapSlot("menu", true, onMenu) { Icon(Icons.Rounded.MoreVert, str(R.string.menu), Modifier.size((18f * scale2).coerceAtLeast(2f).dp)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityButton(tab: BrowserTab, incognito: Boolean, scale: Float = 1f, onClick: () -> Unit) {
    val (icon, description) = when {
        incognito && tab.security == Security.NONE -> Icons.Rounded.VisibilityOff to str(R.string.shortcut_incognito)
        tab.security == Security.SECURE -> Icons.Rounded.Lock to str(R.string.secure_connection_open_site_information)
        tab.security == Security.INSECURE -> Icons.Rounded.Warning to str(R.string.not_secure_open_site_information)
        tab.security == Security.ERROR -> Icons.Rounded.GppBad to str(R.string.connection_problem_open_site_information)
        else -> Icons.Rounded.Search to str(R.string.site_information)
    }
    val tint = when (tab.security) {
        Security.SECURE -> MaterialTheme.colorScheme.primary
        Security.INSECURE, Security.ERROR -> MaterialTheme.colorScheme.error
        Security.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxHeight().clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = (6f * scale).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tab.favicon != null && tab.security == Security.SECURE) {
            SiteIcon(tab.host, size = (16f * scale).coerceAtLeast(2f).dp, live = tab.favicon, modifier = Modifier.semantics { contentDescription = description })
        } else {
            Icon(icon, description, Modifier.size((16f * scale).coerceAtLeast(2f).dp), tint = tint)
        }
        if (tab.security == Security.INSECURE) {
            Text(
                str(R.string.not_secure),
                Modifier.padding(start = (4f * scale).dp),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = (10f * scale).coerceAtLeast(2f).sp),
                color = tint,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun BlockedBadge(count: Int, off: Boolean, scale: Float = 1f, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxHeight().clip(CircleShape).clickable(role = Role.Button, onClickLabel = str(R.string.blocked_requests), onClick = onClick)
            .padding(horizontal = (4f * scale).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tint = if (off) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
        if (off) {
            Icon(Icons.Rounded.RemoveModerator, str(R.string.blocking_off_for_site), Modifier.size((14f * scale).coerceAtLeast(2f).dp), tint = tint)
        } else {
            Icon(Icons.Rounded.Shield, plural(R.plurals.requests_blocked, count), Modifier.size((14f * scale).coerceAtLeast(2f).dp), tint = tint)
            if (count > 0) Text(if (count > 99) "99+" else "$count", Modifier.padding(start = 3.dp), style = MaterialTheme.typography.labelSmall.copy(fontSize = (10f * scale).coerceAtLeast(2f).sp), color = tint)
        }
    }
}

@Composable
private fun TabCountButton(count: Int, incognito: Boolean, scale: Float = 1f, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    val slide = spatialSpring<IntOffset>()
    val fade = effectSpring<Float>()
    Box(
        Modifier.size((28f * scale).coerceAtLeast(4f).dp).clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = str(R.string.open_tab_switcher)) { haptics.tick(); onClick() }
            .semantics { contentDescription = plural(R.plurals.tab_count, count) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size((22f * scale).coerceAtLeast(3f).dp).border((1.5f * scale).coerceAtLeast(0.5f).dp, if (incognito) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface, RoundedCornerShape((6f * scale).dp)),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                count,
                transitionSpec = { (slideInVertically(slide) { it } + fadeIn(fade)) togetherWith (slideOutVertically(slide) { -it } + fadeOut(fade)) },
                label = "tabCount",
            ) { n ->
                Text(if (n > 99) ":D" else "$n", style = MaterialTheme.typography.labelMedium.copy(fontSize = (11f * scale).coerceAtLeast(2f).sp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
fun OmniboxEditor(
    initialText: String,
    suggestions: List<Suggestion>,
    incognito: Boolean,
    atTop: Boolean,
    engineName: String,
    onTextChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    onPick: (Suggestion) -> Unit,
    onFill: (Suggestion) -> Unit,
    dictate: Boolean = false,
    onDictateStarted: () -> Unit = {},
    txtThreshold: Int = 300,
    onSendAttachment: ((PastedAttachment, String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var value by remember { mutableStateOf(TextFieldValue(initialText, TextRange(0, initialText.length))) }
    var attachment by remember { mutableStateOf<PastedAttachment?>(null) }
    val context = LocalContext.current
    val voice = rememberVoiceState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    val shown = if (voice.listening) remember(voice.listening) { suggestions } else suggestions
    val list = @Composable {
        if (shown.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState(), reverseScrolling = !atTop)) {
                val ordered = if (atTop) shown else shown.reversed()
                ordered.forEach { SuggestionRow(it, onPick = { onPick(it) }, onFill = { onFill(it); value = TextFieldValue(it.text, TextRange(it.text.length)) }) }
            }
        }
    }
    val field = @Composable {
        Row(Modifier.fillMaxWidth().heightIn(min = Dimens.omniboxHeight).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (incognito) Icons.Rounded.VisibilityOff else Icons.Rounded.Search, null,
                Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary,
            )
            BasicTextField(
                value = value,
                onValueChange = { newVal ->
                    val added = newVal.text.length - value.text.length
                    if (added >= txtThreshold && newVal.text.length >= txtThreshold) {
                        val att = SmartClipboardHelper.readClipboardAttachment(context, txtThreshold)
                        if (att != null) {
                            attachment = att
                        } else {
                            value = newVal
                            onTextChange(newVal.text)
                        }
                    } else {
                        value = newVal
                        onTextChange(newVal.text)
                    }
                },
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 12.dp).voiceTrace(voice).focusRequester(focus),
                singleLine = true,
                textStyle = UrlTextStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = {
                    val att = attachment
                    if (att != null && onSendAttachment != null) {
                        onSendAttachment(att, value.text)
                        attachment = null
                    } else {
                        onSubmit(value.text)
                    }
                }),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.text.isEmpty()) {
                            Text(
                                if (voice.listening) str(R.string.listening) else str(R.string.search_or_type_a_url),
                                style = UrlTextStyle,
                                color = if (voice.listening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        inner()
                    }
                },
            )
            if (value.text.isNotEmpty()) {
                EddyIconButton(Icons.Rounded.ContentCopy, str(R.string.copy), {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("url", value.text))
                    Toast.makeText(context, str(R.string.copied), Toast.LENGTH_SHORT).show()
                })
            }
            EddyIconButton(Icons.Rounded.ContentPaste, "Pegar adjunto o imagen", {
                SmartClipboardHelper.readClipboardAttachment(context, txtThreshold)?.let { attachment = it }
            })
            VoiceInputButton({ spoken -> value = TextFieldValue(spoken, TextRange(spoken.length)); onTextChange(spoken) }, voice, autoStart = dictate, onAutoStarted = onDictateStarted)
            if (value.text.isNotEmpty() || voice.listening) {
                EddyIconButton(Icons.Rounded.Close, str(R.string.clear_text), { value = TextFieldValue(""); onTextChange("") })
            }
            EddyIconButton(
                Icons.AutoMirrored.Rounded.ArrowForward,
                str(R.string.go),
                {
                    val att = attachment
                    if (att != null && onSendAttachment != null) {
                        onSendAttachment(att, value.text)
                        attachment = null
                    } else {
                        onSubmit(value.text)
                    }
                },
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }

    Surface(
        modifier.fillMaxWidth().animateContentSize(tween(150)),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        Column {
            attachment?.let { att ->
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (att) {
                        is PastedAttachment.TextDocument -> {
                            Icon(Icons.Rounded.Description, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            Text("${att.file.name} (${att.charCount} car.)", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f))
                        }
                        is PastedAttachment.ImageAttachment -> {
                            Image(att.bitmap.asImageBitmap(), null, Modifier.size(36.dp).clip(RoundedCornerShape(6.dp)))
                            Text("Imagen adjunta", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.weight(1f))
                        }
                    }
                    EddyIconButton(Icons.Rounded.Close, "Quitar adjunto", { attachment = null })
                }
            }
            if (!atTop) list()
            field()
            if (atTop) list()
        }
    }
}

@Composable
private fun SuggestionRow(s: Suggestion, onPick: () -> Unit, onFill: () -> Unit) {
    val icon: ImageVector = when (s.kind) {
        SuggestionKind.CLIPBOARD -> Icons.Rounded.ContentPaste
        SuggestionKind.BOOKMARK -> Icons.Rounded.Bookmark
        SuggestionKind.HISTORY -> Icons.Rounded.History
        SuggestionKind.SEARCH -> Icons.Rounded.Search
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onPick).padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 6.dp)) {
            Text(s.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (s.subtitle.isNotEmpty()) {
                Text(s.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        EddyIconButton(Icons.Rounded.NorthWest, str(R.string.use_in_address_bar, s.title), onFill, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun FindBar(state: FindState, onQuery: (String) -> Unit, onNext: (Boolean) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.secondaryContainer, shadowElevation = 4.dp) {
        Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = state.query,
                onValueChange = onQuery,
                modifier = Modifier.weight(1f).padding(vertical = 14.dp).focusRequester(focus),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSecondaryContainer),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onNext(true) }),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (state.query.isEmpty()) Text(str(R.string.find_in_page), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.6f))
                        inner()
                    }
                },
            )
            if (state.query.isNotEmpty()) {
                Text(
                    if (state.total == 0) str(R.string.no_results) else str(R.string.find_match_of_total, state.active, state.total),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
            EddyIconButton(Icons.Rounded.KeyboardArrowUp, str(R.string.previous_result), { onNext(false) }, enabled = state.total > 0)
            EddyIconButton(Icons.Rounded.KeyboardArrowDown, str(R.string.next_result), { onNext(true) }, enabled = state.total > 0)
            EddyIconButton(Icons.Rounded.Close, str(R.string.close_find), onClose)
        }
    }
}

@Composable
fun QuickNumpadBar(
    tab: BrowserTab?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val keys = remember { listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0") }
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            keys.forEach { digit ->
                Surface(
                    onClick = {
                        haptics.tick()
                        SmartClipboardHelper.injectNumpadKey(tab, digit)
                    },
                    modifier = Modifier.weight(1f).height(40.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = digit,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            Surface(
                onClick = {
                    haptics.tick()
                    SmartClipboardHelper.injectNumpadKey(tab, "BACKSPACE")
                },
                modifier = Modifier.height(40.dp).padding(start = 2.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Box(Modifier.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = "Borrar número",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            Surface(
                onClick = onClose,
                modifier = Modifier.height(40.dp),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Box(Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Cerrar teclado numérico",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
