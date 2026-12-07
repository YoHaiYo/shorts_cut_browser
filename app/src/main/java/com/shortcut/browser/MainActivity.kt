package com.shortcut.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.shortcut.browser.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: Prefs
    private lateinit var archiveStore: ArchiveStore

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var lastBackPressedMs: Long = 0L
    private var lastToastMs: Long = 0L
    private var mobileUserAgent: String = ""
    private var blockedTotal: Int = 0
    private var isPullRefreshBlockedByPage: Boolean = false

    // Three-finger swipe gesture state for hiding/showing browser UI
    private var threeFingerTracking = false
    private var threeFingerTriggered = false
    private var threeFingerStartY = 0f
    private var threeFingerThresholdPx = 0f

    private val archiveListLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val url = result.data?.getStringExtra(ArchiveListActivity.EXTRA_SELECTED_URL)
            if (!url.isNullOrBlank()) {
                binding.webView.loadUrl(url)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = Prefs(this)
        AppCompatDelegate.setDefaultNightMode(
            if (prefs.darkMode) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        archiveStore = ArchiveStore(this)
        threeFingerThresholdPx = 56f * resources.displayMetrics.density

        setupSafeAreaInsets()
        setupWebView()
        setupSwipeRefresh()
        setupToolbarAndControls()
        setupBackNavigation()
        updateShieldUi()
        applyUiVisibility(prefs.uiHidden)

        if (savedInstanceState == null && prefs.uiHidden) {
            Toast.makeText(
                this,
                "UI 숨김 모드 · 세 손가락으로 아래로 쓸어내리면 표시됩니다",
                Toast.LENGTH_LONG
            ).show()
        }

        if (savedInstanceState != null) {
            binding.webView.restoreState(savedInstanceState)
        } else {
            val initialUrl = intent?.dataString?.takeIf { it.startsWith("http") } ?: HOME_URL
            binding.webView.loadUrl(initialUrl)
        }
    }

    private fun setupSafeAreaInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.browserContainer) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            insets
        }
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.isAppearanceLightStatusBars = !prefs.darkMode
        controller.isAppearanceLightNavigationBars = !prefs.darkMode
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val url = intent.dataString
        if (!url.isNullOrBlank() && url.startsWith("http")) {
            binding.webView.loadUrl(url)
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (customView == null) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (ev.pointerCount == 3) {
                        threeFingerTracking = true
                        threeFingerTriggered = false
                        threeFingerStartY = averagePointerY(ev)
                    } else if (ev.pointerCount > 3) {
                        threeFingerTracking = false
                    }
                }

                MotionEvent.ACTION_MOVE -> {
                    if (threeFingerTracking && !threeFingerTriggered && ev.pointerCount == 3) {
                        val deltaY = averagePointerY(ev) - threeFingerStartY
                        if (deltaY < -threeFingerThresholdPx) {
                            threeFingerTriggered = true
                            cancelWebViewTouch(ev)
                            if (!prefs.uiHidden) {
                                setUiHidden(true, showToast = true)
                            }
                            return true
                        } else if (deltaY > threeFingerThresholdPx) {
                            threeFingerTriggered = true
                            cancelWebViewTouch(ev)
                            if (prefs.uiHidden) {
                                setUiHidden(false, showToast = true)
                            }
                            return true
                        }
                    }
                    if (threeFingerTriggered) {
                        return true
                    }
                }

                MotionEvent.ACTION_POINTER_UP -> {
                    if (ev.pointerCount <= 3) {
                        threeFingerTracking = false
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasTriggered = threeFingerTriggered
                    threeFingerTracking = false
                    threeFingerTriggered = false
                    if (wasTriggered) {
                        return true
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun averagePointerY(ev: MotionEvent): Float {
        var sum = 0f
        val count = ev.pointerCount
        for (i in 0 until count) {
            sum += ev.getY(i)
        }
        return if (count > 0) sum / count else 0f
    }

    private fun cancelWebViewTouch(sourceEvent: MotionEvent) {
        val cancelEvent = MotionEvent.obtain(sourceEvent)
        cancelEvent.action = MotionEvent.ACTION_CANCEL
        super.dispatchTouchEvent(cancelEvent)
        cancelEvent.recycle()
    }

    private fun setUiHidden(hidden: Boolean, showToast: Boolean) {
        prefs.uiHidden = hidden
        applyUiVisibility(hidden)
        if (showToast) {
            val msg = if (hidden) {
                "UI 숨김 · 세 손가락으로 아래로 쓸어내리면 다시 표시됩니다"
            } else {
                "UI 표시됨 · 세 손가락으로 위로 쓸어올리면 숨김"
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyUiVisibility(hidden: Boolean) {
        val vis = if (hidden) View.GONE else View.VISIBLE
        binding.topBar.visibility = vis
        binding.bottomBar.visibility = vis
        binding.bottomDivider.visibility = vis
        if (hidden) {
            binding.etUrl.clearFocus()
            hideKeyboard(binding.etUrl)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val webView = binding.webView
        val settings = webView.settings

        // Strip "; wv" so Google / YouTube login works without disallowed_useragent error
        mobileUserAgent = settings.userAgentString.replace("; wv", "")
        applyUserAgent(settings)

        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.javaScriptCanOpenWindowsAutomatically = false

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        // Brave-style document_start JSON pruning before YouTube scripts execute
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(
                webView,
                AdBlocker.buildDocumentStartScript(),
                setOf("https://m.youtube.com", "https://www.youtube.com", "https://youtube.com")
            )
        }

        webView.addJavascriptInterface(ShortsJsBridge(), "ShortsBridge")
        webView.webViewClient = createWebViewClient()
        webView.webChromeClient = createWebChromeClient()
    }

    private fun setupSwipeRefresh() {
        binding.swipeRefresh.setProgressBackgroundColorSchemeColor(
            ContextCompat.getColor(this, R.color.bg_surface)
        )
        binding.swipeRefresh.setColorSchemeColors(
            ContextCompat.getColor(this, R.color.accent_red),
            ContextCompat.getColor(this, R.color.accent_green)
        )
        binding.swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            binding.webView.scrollY > 0 ||
                isPullRefreshBlockedByPage ||
                threeFingerTracking ||
                customView != null
        }
        binding.swipeRefresh.setOnRefreshListener {
            binding.webView.reload()
        }
    }

    private fun applyUserAgent(settings: WebSettings) {
        settings.userAgentString = if (prefs.desktopMode) DESKTOP_USER_AGENT else mobileUserAgent
    }

    private fun createWebViewClient(): WebViewClient = object : WebViewClient() {

        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?
        ): WebResourceResponse? {
            if (prefs.adBlockEnabled) {
                val url = request?.url?.toString()
                if (AdBlocker.shouldBlockRequest(url)) {
                    return AdBlocker.emptyResponse()
                }
            }
            return super.shouldInterceptRequest(view, request)
        }

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean {
            val url = request.url.toString()

            // Prevent escaping to native YouTube app via intent://
            if (url.startsWith("intent://")) {
                val handledUrl = extractYouTubeFallbackFromIntent(url)
                if (handledUrl != null) {
                    handleNavigationUrl(view, handledUrl)
                    return true
                }
                return tryOpenExternalIntent(url)
            }

            if (url.startsWith("http://") || url.startsWith("https://")) {
                return handleNavigationUrl(view, url)
            }

            return tryOpenExternalIntent(url)
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            super.onPageStarted(view, url, favicon)
            isPullRefreshBlockedByPage = false
            binding.swipeRefresh.isEnabled = (customView == null)
            updateUrlBar(url)
            if (ShortsBlocker.isYouTubeHost(url)) {
                injectYouTubeScripts(view)
            }
        }

        override fun onPageCommitVisible(view: WebView, url: String?) {
            super.onPageCommitVisible(view, url)
            if (ShortsBlocker.isYouTubeHost(url)) {
                injectYouTubeScripts(view)
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            super.onPageFinished(view, url)
            binding.swipeRefresh.isRefreshing = false
            updateUrlBar(url)
            if (url != null) {
                archiveStore.recordWatchHistory(url, view.title)
            }
            if (ShortsBlocker.isYouTubeHost(url)) {
                injectYouTubeScripts(view)
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            updateUrlBar(url)
            if (url != null) {
                archiveStore.recordWatchHistory(url, view.title)
            }
            if (ShortsBlocker.isYouTubeHost(url)) {
                if (prefs.shortsBlockEnabled && ShortsBlocker.isShortsUrl(url)) {
                    if (prefs.redirectShortsToWatch) {
                        showThrottledToast(getString(R.string.shorts_redirected_toast))
                        view.loadUrl(ShortsBlocker.toWatchUrl(url!!))
                    } else {
                        showThrottledToast(getString(R.string.shorts_blocked_toast))
                        view.loadUrl(HOME_URL)
                    }
                    return
                }
                injectYouTubeScripts(view)
            }
        }
    }

    private fun handleNavigationUrl(view: WebView, url: String): Boolean {
        if (prefs.shortsBlockEnabled && ShortsBlocker.isShortsUrl(url)) {
            if (prefs.redirectShortsToWatch) {
                showThrottledToast(getString(R.string.shorts_redirected_toast))
                view.loadUrl(ShortsBlocker.toWatchUrl(url))
            } else {
                showThrottledToast(getString(R.string.shorts_blocked_toast))
            }
            return true
        }
        return false
    }

    private fun extractYouTubeFallbackFromIntent(intentUrl: String): String? {
        return runCatching {
            val intent = Intent.parseUri(intentUrl, Intent.URI_INTENT_SCHEME)
            val fallback = intent.getStringExtra("browser_fallback_url")
            if (!fallback.isNullOrBlank() && ShortsBlocker.isYouTubeHost(fallback)) {
                return fallback
            }
            val pkg = intent.`package`
            if (pkg == "com.google.android.youtube") {
                val dataUri = intent.dataString
                if (!dataUri.isNullOrBlank() && dataUri.startsWith("http")) {
                    return dataUri
                }
                return HOME_URL
            }
            null
        }.getOrNull()
    }

    private fun tryOpenExternalIntent(url: String): Boolean {
        return runCatching {
            val intent = if (url.startsWith("intent://")) {
                Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(url))
            }
            startActivity(intent)
            true
        }.getOrDefault(true)
    }

    private fun createWebChromeClient(): WebChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView?, newProgress: Int) {
            if (newProgress in 1..99) {
                binding.progressBar.visibility = View.VISIBLE
                binding.progressBar.progress = newProgress
            } else {
                binding.progressBar.visibility = View.GONE
                binding.swipeRefresh.isRefreshing = false
            }
        }

        override fun onReceivedTitle(view: WebView?, title: String?) {
            super.onReceivedTitle(view, title)
            val currentUrl = view?.url
            if (!currentUrl.isNullOrBlank() && !title.isNullOrBlank()) {
                archiveStore.updateHistoryTitle(currentUrl, title)
            }
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (customView != null) {
                callback?.onCustomViewHidden()
                return
            }
            customView = view
            customViewCallback = callback
            binding.swipeRefresh.isEnabled = false

            binding.browserContainer.visibility = View.GONE
            binding.fullscreenContainer.visibility = View.VISIBLE
            binding.fullscreenContainer.addView(view)

            setImmersiveFullscreen(true)
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }

        override fun onHideCustomView() {
            exitFullscreen()
        }
    }

    private fun exitFullscreen() {
        val view = customView ?: return
        binding.fullscreenContainer.removeView(view)
        binding.fullscreenContainer.visibility = View.GONE
        binding.browserContainer.visibility = View.VISIBLE

        customViewCallback?.onCustomViewHidden()
        customView = null
        customViewCallback = null
        binding.swipeRefresh.isEnabled = !isPullRefreshBlockedByPage

        setImmersiveFullscreen(false)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private fun setImmersiveFullscreen(fullscreen: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun injectYouTubeScripts(webView: WebView) {
        val shortsScript = ShortsBlocker.buildInjectionScript(
            enabled = prefs.shortsBlockEnabled,
            redirectToWatch = prefs.redirectShortsToWatch
        )
        val adAndOpenAppScript = AdBlocker.buildDomScript(
            adBlockEnabled = prefs.adBlockEnabled
        )
        webView.evaluateJavascript(shortsScript, null)
        webView.evaluateJavascript(adAndOpenAppScript, null)
    }

    private fun setupToolbarAndControls() {
        binding.etUrl.setOnEditorActionListener { v, actionId, event ->
            val isGo = actionId == EditorInfo.IME_ACTION_GO ||
                actionId == EditorInfo.IME_ACTION_DONE ||
                (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (isGo) {
                navigateFromInput(v.text.toString())
                v.clearFocus()
                hideKeyboard(v)
                true
            } else {
                false
            }
        }

        binding.tvShieldToggle.setOnClickListener {
            prefs.shortsBlockEnabled = !prefs.shortsBlockEnabled
            updateShieldUi()
            if (ShortsBlocker.isYouTubeHost(binding.webView.url)) {
                injectYouTubeScripts(binding.webView)
            }
            val msg = if (prefs.shortsBlockEnabled) "쇼츠 차단이 켜졌습니다" else "쇼츠 차단이 꺼졌습니다"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        binding.btnSettings.setOnClickListener {
            showSettingsSheet()
        }

        // Bottom bar: 차단 N | 북마크1 | 북마크2 | 아카이브
        binding.btnBookmark1.setOnClickListener {
            saveCurrentPageToBookmark(1)
        }

        binding.btnBookmark2.setOnClickListener {
            saveCurrentPageToBookmark(2)
        }

        binding.btnArchive.setOnClickListener {
            showArchiveSheet()
        }
    }

    private fun saveCurrentPageToBookmark(slot: Int) {
        val url = binding.webView.url
        if (url.isNullOrBlank()) {
            Toast.makeText(this, "저장할 페이지가 없습니다", Toast.LENGTH_SHORT).show()
            return
        }
        val title = binding.webView.title
        val isNew = archiveStore.saveBookmark(slot, url, title)
        val msg = if (isNew) {
            "북마크$slot 에 저장되었습니다"
        } else {
            "북마크$slot 맨 위로 갱신되었습니다"
        }
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun navigateFromInput(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return

        val url = when {
            trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://m.youtube.com/results?search_query=${Uri.encode(trimmed)}"
        }

        if (prefs.shortsBlockEnabled && ShortsBlocker.isShortsUrl(url)) {
            if (prefs.redirectShortsToWatch) {
                showThrottledToast(getString(R.string.shorts_redirected_toast))
                binding.webView.loadUrl(ShortsBlocker.toWatchUrl(url))
            } else {
                showThrottledToast(getString(R.string.shorts_blocked_toast))
            }
            return
        }
        binding.webView.loadUrl(url)
    }

    private fun showSettingsSheet() {
        val dialog = BottomSheetDialog(this)
        val sheetView = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null)
        dialog.setContentView(sheetView)
        styleBottomSheetTransparent(dialog)

        val btnThemeDark = sheetView.findViewById<TextView>(R.id.btnThemeDark)
        val btnThemeLight = sheetView.findViewById<TextView>(R.id.btnThemeLight)
        val switchShorts = sheetView.findViewById<SwitchCompat>(R.id.switchShortsBlock)
        val switchRedirect = sheetView.findViewById<SwitchCompat>(R.id.switchRedirectWatch)
        val switchAdBlock = sheetView.findViewById<SwitchCompat>(R.id.switchAdBlock)
        val switchDesktop = sheetView.findViewById<SwitchCompat>(R.id.switchDesktopMode)
        val cardHideUi = sheetView.findViewById<View>(R.id.cardHideUi)
        val btnHome = sheetView.findViewById<View>(R.id.btnSettingsHome)
        val btnClearCache = sheetView.findViewById<View>(R.id.btnClearCache)
        val btnResetAll = sheetView.findViewById<View>(R.id.btnResetAll)

        fun styleThemeButtons(isDark: Boolean) {
            if (isDark) {
                btnThemeDark.setBackgroundResource(R.drawable.bg_shield_on)
                btnThemeDark.setTextColor(ContextCompat.getColor(this, R.color.accent_green))
                btnThemeLight.setBackgroundResource(R.drawable.bg_shield_off)
                btnThemeLight.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            } else {
                btnThemeLight.setBackgroundResource(R.drawable.bg_shield_on)
                btnThemeLight.setTextColor(ContextCompat.getColor(this, R.color.accent_green))
                btnThemeDark.setBackgroundResource(R.drawable.bg_shield_off)
                btnThemeDark.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            }
        }
        styleThemeButtons(prefs.darkMode)

        btnThemeDark.setOnClickListener {
            if (!prefs.darkMode) {
                prefs.darkMode = true
                dialog.dismiss()
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
                recreate()
            }
        }

        btnThemeLight.setOnClickListener {
            if (prefs.darkMode) {
                prefs.darkMode = false
                dialog.dismiss()
                AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
                recreate()
            }
        }

        switchShorts.isChecked = prefs.shortsBlockEnabled
        switchRedirect.isChecked = prefs.redirectShortsToWatch
        switchAdBlock.isChecked = prefs.adBlockEnabled
        switchDesktop.isChecked = prefs.desktopMode

        switchShorts.setOnCheckedChangeListener { _, isChecked ->
            prefs.shortsBlockEnabled = isChecked
            updateShieldUi()
            if (ShortsBlocker.isYouTubeHost(binding.webView.url)) {
                injectYouTubeScripts(binding.webView)
            }
        }

        switchRedirect.setOnCheckedChangeListener { _, isChecked ->
            prefs.redirectShortsToWatch = isChecked
            if (ShortsBlocker.isYouTubeHost(binding.webView.url)) {
                injectYouTubeScripts(binding.webView)
            }
            val msg = if (isChecked) "쇼츠 링크를 일반 영상으로 변환합니다" else "쇼츠 링크를 완전 차단합니다"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        switchAdBlock.setOnCheckedChangeListener { _, isChecked ->
            prefs.adBlockEnabled = isChecked
            Toast.makeText(
                this,
                if (isChecked) "유튜브 광고 차단을 켰습니다" else "유튜브 광고 차단을 껐습니다",
                Toast.LENGTH_SHORT
            ).show()
            binding.webView.reload()
        }

        switchDesktop.setOnCheckedChangeListener { _, isChecked ->
            prefs.desktopMode = isChecked
            applyUserAgent(binding.webView.settings)
            binding.webView.reload()
        }

        cardHideUi.setOnClickListener {
            dialog.dismiss()
            setUiHidden(true, showToast = true)
        }

        btnHome.setOnClickListener {
            dialog.dismiss()
            binding.webView.loadUrl(HOME_URL)
        }

        btnClearCache.setOnClickListener {
            binding.webView.clearCache(true)
            Toast.makeText(this, "캐시를 삭제했습니다", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
            binding.webView.reload()
        }

        btnResetAll.setOnClickListener {
            binding.webView.clearCache(true)
            binding.webView.clearHistory()
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            blockedTotal = 0
            binding.tvBlockedCount.text = "차단 0"
            Toast.makeText(this, "쿠키와 캐시를 모두 초기화했습니다", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
            binding.webView.loadUrl(HOME_URL)
        }

        dialog.show()
    }

    private fun showArchiveSheet() {
        val dialog = BottomSheetDialog(this)
        val sheetView = LayoutInflater.from(this).inflate(R.layout.dialog_archive, null)
        dialog.setContentView(sheetView)
        styleBottomSheetTransparent(dialog, expandFullHeight = true)

        val btnClose = sheetView.findViewById<ImageButton>(R.id.btnCloseArchive)

        val tvHistoryHeader = sheetView.findViewById<TextView>(R.id.tvHistoryHeader)
        val tvHistoryEmpty = sheetView.findViewById<TextView>(R.id.tvHistoryEmpty)
        val hsvHistory = sheetView.findViewById<View>(R.id.hsvHistory)
        val llHistory = sheetView.findViewById<LinearLayout>(R.id.llHistoryContainer)
        val btnHistoryViewAll = sheetView.findViewById<View>(R.id.btnHistoryViewAll)

        val tvBookmark1Header = sheetView.findViewById<TextView>(R.id.tvBookmark1Header)
        val tvBookmark1Empty = sheetView.findViewById<TextView>(R.id.tvBookmark1Empty)
        val hsvBookmark1 = sheetView.findViewById<View>(R.id.hsvBookmark1)
        val llBookmark1 = sheetView.findViewById<LinearLayout>(R.id.llBookmark1Container)
        val btnBookmark1ViewAll = sheetView.findViewById<View>(R.id.btnBookmark1ViewAll)

        val tvBookmark2Header = sheetView.findViewById<TextView>(R.id.tvBookmark2Header)
        val tvBookmark2Empty = sheetView.findViewById<TextView>(R.id.tvBookmark2Empty)
        val hsvBookmark2 = sheetView.findViewById<View>(R.id.hsvBookmark2)
        val llBookmark2 = sheetView.findViewById<LinearLayout>(R.id.llBookmark2Container)
        val btnBookmark2ViewAll = sheetView.findViewById<View>(R.id.btnBookmark2ViewAll)

        val inflater = LayoutInflater.from(this)

        fun openFullList(sectionType: String) {
            dialog.dismiss()
            val intent = Intent(this, ArchiveListActivity::class.java).apply {
                putExtra(ArchiveListActivity.EXTRA_SECTION_TYPE, sectionType)
            }
            archiveListLauncher.launch(intent)
        }

        fun renderHorizontalStrip(
            items: List<SavedItem>,
            headerView: TextView,
            headerLabel: String,
            emptyView: View,
            scrollView: View,
            container: LinearLayout,
            onDelete: (SavedItem) -> Unit
        ) {
            headerView.text = "$headerLabel (${items.size})"
            container.removeAllViews()
            if (items.isEmpty()) {
                emptyView.visibility = View.VISIBLE
                scrollView.visibility = View.GONE
            } else {
                emptyView.visibility = View.GONE
                scrollView.visibility = View.VISIBLE
                for (item in items) {
                    val card = inflater.inflate(R.layout.item_history_card, container, false)
                    val ivThumb = card.findViewById<ImageView>(R.id.ivThumb)
                    val tvTitle = card.findViewById<TextView>(R.id.tvTitle)
                    val btnDelete = card.findViewById<ImageButton>(R.id.btnDelete)

                    tvTitle.text = item.title
                    ThumbnailLoader.load(ivThumb, item.thumbnailUrl)

                    card.setOnClickListener {
                        dialog.dismiss()
                        binding.webView.loadUrl(item.url)
                    }
                    btnDelete.setOnClickListener { onDelete(item) }
                    container.addView(card)
                }
            }
        }

        fun renderArchive() {
            renderHorizontalStrip(
                items = archiveStore.getHistory(),
                headerView = tvHistoryHeader,
                headerLabel = "시청기록",
                emptyView = tvHistoryEmpty,
                scrollView = hsvHistory,
                container = llHistory,
                onDelete = { item ->
                    archiveStore.removeHistoryItem(item.url)
                    renderArchive()
                }
            )
            renderHorizontalStrip(
                items = archiveStore.getBookmark1(),
                headerView = tvBookmark1Header,
                headerLabel = "북마크 1",
                emptyView = tvBookmark1Empty,
                scrollView = hsvBookmark1,
                container = llBookmark1,
                onDelete = { item ->
                    archiveStore.removeBookmarkItem(1, item.url)
                    renderArchive()
                }
            )
            renderHorizontalStrip(
                items = archiveStore.getBookmark2(),
                headerView = tvBookmark2Header,
                headerLabel = "북마크 2",
                emptyView = tvBookmark2Empty,
                scrollView = hsvBookmark2,
                container = llBookmark2,
                onDelete = { item ->
                    archiveStore.removeBookmarkItem(2, item.url)
                    renderArchive()
                }
            )
        }

        btnClose.setOnClickListener { dialog.dismiss() }
        btnHistoryViewAll.setOnClickListener { openFullList(ArchiveListActivity.TYPE_HISTORY) }
        btnBookmark1ViewAll.setOnClickListener { openFullList(ArchiveListActivity.TYPE_BOOKMARK_1) }
        btnBookmark2ViewAll.setOnClickListener { openFullList(ArchiveListActivity.TYPE_BOOKMARK_2) }

        renderArchive()
        dialog.show()
    }

    private fun styleBottomSheetTransparent(
        dialog: BottomSheetDialog,
        expandFullHeight: Boolean = false
    ) {
        dialog.setOnShowListener {
            val bottomSheet =
                dialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet)
            if (bottomSheet != null) {
                bottomSheet.setBackgroundColor(Color.TRANSPARENT)
                if (expandFullHeight) {
                    val targetHeight = (resources.displayMetrics.heightPixels * 0.85f).toInt()
                    bottomSheet.layoutParams = bottomSheet.layoutParams.apply {
                        height = targetHeight
                    }
                    BottomSheetBehavior.from(bottomSheet).apply {
                        state = BottomSheetBehavior.STATE_EXPANDED
                        skipCollapsed = true
                    }
                }
            }
        }
    }

    private fun updateShieldUi() {
        if (prefs.shortsBlockEnabled) {
            binding.tvShieldToggle.text = getString(R.string.shorts_on)
            binding.tvShieldToggle.setTextColor(ContextCompat.getColor(this, R.color.accent_green))
            binding.tvShieldToggle.setBackgroundResource(R.drawable.bg_shield_on)
        } else {
            binding.tvShieldToggle.text = getString(R.string.shorts_off)
            binding.tvShieldToggle.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
            binding.tvShieldToggle.setBackgroundResource(R.drawable.bg_shield_off)
        }
    }

    private fun updateUrlBar(url: String?) {
        if (url != null && !binding.etUrl.hasFocus()) {
            binding.etUrl.setText(url)
        }
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    exitFullscreen()
                    return
                }
                if (binding.webView.canGoBack()) {
                    binding.webView.goBack()
                    return
                }
                val now = SystemClock.elapsedRealtime()
                if (now - lastBackPressedMs < 2000L) {
                    finish()
                } else {
                    lastBackPressedMs = now
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.press_back_again),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        })
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun showThrottledToast(message: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastToastMs > 1200L) {
            lastToastMs = now
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        }
    }

    private inner class ShortsJsBridge {
        @JavascriptInterface
        fun onShortsBlocked(url: String?) {
            runOnUiThread {
                blockedTotal++
                binding.tvBlockedCount.text = "차단 $blockedTotal"
                showThrottledToast(getString(R.string.shorts_blocked_toast))
            }
        }

        @JavascriptInterface
        fun onShortsRedirected(url: String?) {
            runOnUiThread {
                showThrottledToast(getString(R.string.shorts_redirected_toast))
            }
        }

        @JavascriptInterface
        fun onBlockedCountUpdated(pageBlockedCount: Int) {
            runOnUiThread {
                if (pageBlockedCount > blockedTotal) {
                    blockedTotal = pageBlockedCount
                }
                binding.tvBlockedCount.text = "차단 $blockedTotal"
            }
        }

        @JavascriptInterface
        fun setPullRefreshBlocked(blocked: Boolean) {
            runOnUiThread {
                isPullRefreshBlockedByPage = blocked
                binding.swipeRefresh.isEnabled = !blocked && customView == null
                if (blocked && binding.swipeRefresh.isRefreshing) {
                    binding.swipeRefresh.isRefreshing = false
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        binding.webView.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        if (customView != null) {
            exitFullscreen()
        }
        binding.webView.destroy()
        super.onDestroy()
    }

    companion object {
        private const val HOME_URL = "https://m.youtube.com/"
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
