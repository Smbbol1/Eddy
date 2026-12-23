package app.eddy.browser.browser

import app.eddy.browser.R
import app.eddy.browser.util.str
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.unit.dp
import app.eddy.browser.ui.animation.rememberHaptics
import app.eddy.browser.ui.theme.LocalReducedMotion
import app.eddy.browser.ui.theme.Dimens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Shared between the mic button and the trace it feeds, so the held state can be shown away from the finger. */
@Stable
class VoiceState {
    var listening by mutableStateOf(false)
        internal set
    /** Smoothed microphone level, 0..1. */
    var level by mutableFloatStateOf(0f)
        internal set
}

@Composable
fun rememberVoiceState(): VoiceState = remember { VoiceState() }

/**
 * Dictation for the omnibox: one tap starts listening, a second tap ends it, and the recogniser also
 * ends the utterance by itself. The best transcript so far is pushed to [onText] as it arrives.
 *
 * It is a toggle rather than a press-and-hold because the omnibox resizes while transcripts stream in,
 * and a held button that moves under a still finger loses the gesture.
 *
 * Renders nothing when the device has no recognition service, so there is no dead button.
 */
@Composable
fun VoiceInputButton(onText: (String) -> Unit, state: VoiceState = rememberVoiceState(), autoStart: Boolean = false, onAutoStarted: () -> Unit = {}, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // A package-manager query; the omnibox recomposes on every keystroke, so ask once.
    if (!remember { SpeechRecognizer.isRecognitionAvailable(context) }) return

    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val locale = remember { java.util.Locale.getDefault().toLanguageTag() }
    // Set when the recogniser reports back, so the watchdog below can tell a finished session from a stuck one.
    val finished = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    // Each session's watchdog only acts while its own session is the current one.
    val session = remember { java.util.concurrent.atomic.AtomicInteger() }
    // The mic tap that asked for permission still wants to dictate once it is granted.
    var startAfterGrant by remember { mutableStateOf(false) }
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; if (!it) startAfterGrant = false }

    val recognizer = remember {
        SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                private fun best(results: Bundle?) =
                    results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

                override fun onPartialResults(partialResults: Bundle?) { best(partialResults)?.let(onText) }
                override fun onResults(results: Bundle?) { best(results)?.let(onText); stop(state); finished.set(true) }
                override fun onError(error: Int) { stop(state); finished.set(true) }
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                // The reported range is roughly -2..10 dB; anything quieter reads as silence.
                override fun onRmsChanged(rmsdB: Float) { state.level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }
    DisposableEffect(recognizer) { onDispose { recognizer.destroy() } }

    val toggle: () -> Unit = {
        when {
            !granted -> { startAfterGrant = true; askPermission.launch(Manifest.permission.RECORD_AUDIO) }
            // stopListening keeps whatever was said; cancel would throw it away.
            state.listening -> { recognizer.stopListening(); stop(state); haptics.tick() }
            else -> {
                state.listening = true
                state.level = 0f
                finished.set(false)
                val mine = session.incrementAndGet()
                haptics.confirm()
                recognizer.startListening(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        // A web-search model is tuned for short queries and site names, which is what
                        // an address bar gets; free-form dictation mishears them as ordinary prose.
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
                        // The server-side recogniser is markedly better than the on-device fallback.
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName),
                )
                // A recogniser that never reports back would hold the microphone open, so drop
                // the session if nothing has arrived long after the last word.
                scope.launch {
                    delay(30_000)
                    if (session.get() == mine && !finished.get()) { recognizer.cancel(); stop(state) }
                }
            }
        }
    }
    LaunchedEffect(granted) { if (granted && startAfterGrant) { startAfterGrant = false; if (!state.listening) toggle() } }
    // Keyed on the request, not Unit: the editor may already be open when the widget's mic asks again.
    LaunchedEffect(autoStart) { if (autoStart) { onAutoStarted(); if (!state.listening) toggle() } }

    val held = MaterialTheme.colorScheme.primary
    // The trace beside the omnibox carries the feedback; the button only needs to read as pressed.
    val fill by animateFloatAsState(if (state.listening) 1f else 0f, spring(dampingRatio = 0.7f), label = "voiceFill")

    Box(
        modifier
            .sizeIn(minWidth = Dimens.touchTarget, minHeight = Dimens.touchTarget)
            .drawBehind {
                if (fill <= 0f) return@drawBehind
                val d = size.minDimension * 0.86f * fill
                drawRoundRect(
                    held,
                    topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f),
                    size = Size(d, d),
                    cornerRadius = CornerRadius(d * 0.42f),
                )
            }
            .clickable(
                role = Role.Button,
                onClickLabel = if (state.listening) str(R.string.stop_dictation) else str(R.string.start_dictation),
            ) { toggle() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.Mic,
            if (state.listening) str(R.string.listening_tap_to_stop) else str(R.string.dictate),
            tint = if (state.listening) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun stop(state: VoiceState) {
    state.listening = false
    state.level = 0f
}

/**
 * The held state, shown where the finger is not: a running trace of what the microphone is hearing,
 * painted behind the text field. It claims no layout space of its own, because anything that grows
 * the omnibox would slide the button out from under the finger and cancel the hold.
 */
@Composable
fun Modifier.voiceTrace(state: VoiceState): Modifier {
    val reduced = LocalReducedMotion.current
    val ink = MaterialTheme.colorScheme.primary
    val history = remember { mutableStateListOf<Float>() }

    LaunchedEffect(state.listening, reduced) {
        if (!state.listening) { history.clear(); return@LaunchedEffect }
        if (reduced) return@LaunchedEffect
        while (true) {
            history.add(state.level)
            if (history.size > MAX_BARS) history.removeAt(0)
            delay(55)
        }
    }

    return drawBehind {
        if (!state.listening) return@drawBehind
        val barWidth = 3.dp.toPx()
        val step = barWidth + 4.dp.toPx()
        val slots = (size.width / step).toInt().coerceAtLeast(1)
        val floor = 2.dp.toPx()
        val span = size.height * 0.62f
        // Reduced motion gets one steady meter instead of a moving trace.
        val readings = if (reduced) List(slots) { state.level } else history.takeLast(slots)
        readings.forEachIndexed { i, value ->
            // Counted from the right, so the newest reading lands next to the button.
            val fromRight = readings.lastIndex - i
            val x = size.width - (fromRight + 1) * step
            val h = floor + value * (span - floor)
            val age = if (readings.size <= 1) 0f else fromRight.toFloat() / (readings.size - 1)
            drawRoundRect(
                ink,
                topLeft = Offset(x, (size.height - h) / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f),
                alpha = (1f - age * 0.85f) * 0.55f,
            )
        }
    }
}

private const val MAX_BARS = 64

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ToolbarContinuousVoiceButton(
    tab: BrowserTab?,
    scale: Float = 1f,
    onInterceptTap: (() -> Boolean)? = null,
    onLongPress: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    if (!remember { SpeechRecognizer.isRecognitionAvailable(context) }) return
    val scope = rememberCoroutineScope()
    val am = remember { context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager }
    val haptics = rememberHaptics()
    val locale = remember { java.util.Locale.getDefault().toLanguageTag() }
    val home = tab == null || tab.isHome

    var active by remember { mutableStateOf(false) }
    var startAfterGrant by remember { mutableStateOf(false) }
    var partialLen by remember { mutableStateOf(0) }
    var granted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (!ok) startAfterGrant = false
    }

    val buildIntent = remember(locale, context.packageName) {
        {
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 10000L)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 10000L)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
    }

    val curTab by rememberUpdatedState(tab)
    val recognizer = remember { SpeechRecognizer.createSpeechRecognizer(context) }
    DisposableEffect(recognizer) {
        onDispose {
            active = false
            runCatching { recognizer.destroy() }
        }
    }
    DisposableEffect(active) { if (active) { runCatching { am?.adjustStreamVolume(1, -100, 0); am?.adjustStreamVolume(5, -100, 0) } }; onDispose { runCatching { am?.adjustStreamVolume(1, 100, 0); am?.adjustStreamVolume(5, 100, 0) } } }
    var blinkOn by remember { mutableStateOf(true) }
    LaunchedEffect(active) { if (!active) { blinkOn = true; return@LaunchedEffect }; while (active) { blinkOn = true; delay(420); blinkOn = false; delay(420) } }
    LaunchedEffect(tab?.id, home) { if (active) { active = false; partialLen = 0; runCatching { recognizer.cancel() } } }
    LaunchedEffect(active, tab) { var lastSig = SmartClipboardHelper.voiceAutoStopSignal.get(); while (active) { delay(220); val curSig = SmartClipboardHelper.voiceAutoStopSignal.get(); if (curSig != lastSig) { active = false; partialLen = 0; runCatching { recognizer.stopListening() }; break }; tab?.webView?.evaluateJavascript("(function(){var f=!!window.__eddyChatSubmitted;window.__eddyChatSubmitted=false;var u=!!window.__eddyUserTouched;window.__eddyUserTouched=false;return (f?'S':'')+(u?'U':'')})()") { res -> if (res != null && res.contains("U")) { partialLen = 0 }; if (res != null && res.contains("S") && active) { active = false; partialLen = 0; runCatching { recognizer.stopListening() } } } } }

    DisposableEffect(recognizer) {
        recognizer.setRecognitionListener(object : RecognitionListener {
            private fun best(results: Bundle?) =
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

            override fun onPartialResults(partialResults: Bundle?) {
                if (!active) return
                val txt = best(partialResults) ?: return
                partialLen = SmartClipboardHelper.injectVoiceSegment(curTab, txt, isFinal = false, prevPartialLen = partialLen)
            }

            override fun onResults(results: Bundle?) {
                val txt = best(results)
                if (txt != null) {
                    partialLen = SmartClipboardHelper.injectVoiceSegment(curTab, txt, isFinal = true, prevPartialLen = partialLen)
                } else {
                    partialLen = 0
                }
                if (active) {
                    runCatching { recognizer.startListening(buildIntent()) }
                }
            }

            override fun onError(error: Int) {
                partialLen = 0
                if (!active) return
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS || error == SpeechRecognizer.ERROR_CLIENT) {
                    active = false
                    return
                }
                scope.launch { delay(350); if (active) runCatching { recognizer.cancel(); recognizer.startListening(buildIntent()) } }
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose {}
    }

    val toggle: () -> Unit = {
        if (home) {
            android.widget.Toast.makeText(context, "Abre una página para dictar", android.widget.Toast.LENGTH_SHORT).show()
        } else if (!granted) {
            startAfterGrant = true
            askPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else if (active) {
            active = false
            partialLen = 0
            haptics.tick()
            runCatching { recognizer.stopListening() }
        } else {
            active = true
            partialLen = 0
            haptics.confirm()
            tab?.webView?.evaluateJavascript("window.__eddyChatSubmitted=false;window.__eddyUserTouched=false;",null)
            runCatching { recognizer.cancel(); recognizer.startListening(buildIntent()) }
        }
    }

    LaunchedEffect(granted) {
        if (granted && startAfterGrant) {
            startAfterGrant = false
            if (!active && !home) {
                active = true
                partialLen = 0
                runCatching { recognizer.startListening(buildIntent()) }
            }
        }
    }

    val activeRed = androidx.compose.ui.graphics.Color(0xFFE53935)
    val idleColor = if (!home) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)

    Box(
        Modifier
            .sizeIn(minWidth = (26f * scale).coerceAtLeast(4f).dp, minHeight = (26f * scale).coerceAtLeast(4f).dp)
            .combinedClickable(onClick = { if (onInterceptTap?.invoke() != true && !home) toggle() }, onLongClick = onLongPress),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.Mic,
            if (active) "Detener dictado" else "Dictar a la página",
            Modifier.size((17f * scale).coerceAtLeast(2f).dp),
            tint = if (active) (if (blinkOn) activeRed else activeRed.copy(alpha = 0.2f)) else idleColor,
        )
    }
}
