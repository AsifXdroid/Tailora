package dev.tailora

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.window.OnBackInvokedDispatcher
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/** Full-screen WebView for the selected computer, with the floating ball and settings panel on top. */
class MainActivity : Activity() {
    private lateinit var root: FrameLayout
    private lateinit var webFrame: FrameLayout
    private lateinit var saved: Saved
    private lateinit var thumbnails: Thumbnails
    private lateinit var ball: FloatingBall
    private lateinit var settings: SettingsPanel
    private lateinit var overlay: StatsOverlay
    private var web: WebView? = null
    private var origin: String? = null
    private var openedWithH264 = false
    private var askedLocalNetwork = false
    private var inFront = false
    private var failure: AlertDialog? = null

    private val zoom = ViewZoom()
    private var lastTapX = 0.5f
    private var lastTapY = 0.5f
    private var keyboardActive = false
    private var autoRotatedToPortrait = false
    private var pendingKeyboardZoom = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        saved = Saved(this)
        thumbnails = Thumbnails(this)
        saved.watch(deviceRemoved)
        applyOrientation()
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode =
                if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        webFrame = ZoomFrame().apply {
            setBackgroundColor(Color.BLACK)
            clipChildren = true
            addOnLayoutChangeListener { _, l, t, r, b, oldL, oldT, oldR, oldB ->
                if (r - l != oldR - oldL || b - t != oldB - oldT) {
                    if (pendingKeyboardZoom) {
                        post { applyPendingZoomIfReady() }
                    } else if (zoom.scale > ViewZoom.MIN_SCALE) {
                        zoom.clamp((r - l).toFloat(), (b - t).toFloat())
                        applyZoom(animate = false)
                    }
                }
            }
        }
        ball = FloatingBall(this, saved).apply { setOnClickListener { openSettings() } }
        settings = SettingsPanel(this, saved, SettingsActions())
        val size = dp(48)
        overlay = StatsOverlay(this, saved)
        overlay.onMoved = { placeBall(root.rootWindowInsets) }
        root.addView(webFrame, FrameLayout.LayoutParams(-1, -1))
        root.addView(overlay, FrameLayout.LayoutParams(-2, -2))
        root.addView(ball, FrameLayout.LayoutParams(size, size))
        root.addView(settings, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        root.setOnApplyWindowInsetsListener { v, insets ->
            arrange(insets)
            keepBarsHidden(insets)
            v.onApplyWindowInsets(insets)
        }
        root.addOnLayoutChangeListener { _, l, t, right, b, oldL, oldT, oldR, oldB ->
            if (right - l != oldR - oldL || b - t != oldB - oldT) root.post { arrange(root.rootWindowInsets) }
        }
        hideSystemBars()

        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { back() }
        }

