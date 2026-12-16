package app.eddy.browser.browser

import app.eddy.browser.R
import app.eddy.browser.util.str
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Message
import android.util.Log
import android.webkit.HttpAuthHandler
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import app.eddy.browser.data.models.ExternalLinks
import app.eddy.browser.privacy.ContentBlocker
import app.eddy.browser.util.UrlUtils
import java.io.ByteArrayInputStream

class EddyWebViewClient(
    private val tab: BrowserTab,
    private val host: BrowserHost,
    private val factory: WebViewFactory,
) : WebViewClient() {

    /**
     * A blocked request answers with empty content of the type the page asked for. Answering an image with
     * an error made WebView draw its broken-image placeholder where the ad used to be; a transparent pixel
     * leaves nothing behind.
     */
    private fun blocked(request: WebResourceRequest): WebResourceResponse {
        val accept = request.requestHeaders["Accept"].orEmpty()
        val url = request.url.toString().substringBefore('?').lowercase()
        val image = accept.contains("image/") || IMAGE_SUFFIXES.any { url.endsWith(it) }
        val mime = when {
            image -> "image/gif"
            accept.contains("text/css") || url.endsWith(".css") -> "text/css"
            accept.contains("javascript") || url.endsWith(".js") -> "application/javascript"
            accept.contains("text/html") -> "text/html"
            else -> "text/plain"
        }
        val body = if (image) TRANSPARENT_GIF else ByteArray(0)
        return WebResourceResponse(mime, null, 200, "OK", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(body))
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val uri = request.url
        val scheme = uri.scheme?.lowercase().orEmpty()
        when (scheme) {
            "http", "https" -> {
                val url = uri.toString()
                if (request.isForMainFrame && blockAdNavigation(view, url, request.hasGesture() && !request.isRedirect)) return true
                if (request.isForMainFrame && request.hasGesture() && openInApp(view, uri)) return true
                val upgraded = factory.upgrade(url)
                // The upgraded page redirects straight back to http: upgrading again would loop forever.
                if (request.isForMainFrame && request.isRedirect && upgraded != url &&
                    tab.httpsUpgradedFrom?.let { UrlUtils.host(it) == UrlUtils.host(url) } == true
                ) {
                    view.stopLoading()
                    tab.error = PageError(ErrorKind.INSECURE, url, "")
                    tab.url = url
                    tab.isLoading = false
                    tab.security = Security.INSECURE
                    return true
                }
                if (request.isForMainFrame && upgraded != url) {
                    tab.httpsUpgradedFrom = url
                    view.loadUrl(upgraded)
                    return true
                }
                if (request.isForMainFrame) {
                    // Keep the marker for the upgraded URL itself; drop it once the tab moves somewhere else.
                    if (tab.httpsUpgradedFrom?.let { UrlUtils.host(it) != UrlUtils.host(url) } == true) tab.httpsUpgradedFrom = null
                    (view as? EddyWebView)?.let { factory.prepare(tab, it, url) }
                    val clean = factory.stripTracking(tab, url)
                    if (clean != url) {
                        view.loadUrl(clean)
                        return true
                    }
                }
                return false
            }
            "about", "data", "blob", "file", "javascript", "view-source" -> return false
            "intent" -> {
                if (!request.isForMainFrame) return true
                val raw = uri.toString()
                runCatching { Intent.parseUri(raw, Intent.URI_INTENT_SCHEME) }.getOrNull()?.let {
                    // Strip anything that could target our own components or carry selectors.
                    it.selector = null
                    it.component = null
                    host.handleExternalIntent(tab, it, request.hasGesture(), it.getStringExtra("browser_fallback_url"))
                }
                return true
            }
            else -> {
                if (!request.isForMainFrame) return true
                host.handleExternalIntent(tab, Intent(Intent.ACTION_VIEW, uri), request.hasGesture(), null)
                return true
            }
        }
    }

    /**
     * A tapped link to another site that an app claims (TikTok, WhatsApp, Telegram, Play Store…) opens in that app,
     * like Chrome does. Links within the current site stay here, so browsing tiktok.com in Eddy keeps working.
     * shortcut: Android 11+ only (FLAG_ACTIVITY_REQUIRE_NON_BROWSER); Android 10 would need QUERY_ALL_PACKAGES.
     */
    private fun openInApp(view: WebView, uri: Uri): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || host.settings.externalLinks == ExternalLinks.NEVER) return false
        if (UrlUtils.host(uri.toString()) == UrlUtils.host(tab.url)) return false
        val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
            .addFlags(Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER or Intent.FLAG_ACTIVITY_NEW_TASK)
        // Throws ActivityNotFoundException when only browsers handle the link.
        if (runCatching { view.context.startActivity(intent) }.isFailure) return false
        // A new tab opened only to reach the app would be left empty behind it, like Chrome closes it.
        if (tab.popup && !UrlUtils.isWebUrl(tab.url)) view.post { (view as? EddyWebView)?.let(host::closeWindow) }
        return true
    }

    /**
     * Popunder ads open a window and send it to an ad server, often on a real tap, so the popup gesture
     * check lets them through; tab-under and redirect ads send the current tab there instead. Main-frame
     * loads skip [shouldInterceptRequest], so check the destination here: a popup closes, any other tab
     * stays on its page. A tap the user made shows a warning they can click through instead.
     * Same-site navigations pass so a blocked vendor's own site still works.
     */
    private fun blockAdNavigation(view: WebView, url: String, userTap: Boolean = false): Boolean {
        val h = UrlUtils.host(url)
        if (h.isEmpty() || (!tab.popup && !ContentBlocker.isThirdParty(h, tab.pageHost))) return false
        if (!host.blocker.isBlocked(h, tab.blockingActive, tab.trackerBlockingActive)) return false
        // Private browsing leaves no hosts in the app log.
        if (!tab.incognito) Log.d("ContentBlocker", "Stopped navigation to $h")
        tab.blockedRaw++
        host.blocker.blockedTotal.incrementAndGet()
        tab.publishBlocked()
        if (tab.popup) {
            view.stopLoading()
            view.post { (view as? EddyWebView)?.let(host::closeWindow) }
        } else if (userTap) {
            tab.error = PageError(ErrorKind.BLOCKED, url, "")
        }
        return true
    }

    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
        if (url.startsWith(ERROR_SCHEME) || (tab.popup && blockAdNavigation(view, url))) return
        tab.pageHost = UrlUtils.host(url)
        val newPage = tab.url != url
        tab.url = url
        tab.isLoading = true
        tab.progress = 5
        tab.error?.sslHandler?.cancel()
        tab.error = null
        if (newPage) { tab.blockedRaw = 0; tab.blockedCount = 0 }
        tab.security = securityFor(url)
        tab.favicon = host.favicons.peek(UrlUtils.displayHost(url))
        syncNav(view)
    }

    override fun onPageCommitVisible(view: WebView, url: String) {
        tab.painted = true
    }

    override fun onPageFinished(view: WebView, url: String) {
        tab.painted = true // fallback for loads that never report a visible commit
        if (url.startsWith(ERROR_SCHEME)) return
        tab.isLoading = false
        tab.progress = 100
        tab.publishBlocked()
        host.blocker.saveStats()
        syncNav(view)
        // The panel lives in the page, so a navigation wipes it; put it back where the user left it on.
        if (tab.devToolsActive) DevTools.show(view.context, view)
        // Reader mode rewrites the document, so a navigation wipes it too.
        if (tab.readerActive) ReaderMode.show(view.context, view) { ok -> if (!ok) tab.readerActive = false }
        if (tab.error == null) host.onPageFinished(tab)
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
        if (url.startsWith(ERROR_SCHEME)) return
        tab.painted = true
        tab.url = url
        if (tab.error == null) tab.security = securityFor(url)
        syncNav(view)
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (!request.isForMainFrame) return
        val desc = error.description?.toString().orEmpty()
        // Chromium reports ERR_ABORTED (-3) during normal SPA/Turbo transitions, redirects, or user stops;
        // treating it as a fatal page failure hides valid pages like GitHub.
        if (error.errorCode == -3 || desc.contains("ERR_ABORTED", ignoreCase = true)) return
        val url = request.url.toString()
        // Compare hosts, not whole URLs: WebView normalises the URL it reports (a trailing slash, for one).
        val upgradedFrom = tab.httpsUpgradedFrom?.takeIf { UrlUtils.isHttps(url) && UrlUtils.host(it) == UrlUtils.host(url) }
        val kind = when {
            !factory.isOnline() -> ErrorKind.OFFLINE
            // The page exists over http and only the upgrade failed, so say that instead of "not available".
            upgradedFrom != null -> ErrorKind.INSECURE
            error.errorCode == ERROR_HOST_LOOKUP -> ErrorKind.DNS
            error.errorCode == ERROR_TIMEOUT -> ErrorKind.TIMEOUT
            error.errorCode == ERROR_FAILED_SSL_HANDSHAKE -> ErrorKind.SSL
            else -> ErrorKind.UNAVAILABLE
        }
        val detail = if (desc.isNotBlank()) "$desc (${error.errorCode})" else "ERR_${error.errorCode}"
        tab.error?.sslHandler?.cancel()
        tab.error = PageError(
            kind, if (kind == ErrorKind.INSECURE) upgradedFrom!! else url,
            detail,
        )
        tab.url = url
        tab.isLoading = false
        tab.security = if (kind == ErrorKind.SSL) Security.ERROR else securityFor(url)
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        val url = error.url ?: view.url.orEmpty()
        // Sub-resource certificate problems must never be waved through.
        if (url != tab.url && url != view.url) { handler.cancel(); return }
        tab.error?.sslHandler?.cancel()
        val reason = when (error.primaryError) {
            SslError.SSL_UNTRUSTED -> str(R.string.the_certificate_is_untrusted)
            SslError.SSL_EXPIRED -> str(R.string.the_certificate_has_expired)
            SslError.SSL_IDMISMATCH -> str(R.string.the_certificate_belongs_to_a_different_s)
            SslError.SSL_NOTYETVALID -> str(R.string.the_certificate_is_not_valid_yet)
            SslError.SSL_DATE_INVALID -> str(R.string.the_certificate_date_is_invalid)
            else -> str(R.string.the_certificate_is_invalid)
        }
        tab.error = PageError(ErrorKind.SSL, url, reason, handler)
        tab.url = url
        tab.isLoading = false
        tab.security = Security.ERROR
    }

    override fun onReceivedHttpAuthRequest(view: WebView, handler: HttpAuthHandler, host: String, realm: String) {
        this.host.requestHttpAuth(tab, handler, host, realm)
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val reqUrl = request.url.toString()
        val reqHost = request.url.host?.lowercase()
        val pageHost = tab.pageHost
        val isAiPage = pageHost.isNotEmpty() && AI_SAFE_HOSTS.any { d -> pageHost == d || pageHost.endsWith("." + d) }
        if (!isAiPage && !request.isForMainFrame && (tab.blockingActive || tab.trackerBlockingActive) && reqHost != null) {
            if (host.blocker.isRequestBlocked(reqUrl, reqHost, pageHost, tab.blockingActive, tab.trackerBlockingActive)) {
                tab.blockedRaw++
                host.blocker.blockedTotal.incrementAndGet()
                if (!tab.incognito) Log.d("ContentBlocker", "Blocked $reqHost on $pageHost")
                return blocked(request)
            }
        }
        if (host.settings.media3BackgroundPlayer && !tab.incognito && reqHost != null &&
            NON_MEDIA_HOSTS.none { d -> reqHost == d || reqHost.endsWith(".$d") }
        ) {
            val cleanPath = reqUrl.substringBefore('?').substringBefore('#').lowercase()
            val isStream = MEDIA_SUFFIXES.any { cleanPath.endsWith(it) }
            val isSegment = cleanPath.endsWith(".ts") || cleanPath.endsWith(".m4s")
            val vm = host as? BrowserViewModel
            if (vm != null && vm.mediaPlayer.isActive && (isStream || isSegment)) {
                view.post {
                    view.evaluateJavascript(
                        "(function(){document.querySelectorAll('video,audio').forEach(function(m){try{m.pause();m.muted=true;m.volume=0;}catch(e){}});})()",
                        null,
                    )
                }
            }
            val sameTabAlreadyPlaying = vm != null && vm.mediaPlayer.isActive && vm.mediaPlayer.currentTabId == tab.id
            if (isStream && vm != null && sameTabAlreadyPlaying && vm.mediaPlayer.mediaUrl != reqUrl) {
                val headers = buildMap {
                    request.requestHeaders.forEach { (k, v) -> if (v.isNotBlank()) put(k, v) }
                    if (!containsKey("Referer") && tab.url.startsWith("http")) put("Referer", tab.url)
                    val ck = factory.cookieManager(tab.incognito).getCookie(reqUrl)
                    if (!ck.isNullOrBlank()) put("Cookie", ck)
                }
                view.post {
                    vm.mediaPlayer.attachSecondaryTrack(request.url, headers = headers)
                }
            } else if (isStream && vm != null && !sameTabAlreadyPlaying && vm.mediaPlayer.mediaUrl != reqUrl) {
                val isVid = cleanPath.endsWith(".mp4") || cleanPath.endsWith(".webm") || cleanPath.endsWith(".m3u8")
                val mediaTitle = tab.title.ifBlank { request.url.lastPathSegment ?: tab.host }
                val headers = buildMap {
                    request.requestHeaders.forEach { (k, v) -> if (v.isNotBlank()) put(k, v) }
                    if (!containsKey("Referer") && tab.url.startsWith("http")) put("Referer", tab.url)
                    val ck = factory.cookieManager(tab.incognito).getCookie(reqUrl)
                    if (!ck.isNullOrBlank()) put("Cookie", ck)
                }
                view.post {
                    vm.playWithMedia3(request.url, mediaTitle, tab = tab, likelyVideo = isVid, headers = headers)
                    val hookJs = if (host.settings.batteryOptimization) {
                        "(function(){if(!window.__eddyMuteHook){var ticks=0;window.__eddyMuteHook=setInterval(function(){ticks++;document.querySelectorAll('video,audio').forEach(function(m){if(!m.paused||!m.muted){m.pause();m.muted=true;m.volume=0;}});if(ticks>25){clearInterval(window.__eddyMuteHook);window.__eddyMuteHook=null;}},400);}})()"
                    } else {
                        "(function(){if(!window.__eddyMuteHook){window.__eddyMuteHook=setInterval(function(){document.querySelectorAll('video,audio').forEach(function(m){if(!m.paused||!m.muted){m.pause();m.muted=true;m.volume=0;}});},400);}})()"
                    }
                    view.evaluateJavascript(hookJs, null)
                }
            }
        }
        return null
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        host.onRenderGone(tab)
        return true
    }

    override fun onFormResubmission(view: WebView, dontResend: Message, resend: Message) = dontResend.sendToTarget()

    private fun syncNav(view: WebView) {
        tab.canGoBack = view.canGoBack()
        tab.canGoForward = view.canGoForward()
    }

    private fun securityFor(url: String) = when {
        UrlUtils.isHttps(url) && factory.hasCertificateException(url) -> Security.ERROR
        UrlUtils.isHttps(url) -> Security.SECURE
        url.startsWith("http://", true) -> Security.INSECURE
        else -> Security.NONE
    }

    private companion object {
        const val ERROR_SCHEME = "chrome-error://"
        val AI_SAFE_HOSTS = setOf("google.com", "https://google.com", "https://google.com", "chatgpt.com", "openai.com", "claude.ai", "anthropic.com", "deepseek.com", "perplexity.ai", "grok.com", "x.com", "microsoft.com", "qwen.ai", "mistral.ai", "kimi.com", "poe.com")
        val NON_MEDIA_HOSTS = setOf(
            "google.com", "gstatic.com", "googleapis.com", "googleusercontent.com",
            "chatgpt.com", "openai.com", "claude.ai", "anthropic.com",
            "deepseek.com", "perplexity.ai", "duckduckgo.com", "github.com",
        )
        val MEDIA_SUFFIXES = listOf(".mp4", ".m3u8", ".mp3", ".webm")
        val IMAGE_SUFFIXES = listOf(".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".avif", ".ico", ".bmp")
        /** 1x1 fully transparent GIF. */
        val TRANSPARENT_GIF: ByteArray = android.util.Base64.decode(
            "R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7", android.util.Base64.DEFAULT,
        )
    }
}
