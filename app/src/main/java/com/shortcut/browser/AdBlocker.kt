package com.shortcut.browser

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

object AdBlocker {

    private val BLOCKED_HOSTS = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "adservice.google.co.kr",
        "ads.youtube.com",
        "google-analytics.com",
        "googletagmanager.com"
    )

    private val BLOCKED_YOUTUBE_PATH_PREFIXES = listOf(
        "/pagead/",
        "/api/stats/ads",
        "/get_midroll_info",
        "/ptracking"
    )

    fun shouldBlockRequest(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false

        for (blockedHost in BLOCKED_HOSTS) {
            if (host == blockedHost || host.endsWith(".$blockedHost")) {
                return true
            }
        }

        if (ShortsBlocker.isYouTubeHost(url)) {
            val path = uri.path ?: ""
            for (prefix in BLOCKED_YOUTUBE_PATH_PREFIXES) {
                if (path.startsWith(prefix)) return true
            }
            if (url.contains("&adformat=") || url.contains("?adformat=")) {
                return true
            }
        }

        return false
    }

    fun emptyResponse(): WebResourceResponse {
        return WebResourceResponse(
            "text/plain",
            "UTF-8",
            204,
            "No Content",
            mapOf("Cache-Control" to "no-store"),
            ByteArrayInputStream(ByteArray(0))
        )
    }

    /**
     * Injected at document_start (before YouTube scripts run) via WebViewCompat.addDocumentStartJavaScript.
     * Uses Brave-style JSON pruning on ytInitialPlayerResponse, JSON.parse, and fetch Response.json.
     */
    fun buildDocumentStartScript(): String = """
        (function() {
            if (window.__scDocStartInstalled) return;
            window.__scDocStartInstalled = true;

            const AD_KEYS = ['adPlacements', 'playerAds', 'adSlots', 'adBreakHeartbeatParams'];

            function isAdBlockOn() {
                return window.__scAdBlockEnabled !== false;
            }

            function pruneObj(obj) {
                if (!obj || typeof obj !== 'object') return obj;
                if (Array.isArray(obj)) return obj;
                let touched = false;
                for (let i = 0; i < AD_KEYS.length; i++) {
                    const k = AD_KEYS[i];
                    if (k in obj) {
                        delete obj[k];
                        touched = true;
                    }
                }
                if (obj.playerResponse && typeof obj.playerResponse === 'object') {
                    pruneObj(obj.playerResponse);
                }
                if (touched && obj.playabilityStatus && obj.playabilityStatus.status === 'ERROR') {
                    // keep untouched if error
                }
                return obj;
            }

            // 1. Trap initial HTML ytInitialPlayerResponse assignment
            let _ytInitPlayer = undefined;
            try {
                Object.defineProperty(window, 'ytInitialPlayerResponse', {
                    configurable: true,
                    get: function() { return _ytInitPlayer; },
                    set: function(val) {
                        _ytInitPlayer = isAdBlockOn() ? pruneObj(val) : val;
                    }
                });
            } catch (e) {}

            // 2. Hook JSON.parse for YouTube player/browse payloads
            const origJsonParse = JSON.parse;
            JSON.parse = function(text, reviver) {
                const parsed = origJsonParse.call(this, text, reviver);
                if (isAdBlockOn() && parsed && typeof parsed === 'object') {
                    if ('adPlacements' in parsed || 'playerAds' in parsed || 'adSlots' in parsed || 'playerResponse' in parsed) {
                        pruneObj(parsed);
                    }
                }
                return parsed;
            };

            // 3. Hook Response.prototype.json for fetch('/youtubei/v1/player')
            if (window.Response && Response.prototype && Response.prototype.json) {
                const origRespJson = Response.prototype.json;
                Response.prototype.json = function() {
                    const p = origRespJson.apply(this, arguments);
                    return p.then(data => {
                        if (isAdBlockOn() && data && typeof data === 'object') {
                            pruneObj(data);
                        }
                        return data;
                    });
                };
            }
        })();
    """.trimIndent()

    /**
     * Injected into YouTube pages to:
     * 1) Always hide "Open App / 앱 열기" buttons and app install banners.
     * 2) When adBlockEnabled=true, hide feed/banner ads and auto-mute/skip any fallback video ads.
     */
    fun buildDomScript(adBlockEnabled: Boolean): String {
        val openAppCss = OPEN_APP_HIDE_CSS
            .replace("\\", "\\\\")
            .replace("`", "\\`")
            .replace("$", "\\$")
        val adCss = AD_HIDE_CSS
            .replace("\\", "\\\\")
            .replace("`", "\\`")
            .replace("$", "\\$")

        return """
            (function() {
                window.__scAdBlockEnabled = $adBlockEnabled;

                const OPEN_APP_STYLE_ID = 'shortcut-open-app-hide-style';
                const AD_STYLE_ID = 'shortcut-ad-hide-style';

                function setStyle(id, cssText, active) {
                    let el = document.getElementById(id);
                    if (active) {
                        if (!el) {
                            el = document.createElement('style');
                            el.id = id;
                            el.textContent = cssText;
                            (document.head || document.documentElement).appendChild(el);
                        }
                    } else if (el) {
                        el.remove();
                    }
                }

                // Always hide "Open App / 앱 열기" prompts inside YouTube
                setStyle(OPEN_APP_STYLE_ID, `$openAppCss`, true);
                setStyle(AD_STYLE_ID, `$adCss`, $adBlockEnabled);

                const OPEN_APP_LABELS = [
                    '앱 열기', '앱열기', '앱에서 열기', 'youtube 앱 열기', '앱 받기', '앱 다운로드',
                    'open app', 'open in app', 'get the app', 'use app'
                ];

                function hideOpenAppElements() {
                    document.querySelectorAll(
                        'a, button, ytm-button-renderer, yt-button-view-model, ytm-promoted-app-install-renderer, ytm-mealbar-promo-renderer'
                    ).forEach(el => {
                        if (el.dataset.scOpenAppHidden === '1') return;
                        const text = (el.textContent || '').trim().toLowerCase();
                        const aria = (el.getAttribute && (el.getAttribute('aria-label') || '')).trim().toLowerCase();
                        const href = (el.getAttribute && (el.getAttribute('href') || '')).toLowerCase();

                        const isOpenAppText = OPEN_APP_LABELS.some(lbl => text === lbl || aria === lbl);
                        const isOpenAppIntent = href.startsWith('intent://') || href.includes('redirect_app_store') || href.includes('applink');

                        if (isOpenAppText || isOpenAppIntent) {
                            const container = el.closest('ytm-button-renderer, yt-button-view-model, ytm-mobile-topbar-renderer .mobile-topbar-header-endpoint') || el;
                            container.dataset.scOpenAppHidden = '1';
                            container.style.setProperty('display', 'none', 'important');
                        }
                    });
                }

                function handleFallbackVideoAd() {
                    if (!window.__scAdBlockEnabled) return;
                    const player = document.querySelector('.html5-video-player');
                    if (!player) return;

                    const isAd = player.classList.contains('ad-showing') || player.classList.contains('ad-interrupting');
                    const video = player.querySelector('video');

                    if (isAd) {
                        if (video) {
                            if (!window.__scAdWasMutedRecorded) {
                                window.__scAdPrevMuted = video.muted;
                                window.__scAdWasMutedRecorded = true;
                            }
                            video.muted = true;
                            if (isFinite(video.duration) && video.duration > 0 && video.currentTime < video.duration - 0.15) {
                                try { video.currentTime = video.duration - 0.05; } catch (e) {}
                            }
                        }
                        const skipBtn = document.querySelector(
                            '.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, button[class*="skip-button"]'
                        );
                        if (skipBtn) {
                            try { skipBtn.click(); } catch (e) {}
                        }
                    } else if (window.__scAdWasMutedRecorded) {
                        if (video) {
                            video.muted = !!window.__scAdPrevMuted;
                        }
                        window.__scAdWasMutedRecorded = false;
                    }
                }

                if (!window.__scAdGuardian) {
                    window.__scAdGuardian = {
                        rafPending: false,
                        lastPtrBlocked: null,
                        isOverlayOrCommentsOpen: function() {
                            // 1. Check expanded YouTube engagement panels (comments, description, live chat)
                            const expandedPanel = document.querySelector(
                                'ytm-engagement-panel-section-list-renderer[visibility="ENGAGEMENT_PANEL_VISIBILITY_EXPANDED"], ' +
                                'ytm-engagement-panel[visibility="ENGAGEMENT_PANEL_VISIBILITY_EXPANDED"], ' +
                                'ytm-bottom-sheet-renderer, ' +
                                'dialog[open], ' +
                                '[role="dialog"]:not([aria-hidden="true"])'
                            );
                            if (expandedPanel && expandedPanel.offsetHeight > 0) return true;

                            // 2. Check body/html scroll lock (mobile YouTube locks body scroll when comments/modals open)
                            const bodyStyle = document.body ? getComputedStyle(document.body) : null;
                            const htmlStyle = document.documentElement ? getComputedStyle(document.documentElement) : null;
                            if (bodyStyle && (bodyStyle.overflow === 'hidden' || bodyStyle.overflowY === 'hidden' || bodyStyle.position === 'fixed')) {
                                return true;
                            }
                            if (htmlStyle && (htmlStyle.overflow === 'hidden' || htmlStyle.overflowY === 'hidden')) {
                                return true;
                            }
                            return false;
                        },
                        updatePullRefreshState: function(forceBlocked) {
                            const blocked = !!forceBlocked || this.isOverlayOrCommentsOpen() || window.scrollY > 2;
                            if (blocked !== this.lastPtrBlocked) {
                                this.lastPtrBlocked = blocked;
                                if (window.ShortsBridge && window.ShortsBridge.setPullRefreshBlocked) {
                                    window.ShortsBridge.setPullRefreshBlocked(blocked);
                                }
                            }
                        },
                        schedule: function() {
                            if (this.rafPending) return;
                            this.rafPending = true;
                            requestAnimationFrame(() => {
                                this.rafPending = false;
                                hideOpenAppElements();
                                handleFallbackVideoAd();
                                this.updatePullRefreshState(false);
                            });
                        }
                    };

                    // Touchstart capture: detect touches inside comments / nested scroll containers immediately
                    document.addEventListener('touchstart', function(e) {
                        let blocked = window.__scAdGuardian.isOverlayOrCommentsOpen() || window.scrollY > 2;
                        if (!blocked && e.target && e.target.closest) {
                            if (e.target.closest('ytm-engagement-panel-section-list-renderer, ytm-comment-thread-renderer, ytm-comment-section-renderer, [role="dialog"]')) {
                                blocked = true;
                            }
                        }
                        if (!blocked) {
                            let node = e.target;
                            while (node && node !== document.body && node !== document.documentElement) {
                                if (node.scrollTop > 0) {
                                    blocked = true;
                                    break;
                                }
                                node = node.parentElement;
                            }
                        }
                        window.__scAdGuardian.updatePullRefreshState(blocked);
                    }, { capture: true, passive: true });

                    window.addEventListener('scroll', () => {
                        window.__scAdGuardian.updatePullRefreshState(false);
                    }, { passive: true });

                    const obs = new MutationObserver(() => window.__scAdGuardian.schedule());
                    const root = document.documentElement || document.body;
                    if (root) {
                        obs.observe(root, { childList: true, subtree: true, attributes: true, attributeFilter: ['class', 'visibility', 'style'] });
                    }
                    setInterval(() => {
                        handleFallbackVideoAd();
                        window.__scAdGuardian.updatePullRefreshState(false);
                    }, 600);
                }

                hideOpenAppElements();
                handleFallbackVideoAd();
                window.__scAdGuardian.updatePullRefreshState(false);
            })();
        """.trimIndent()
    }

    private const val OPEN_APP_HIDE_CSS = """
        ytm-promoted-app-install-renderer,
        ytm-mealbar-promo-renderer,
        ytm-upsell-dialog-renderer,
        ytm-open-app-button,
        .open-app-button,
        .mobile-topbar-header-endpoint[href*="intent://"],
        a[href^="intent://"],
        button[aria-label="앱 열기"],
        button[aria-label="Open App"],
        a[aria-label="앱 열기"],
        a[aria-label="Open App"] {
            display: none !important;
        }
    """

    private const val AD_HIDE_CSS = """
        ytm-promoted-sparkles-web-renderer,
        ytm-promoted-sparkles-text-search-renderer,
        ytm-promoted-video-renderer,
        ytm-companion-ad-renderer,
        ytm-statement-banner-renderer,
        ytm-brand-video-shelf-renderer,
        ytm-in-feed-ad-layout-renderer,
        ad-slot-renderer,
        ytd-ad-slot-renderer,
        ytd-in-feed-ad-layout-renderer,
        ytd-promoted-sparkles-web-renderer,
        ytd-display-ad-renderer,
        ytd-companion-slot-renderer,
        .ytp-ad-overlay-container,
        .ytp-ad-message-container,
        .ytp-ad-module .ytp-ad-overlay-slot,
        tp-yt-paper-dialog:has(ytd-enforcement-message-view-model) {
            display: none !important;
        }
    """
}
