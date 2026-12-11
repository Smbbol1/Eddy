package app.eddy.browser.browser

import android.graphics.Bitmap
import android.os.Message
import android.view.View
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.net.Uri
import app.eddy.browser.util.UrlUtils

class EddyChromeClient(private val tab: BrowserTab, private val host: BrowserHost) : WebChromeClient() {
    private var geolocationOrigin: String? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val finishStuckLoad = Runnable { if (tab.isLoading) { tab.progress = 100; tab.isLoading = false; tab.publishBlocked() } }

    override fun onProgressChanged(view: WebView, newProgress: Int) {
        if (tab.error != null) return
        handler.removeCallbacks(finishStuckLoad)
        tab.progress = newProgress
        tab.isLoading = newProgress < 100
        if (newProgress in 65..99 || (newProgress < 100 && tab.painted)) handler.postDelayed(finishStuckLoad, 4500L)
        tab.publishBlocked()
    }

    override fun onReceivedTitle(view: WebView, title: String?) {
        tab.title = title.orEmpty()
        host.onTitleChanged(tab)
    }

    override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
        icon ?: return
        tab.favicon = icon
        host.favicons.put(UrlUtils.displayHost(tab.url), icon, persist = !tab.incognito)
    }

    override fun onShowCustomView(view: View, callback: CustomViewCallback) = host.showCustomView(view, callback)
    override fun onHideCustomView() = host.hideCustomView()

    /** Avoids the grey placeholder box some sites show before a video starts. */
    override fun getDefaultVideoPoster(): Bitmap = poster

    private companion object {
        val poster: Bitmap by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }
    }

    override fun onPermissionRequest(request: PermissionRequest) = host.requestWebPermission(tab, request)
    override fun onPermissionRequestCanceled(request: PermissionRequest) = host.cancelWebPermission(request)
    override fun onGeolocationPermissionsHidePrompt() {
        geolocationOrigin?.let(host::cancelGeolocation)
        geolocationOrigin = null
    }

    override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
        onGeolocationPermissionsHidePrompt()
        geolocationOrigin = origin
        host.requestGeolocation(tab, origin, callback)
    }

    override fun onShowFileChooser(
        webView: WebView,
        filePathCallback: ValueCallback<Array<Uri>>,
        fileChooserParams: FileChooserParams,
    ): Boolean = host.requestFileChooser(filePathCallback, fileChooserParams)

    override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean =
        host.createPopup(tab, resultMsg, isUserGesture)

    override fun onCloseWindow(window: WebView) {
        (window as? EddyWebView)?.let(host::closeWindow)
    }
}