        openSaved()
    }

    // Called when a computer was chosen in the device list
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openSaved()
    }

    private fun openSaved() {
        val chosen = saved.device?.origin
        if (chosen == null) {
            startActivity(Intent(this, ConnectActivity::class.java))
            finish()
        } else if (chosen != origin || web == null) {
            // Same computer as the one already connected: go straight back to the picture, no reconnect
            origin = chosen
            open()
        }
    }

    // The connected computer was deleted in the device list: disconnect at once. Kept as a
    // field because the system only holds listeners weakly
    private val deviceRemoved = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        val current = origin
        if (current != null && !isFinishing && saved.devices.none { it.origin == current }) {
            closeWeb()
            origin = null
            finish()
        }
    }

    @Deprecated("Used on Android 12 and below")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() = back()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onResume() {
        super.onResume()
        inFront = true
        root.removeCallbacks(giveUp)
        KeepAliveService.stop(this)
        // Orientation, codec, stats or ball position may have changed in the device-list settings while away
        applyOrientation()
        arrange(root.rootWindowInsets)
        // Left too long and already disconnected, or the web process was reclaimed in the background
        val needsOpen = if (web == null) failure?.isShowing != true else openedWithH264 != saved.forceH264
        if (origin != null && needsOpen) open()
        pollStats()
    }

    override fun onPause() {
        root.removeCallbacks(poll)
        takeThumbnail()
        inFront = false
        // A short trip to the background does not disconnect: the page keeps receiving frames
        // and asks for a fresh one when the user returns
        if (web != null && !isFinishing) {
            KeepAliveService.start(this)
            root.postDelayed(giveUp, KEEP_MS)
        }
        super.onPause()
    }

    private val giveUp = Runnable {
        closeWeb()
        KeepAliveService.stop(this)
    }

    override fun onDestroy() {
        saved.unwatch(deviceRemoved)
        root.removeCallbacks(giveUp)
        root.removeCallbacks(restoreAfterKeyboard)
        KeepAliveService.stop(this)
        closeWeb()
        super.onDestroy()
    }

    private fun open() {
        val target = origin ?: return
        failure?.dismiss()
        closeWeb()
        val view = createWeb(target)
        web = view
        openedWithH264 = saved.forceH264
        webFrame.addView(view, FrameLayout.LayoutParams(-1, -1))
        view.loadUrl(if (saved.forceH264) "$target/?codec=h264" else "$target/")
        view.requestFocus()
        root.postDelayed(firstThumbnail, 5000)
    }

    private val firstThumbnail = Runnable { takeThumbnail(retry = true) }

    /** Update the device-list thumbnail. Saved once when opening settings and once when leaving; retry waits for the first frame right after connecting. */
    private fun takeThumbnail(retry: Boolean = false) {
        root.removeCallbacks(firstThumbnail)
        val from = origin ?: return
        val view = web ?: return
        if (!saved.thumbnails) return
        view.evaluateJavascript("window.__shell ? window.__shell.thumbnail() : null") { json ->
            // The computer may have been deleted, changed or the option turned off while waiting
            if (web !== view || !saved.thumbnails || saved.devices.none { it.origin == from }) return@evaluateJavascript
            if (!thumbnails.save(from, json) && retry && inFront) root.postDelayed(firstThumbnail, 5000)
        }
    }

    private fun closeWeb() {
        root.removeCallbacks(firstThumbnail)
        zoom.reset()
        web?.let {
            webFrame.removeView(it)
            it.destroy()
        }
        web = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWeb(target: String) = WebView(this).apply {
        setBackgroundColor(Color.BLACK)
        overScrollMode = View.OVER_SCROLL_NEVER
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            useWideViewPort = true
            loadWithOverviewMode = true
            textZoom = 100
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            setGeolocationEnabled(false)
        }
        webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) = request.deny()

            // Before the first frame arrives WebView stretches a grey play icon full screen; use plain black instead
            override fun getDefaultVideoPoster(): Bitmap =
                Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        }
        webViewClient = Client(target)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            val script = assets.open("inject.js").bufferedReader().use { it.readText() }
            WebViewCompat.addDocumentStartJavaScript(this, script, setOf(target))
        }
    }

    private inner class Client(private val target: String) : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            if (PcAddress.sameOrigin(url.toString(), target)) return false
            // Only http(s) links the user actually tapped go to the system browser; everything else is dropped
            if (request.isForMainFrame && request.hasGesture() && url.scheme in setOf("http", "https")) openInBrowser(url)
            return true
        }

        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
            val url = request.url.toString()
            if (PcAddress.sameOrigin(url, target) || request.url.scheme in setOf("blob", "data")) return null
            return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), "".byteInputStream())
        }

        // Certificate problems cancel the connection; there is no "proceed anyway"
        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            fail("Certificate verification failed; connection refused (error ${error.primaryError}).")
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (!request.isForMainFrame) return
            val reason = error.description.toString()
            if ("LOCAL_NETWORK_PERMISSION" in reason && Build.VERSION.SDK_INT >= 37 && !askedLocalNetwork) {
                askedLocalNetwork = true
                requestPermissions(arrayOf(Manifest.permission.ACCESS_LOCAL_NETWORK), 1)
                return
            }
            fail("Can't open the computer: $reason\n\nCheck that Tailscale is connected, the computer is on, and TailRemote is running.")
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame) fail("The computer returned HTTP ${response.statusCode}.")
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            closeWeb()
            if (inFront) fail(if (detail.didCrash()) "The web process crashed." else "The web process was reclaimed by the system.")
            return true
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        open()
    }

    private fun fail(message: String) {
        if (isFinishing) return
        // One failure can trigger several callbacks; keep only the first dialog that explains why
        if (failure?.isShowing == true) return
        failure = AlertDialog.Builder(this).setTitle("Connection failed").setMessage(message)
            .setPositiveButton("Retry") { _, _ -> open() }
            .setNeutralButton("Device list") { _, _ -> showDevices() }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showDevices() {
        startActivity(Intent(this, ConnectActivity::class.java).putExtra(ConnectActivity.EXTRA_LIST, true))
    }

    private fun back() {
        if (settings.visibility == View.VISIBLE) settings.close() else openSettings()
    }

    private fun openSettings() {
        web?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }
        ball.visibility = View.GONE
        settings.open()
        takeThumbnail()
        pollStats()
    }

    private fun applyOrientation() {
        val portrait = saved.portrait || autoRotatedToPortrait
        requestedOrientation =
            if (portrait) ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }

    private inner class SettingsActions : SettingsPanel.Actions {
        override fun orientationChanged() {
            autoRotatedToPortrait = false
            applyOrientation()
        }

        override fun portraitOnKeyboardChanged() {
            if (!saved.portraitOnKeyboard && (autoRotatedToPortrait || zoom.scale > ViewZoom.MIN_SCALE)) {
                autoRotatedToPortrait = false
                pendingKeyboardZoom = false
                zoom.reset()
                applyZoom(animate = false)
                applyOrientation()
            }
        }

        override fun codecChanged() = open()
        override fun reconnect() = open()
        override fun showDevices() = this@MainActivity.showDevices()
        override fun resetBall() = ball.reset()
        override fun quit() = finishAndRemoveTask()
        override fun thumbnailsChanged() {
            if (saved.thumbnails) takeThumbnail() else thumbnails.deleteAll()
        }

        override fun closed() {
            ball.visibility = View.VISIBLE
            web?.requestFocus()
        }

        override fun openLink(url: String) = openInBrowser(Uri.parse(url))
        override fun statsChanged() {
            overlay.arrange(root.rootWindowInsets)
            pollStats()
        }
    }

    private val poll = Runnable { pollStats() }

    /** The ball overlay and settings share this one read. It stops when neither is shown, costing nothing. */
    private fun pollStats() {
        root.removeCallbacks(poll)
        if (!saved.stats && settings.visibility != View.VISIBLE) return
        web?.evaluateJavascript("window.__shell ? window.__shell.read() : null") {
            val stats = Stats.parse(it)
            overlay.show(stats)
            settings.showStats(stats)
        }
        root.postDelayed(poll, 1000)
    }

    private fun arrange(insets: WindowInsets?) {
        fitWebToIme(insets)
        settings.fit(insets)
        overlay.arrange(insets)
        placeBall(insets)
    }

    // Android 15+ enforces edge-to-edge for this app's targetSdk: the window no longer
    // resizes for the keyboard (adjustResize is ignored) and the page's
    // interactive-widget=resizes-content hint only works inside browsers. Shrink the
    // WebView container ourselves so the remote picture stays visible above the keyboard. On older
    // Android versions where the window really does resize, detect that and leave it be.
    private fun fitWebToIme(insets: WindowInsets?) {
        val lp = webFrame.layoutParams as? FrameLayout.LayoutParams ?: return
        val ime = insets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
        val full = resources.displayMetrics.heightPixels
        val windowAlreadyResized = root.height > 0 && root.height < full - dp(48)
        val target = if (ime > 0 && !windowAlreadyResized && root.height > ime) root.height - ime else -1 // -1 = MATCH_PARENT
        if (lp.height != target) {
            lp.height = target
            webFrame.layoutParams = lp
        }
        handleImeState(ime > 0)
    }

    private fun handleImeState(imeOpen: Boolean) {
        if (imeOpen) {
            root.removeCallbacks(restoreAfterKeyboard)
            if (!keyboardActive) {
                keyboardActive = true
                if (saved.portraitOnKeyboard) {
                    pendingKeyboardZoom = true
                    val currentlyPortrait = resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
                    if (!currentlyPortrait) {
                        autoRotatedToPortrait = true
                        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                    }
                }
            }
            if (pendingKeyboardZoom) webFrame.post { applyPendingZoomIfReady() }
        } else if (keyboardActive) {
            root.removeCallbacks(restoreAfterKeyboard)
            root.postDelayed(restoreAfterKeyboard, KEYBOARD_CLOSE_DELAY_MS)
        }
    }

    private val restoreAfterKeyboard = Runnable {
        keyboardActive = false
        pendingKeyboardZoom = false
        zoom.reset()
        applyZoom(animate = true)
        if (autoRotatedToPortrait) {
            autoRotatedToPortrait = false
            applyOrientation()
        }
    }

    private fun applyPendingZoomIfReady() {
        if (!pendingKeyboardZoom || !keyboardActive) return
        if (autoRotatedToPortrait && resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT) return
        val w = webFrame.width.toFloat()
        val h = webFrame.height.toFloat()
        if (w <= 0f || h <= 0f) return
        pendingKeyboardZoom = false
        zoom.focusOn(lastTapX, lastTapY, ViewZoom.TYPING_SCALE, w, h)
        applyZoom(animate = true)
    }

    private fun applyZoom(animate: Boolean) {
        val view = web ?: return
        view.pivotX = 0f
        view.pivotY = 0f
        if (animate) {
            view.animate().scaleX(zoom.scale).scaleY(zoom.scale).translationX(zoom.tx).translationY(zoom.ty).setDuration(180).start()
        } else {
            view.animate().cancel()
            view.scaleX = zoom.scale
            view.scaleY = zoom.scale
            view.translationX = zoom.tx
            view.translationY = zoom.ty
        }
    }

    /**
     * Hosts the WebView and intercepts two-finger pinch/pan while typing or zoomed in,
     * while recording the last single-finger tap coordinate for zoom-to-typing-area.
     */
    private inner class ZoomFrame : FrameLayout(this@MainActivity) {
        private var pinching = false
        private var lastFocusX = 0f
        private var lastFocusY = 0f

        private val scaleDetector = ScaleGestureDetector(
            this@MainActivity,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    lastFocusX = detector.focusX
                    lastFocusY = detector.focusY
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val w = width.toFloat()
                    val h = height.toFloat()
                    val fx = detector.focusX
                    val fy = detector.focusY
                    zoom.pan(fx - lastFocusX, fy - lastFocusY, w, h)
                    zoom.zoomAt(detector.scaleFactor, fx, fy, w, h)
                    lastFocusX = fx
                    lastFocusY = fy
                    applyZoom(animate = false)
                    return true
                }
            },
        )

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            val view = web
            val action = ev.actionMasked
            if (view != null && action == MotionEvent.ACTION_DOWN && !pinching) {
                lastTapX = zoom.toContentFractionX(ev.x, view.width.toFloat())
                lastTapY = zoom.toContentFractionY(ev.y, view.height.toFloat())
            }

            val allowPinch = keyboardActive || zoom.scale > ViewZoom.MIN_SCALE
            if (allowPinch) {
                scaleDetector.onTouchEvent(ev)
                if (ev.pointerCount >= 2 && !pinching) {
                    pinching = true
                    val cancel = MotionEvent.obtain(ev).apply { this.action = MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                }
                if (pinching) {
                    if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                        pinching = false
                    }
                    return true
                }
            } else if (pinching && (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)) {
                pinching = false
            }

            return super.dispatchTouchEvent(ev)
        }
    }

    private fun placeBall(insets: WindowInsets?) {
        if (root.width == 0) return
        val gap = dp(6).toFloat()
        val holes = insets?.displayCutout?.boundingRects.orEmpty().map { Block(it.left - gap, it.top - gap, it.right + gap, it.bottom + gap) }
        ball.place(BallPlacement(root.width.toFloat(), root.height.toFloat(), dp(48).toFloat(), dp(6).toFloat(), dp(16).toFloat(), holes + listOfNotNull(overlay.block())))
    }

    private val rehide = Runnable { hideSystemBars() }

    /** System bars revealed by a swipe do not hide themselves; hide them again after two seconds. */
    private fun keepBarsHidden(insets: WindowInsets) {
        if (Build.VERSION.SDK_INT < 30) return
        root.removeCallbacks(rehide)
        val shown = insets.isVisible(WindowInsets.Type.statusBars()) || insets.isVisible(WindowInsets.Type.navigationBars())
        if (shown && !insets.isVisible(WindowInsets.Type.ime())) root.postDelayed(rehide, 2000)
    }

    @Suppress("DEPRECATION")
    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply {
                // With transient bars the first side-swipe only reveals them and the second counts as back; DEFAULT makes one swipe act immediately
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_DEFAULT
                hide(WindowInsets.Type.systemBars())
            }
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        /** How long the connection stays alive after switching to the background. */
        const val KEEP_MS = 5 * 60 * 1000L

        /** Delay before restoring orientation after IME hides, avoiding flicker during rotation. */
        const val KEYBOARD_CLOSE_DELAY_MS = 350L
    }
}
