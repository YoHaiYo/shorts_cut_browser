package com.shortcut.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.shortcut.browser.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var prefs: Prefs

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var lastBackPressedMs: Long = 0L
    private var lastToastMs: Long = 0L
    private var mobileUserAgent: String = ""
    private var blockedTotal: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        prefs = Prefs(this)

        setupWebView()
        setupToolbarAndControls()
        setupBackNavigation()
        updateShieldUi()

        if (savedInstanceState != null) {
            binding.webView.restoreState(savedInstanceState)
        } else {
            val initialUrl = intent?.dataString?.takeIf { it.startsWith("http") } ?: HOME_URL
            binding.webView.loadUrl(initialUrl)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val url = intent.dataString
        if (!url.isNullOrBlank() && url.startsWith("http")) {
            binding.webView.loadUrl(url)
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
        settings.databaseEnabled = true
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

        webView.addJavascriptInterface(ShortsJsBridge(), "ShortsBridge")
        webView.webViewClient = createWebViewClient()
        webView.webChromeClient = createWebChromeClient()
    }

    private fun applyUserAgent(settings: WebSettings) {
        settings.userAgentString = if (prefs.desktopMode) DESKTOP_USER_AGENT else mobileUserAgent
    }

    private fun createWebViewClient(): WebViewClient = object : WebViewClient() {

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
            updateUrlBar(url)
            updateNavButtons()
            if (ShortsBlocker.isYouTubeHost(url)) {
                injectShortsBlocker(view)
            }
        }

        override fun onPageCommitVisible(view: WebView, url: String?) {
            super.onPageCommitVisible(view, url)
            if (ShortsBlocker.isYouTubeHost(url)) {
                injectShortsBlocker(view)
            }
        }

        override fun onPageFinished(view: WebView, url: String?) {
            super.onPageFinished(view, url)
            updateUrlBar(url)
            updateNavButtons()
            if (ShortsBlocker.isYouTubeHost(url)) {
                injectShortsBlocker(view)
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            super.doUpdateVisitedHistory(view, url, isReload)
            updateUrlBar(url)
            updateNavButtons()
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
                injectShortsBlocker(view)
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
            }
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            if (customView != null) {
                callback?.onCustomViewHidden()
                return
            }
            customView = view
            customViewCallback = callback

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

    private fun injectShortsBlocker(webView: WebView) {
        val script = ShortsBlocker.buildInjectionScript(
            enabled = prefs.shortsBlockEnabled,
            redirectToWatch = prefs.redirectShortsToWatch
        )
        webView.evaluateJavascript(script, null)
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
                injectShortsBlocker(binding.webView)
            }
            val msg = if (prefs.shortsBlockEnabled) "쇼츠 차단이 켜졌습니다" else "쇼츠 차단이 꺼졌습니다"
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        binding.btnSettings.setOnClickListener {
            showSettingsDialog()
        }

        binding.btnBack.setOnClickListener {
            if (binding.webView.canGoBack()) binding.webView.goBack()
        }

        binding.btnForward.setOnClickListener {
            if (binding.webView.canGoForward()) binding.webView.goForward()
        }

        binding.btnReload.setOnClickListener {
            binding.webView.reload()
        }

        binding.btnHome.setOnClickListener {
            binding.webView.loadUrl(HOME_URL)
        }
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

    private fun showSettingsDialog() {
        val shortsModeLabel = if (prefs.redirectShortsToWatch) {
            "쇼츠 링크 처리: 일반 영상으로 변환 (탭하여 변경)"
        } else {
            "쇼츠 링크 처리: 완전 차단 (탭하여 변경)"
        }
        val desktopLabel = if (prefs.desktopMode) {
            "PC(데스크톱) 모드: ON"
        } else {
            "PC(데스크톱) 모드: OFF"
        }

        val items = arrayOf(
            if (prefs.shortsBlockEnabled) "쇼츠 차단: ON (탭하여 끄기)" else "쇼츠 차단: OFF (탭하여 켜기)",
            shortsModeLabel,
            desktopLabel,
            "유튜브 캐시 삭제 (로그인 유지)",
            "쿠키 포함 전체 데이터 초기화"
        )

        AlertDialog.Builder(this)
            .setTitle(R.string.settings_title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        prefs.shortsBlockEnabled = !prefs.shortsBlockEnabled
                        updateShieldUi()
                        if (ShortsBlocker.isYouTubeHost(binding.webView.url)) {
                            injectShortsBlocker(binding.webView)
                        }
                    }
                    1 -> {
                        prefs.redirectShortsToWatch = !prefs.redirectShortsToWatch
                        if (ShortsBlocker.isYouTubeHost(binding.webView.url)) {
                            injectShortsBlocker(binding.webView)
                        }
                        val modeMsg = if (prefs.redirectShortsToWatch) {
                            "쇼츠 링크를 일반 영상 플레이어로 변환합니다"
                        } else {
                            "쇼츠 링크를 완전 차단합니다"
                        }
                        Toast.makeText(this, modeMsg, Toast.LENGTH_SHORT).show()
                    }
                    2 -> {
                        prefs.desktopMode = !prefs.desktopMode
                        applyUserAgent(binding.webView.settings)
                        binding.webView.reload()
                    }
                    3 -> {
                        binding.webView.clearCache(true)
                        Toast.makeText(this, "캐시를 삭제했습니다", Toast.LENGTH_SHORT).show()
                        binding.webView.reload()
                    }
                    4 -> {
                        binding.webView.clearCache(true)
                        binding.webView.clearHistory()
                        CookieManager.getInstance().removeAllCookies(null)
                        CookieManager.getInstance().flush()
                        blockedTotal = 0
                        binding.tvBlockedCount.text = "차단 0"
                        Toast.makeText(this, "쿠키와 캐시를 모두 초기화했습니다", Toast.LENGTH_SHORT).show()
                        binding.webView.loadUrl(HOME_URL)
                    }
                }
            }
            .setNegativeButton("닫기", null)
            .show()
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

    private fun updateNavButtons() {
        binding.btnBack.alpha = if (binding.webView.canGoBack()) 1.0f else 0.35f
        binding.btnForward.alpha = if (binding.webView.canGoForward()) 1.0f else 0.35f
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
