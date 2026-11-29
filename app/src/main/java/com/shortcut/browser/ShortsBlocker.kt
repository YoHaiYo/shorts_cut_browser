package com.shortcut.browser

import android.net.Uri

object ShortsBlocker {

    private val SHORTS_PATH_REGEX = Regex("^/shorts/([A-Za-z0-9_-]{6,})")

    fun isYouTubeHost(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return false
        return host == "youtube.com" ||
            host.endsWith(".youtube.com") ||
            host == "youtu.be"
    }

    fun isShortsUrl(url: String?): Boolean {
        if (!isYouTubeHost(url)) return false
        val path = runCatching { Uri.parse(url).path }.getOrNull() ?: return false
        return path == "/shorts" || path.startsWith("/shorts/")
    }

    fun extractShortsVideoId(url: String?): String? {
        if (!isYouTubeHost(url)) return null
        val path = runCatching { Uri.parse(url).path }.getOrNull() ?: return null
        return SHORTS_PATH_REGEX.find(path)?.groupValues?.getOrNull(1)
    }

    fun toWatchUrl(url: String): String {
        val videoId = extractShortsVideoId(url) ?: return "https://m.youtube.com/"
        return "https://m.youtube.com/watch?v=$videoId"
    }

    fun buildInjectionScript(enabled: Boolean, redirectToWatch: Boolean): String {
        val css = SHORTS_HIDE_CSS
            .replace("\\", "\\\\")
            .replace("`", "\\`")
            .replace("$", "\\$")

        return """
            (function() {
                const ENABLED = $enabled;
                const REDIRECT_TO_WATCH = $redirectToWatch;
                const STYLE_ID = 'shortcut-shorts-blocker-style';
                const CSS_TEXT = `$css`;

                function ensureStyle(active) {
                    let style = document.getElementById(STYLE_ID);
                    if (active) {
                        if (!style) {
                            style = document.createElement('style');
                            style.id = STYLE_ID;
                            style.textContent = CSS_TEXT;
                            (document.head || document.documentElement).appendChild(style);
                        }
                    } else if (style) {
                        style.remove();
                    }
                }

                function extractShortsId(urlStr) {
                    try {
                        const u = new URL(urlStr, location.origin);
                        const m = u.pathname.match(/^\/shorts\/([A-Za-z0-9_-]{6,})/);
                        return m ? m[1] : null;
                    } catch (e) {
                        return null;
                    }
                }

                function isShortsPath(pathname) {
                    return pathname === '/shorts' || pathname.startsWith('/shorts/');
                }

                function hideElement(el) {
                    if (!el || el.dataset.scBlocked === '1') return false;
                    el.dataset.scBlocked = '1';
                    el.style.setProperty('display', 'none', 'important');
                    return true;
                }

                function restoreHiddenElements() {
                    document.querySelectorAll('[data-sc-blocked="1"]').forEach(el => {
                        el.style.removeProperty('display');
                        delete el.dataset.scBlocked;
                    });
                }

                function sweepDom() {
                    if (!window.__shortsCut || !window.__shortsCut.enabled) return;
                    let newlyHidden = 0;

                    // 1. Direct Shorts containers (mobile & desktop)
                    const directSelectors = [
                        'ytm-reel-shelf-renderer',
                        'ytd-reel-shelf-renderer',
                        'ytd-rich-shelf-renderer[is-shorts]',
                        'ytm-shorts-lockup-view-model',
                        'ytm-shorts-lockup-view-model-v2',
                        'ytm-reel-item-renderer',
                        'ytm-shorts',
                        'ytd-shorts',
                        'reel-video-renderer'
                    ];
                    document.querySelectorAll(directSelectors.join(',')).forEach(el => {
                        const section = el.closest('ytm-rich-section-renderer, ytm-item-section-renderer, grid-shelf-view-model');
                        if (section && !section.querySelector('a[href*="/watch?v="]')) {
                            if (hideElement(section)) newlyHidden++;
                        } else {
                            if (hideElement(el)) newlyHidden++;
                        }
                    });

                    // 2. Any card or shelf containing a /shorts/ link or SHORTS overlay badge
                    document.querySelectorAll('a[href*="/shorts/"], [overlay-style="SHORTS"], [data-style="SHORTS"]').forEach(node => {
                        const card = node.closest(
                            'ytm-video-with-context-renderer, ' +
                            'ytm-compact-video-renderer, ' +
                            'ytm-rich-item-renderer, ' +
                            'ytm-reel-item-renderer, ' +
                            'ytm-shorts-lockup-view-model, ' +
                            'ytm-shorts-lockup-view-model-v2, ' +
                            'ytd-video-renderer, ' +
                            'ytd-grid-video-renderer, ' +
                            'ytd-rich-item-renderer, ' +
                            'ytd-compact-video-renderer, ' +
                            'grid-shelf-view-model'
                        );
                        if (card) {
                            if (hideElement(card)) newlyHidden++;
                        }
                    });

                    // 3. Bottom navigation Shorts tab (mobile pivot bar)
                    document.querySelectorAll('ytm-pivot-bar-item-renderer').forEach(tab => {
                        const label = (tab.textContent || '').trim().toLowerCase();
                        const hasShortsIcon = !!tab.querySelector('.pivot-shorts, [aria-label="Shorts"], [aria-label="쇼츠"]');
                        if (hasShortsIcon || label === 'shorts' || label === '쇼츠') {
                            if (hideElement(tab)) newlyHidden++;
                        }
                    });

                    // 4. Desktop sidebar Shorts entry
                    document.querySelectorAll('ytd-guide-entry-renderer, ytd-mini-guide-entry-renderer').forEach(entry => {
                        const title = (entry.textContent || '').trim().toLowerCase();
                        if (title === 'shorts' || title === '쇼츠') {
                            if (hideElement(entry)) newlyHidden++;
                        }
                    });

                    // 5. Channel Shorts tab & Search/Home Shorts filter chips
                    document.querySelectorAll('yt-tab-shape, [role="tab"], ytm-chip-cloud-chip-renderer, yt-chip-cloud-chip-renderer').forEach(chip => {
                        const text = (chip.textContent || '').trim().toLowerCase();
                        if (text === 'shorts' || text === '쇼츠') {
                            if (hideElement(chip)) newlyHidden++;
                        }
                    });

                    if (newlyHidden > 0) {
                        window.__shortsCut.blockedCount += newlyHidden;
                        if (window.ShortsBridge && window.ShortsBridge.onBlockedCountUpdated) {
                            window.ShortsBridge.onBlockedCountUpdated(window.__shortsCut.blockedCount);
                        }
                    }
                }

                function handleCurrentShortsUrl() {
                    if (!window.__shortsCut || !window.__shortsCut.enabled) return;
                    if (!isShortsPath(location.pathname)) return;

                    // Pause and mute any playing shorts video immediately
                    document.querySelectorAll('video').forEach(v => {
                        try { v.pause(); v.muted = true; } catch (e) {}
                    });

                    const videoId = extractShortsId(location.href);
                    if (window.__shortsCut.redirectToWatch && videoId) {
                        if (window.ShortsBridge && window.ShortsBridge.onShortsRedirected) {
                            window.ShortsBridge.onShortsRedirected(location.href);
                        }
                        location.replace('/watch?v=' + videoId);
                    } else {
                        if (window.ShortsBridge && window.ShortsBridge.onShortsBlocked) {
                            window.ShortsBridge.onShortsBlocked(location.href);
                        }
                        location.replace('/');
                    }
                }

                if (!window.__shortsCut) {
                    window.__shortsCut = {
                        enabled: ENABLED,
                        redirectToWatch: REDIRECT_TO_WATCH,
                        blockedCount: 0,
                        rafPending: false,
                        scheduleSweep: function() {
                            if (this.rafPending) return;
                            this.rafPending = true;
                            requestAnimationFrame(() => {
                                this.rafPending = false;
                                sweepDom();
                            });
                        }
                    };

                    // Intercept clicks on /shorts/ links before YouTube SPA router handles them
                    document.addEventListener('click', function(e) {
                        if (!window.__shortsCut.enabled) return;
                        const target = e.target && e.target.closest ? e.target.closest('a[href*="/shorts"], ytm-pivot-bar-item-renderer') : null;
                        if (!target) return;

                        let href = target.getAttribute && target.getAttribute('href');
                        if (!href && target.tagName === 'YTM-PIVOT-BAR-ITEM-RENDERER') {
                            const txt = (target.textContent || '').trim().toLowerCase();
                            if (txt === 'shorts' || txt === '쇼츠' || target.querySelector('.pivot-shorts')) {
                                href = '/shorts';
                            }
                        }

                        if (href && (href.includes('/shorts/') || href === '/shorts')) {
                            e.preventDefault();
                            e.stopImmediatePropagation();
                            const videoId = extractShortsId(href);
                            if (window.__shortsCut.redirectToWatch && videoId) {
                                if (window.ShortsBridge && window.ShortsBridge.onShortsRedirected) {
                                    window.ShortsBridge.onShortsRedirected(href);
                                }
                                location.href = '/watch?v=' + videoId;
                            } else {
                                if (window.ShortsBridge && window.ShortsBridge.onShortsBlocked) {
                                    window.ShortsBridge.onShortsBlocked(href);
                                }
                            }
                        }
                    }, true);

                    // Hook History API for YouTube SPA navigation
                    const origPushState = history.pushState;
                    history.pushState = function() {
                        const res = origPushState.apply(this, arguments);
                        handleCurrentShortsUrl();
                        window.__shortsCut.scheduleSweep();
                        return res;
                    };
                    const origReplaceState = history.replaceState;
                    history.replaceState = function() {
                        const res = origReplaceState.apply(this, arguments);
                        handleCurrentShortsUrl();
                        window.__shortsCut.scheduleSweep();
                        return res;
                    };

                    window.addEventListener('popstate', () => {
                        handleCurrentShortsUrl();
                        window.__shortsCut.scheduleSweep();
                    });
                    window.addEventListener('yt-navigate-start', handleCurrentShortsUrl);
                    window.addEventListener('yt-navigate-finish', () => {
                        handleCurrentShortsUrl();
                        window.__shortsCut.scheduleSweep();
                    });

                    // Observe dynamic DOM changes
                    const observer = new MutationObserver(() => {
                        if (window.__shortsCut.enabled) {
                            window.__shortsCut.scheduleSweep();
                        }
                    });
                    const root = document.documentElement || document.body;
                    if (root) {
                        observer.observe(root, { childList: true, subtree: true });
                    }
                }

                // Update live config
                window.__shortsCut.enabled = ENABLED;
                window.__shortsCut.redirectToWatch = REDIRECT_TO_WATCH;

                ensureStyle(ENABLED);
                if (ENABLED) {
                    handleCurrentShortsUrl();
                    sweepDom();
                } else {
                    restoreHiddenElements();
                }
            })();
        """.trimIndent()
    }

    private const val SHORTS_HIDE_CSS = """
        /* Mobile & Desktop Shorts Shelves */
        ytm-reel-shelf-renderer,
        ytd-reel-shelf-renderer,
        ytd-rich-shelf-renderer[is-shorts],
        ytm-shorts-lockup-view-model,
        ytm-shorts-lockup-view-model-v2,
        ytm-reel-item-renderer,
        ytm-shorts,
        ytd-shorts,
        reel-video-renderer,
        #shorts-container,
        /* Mobile bottom pivot Shorts tab */
        ytm-pivot-bar-item-renderer:has(.pivot-shorts),
        ytm-pivot-bar-item-renderer:has([aria-label="Shorts"]),
        ytm-pivot-bar-item-renderer:has([aria-label="쇼츠"]),
        /* Shelves & Sections containing Shorts */
        ytm-rich-section-renderer:has(ytm-reel-shelf-renderer),
        ytm-rich-section-renderer:has(ytm-shorts-lockup-view-model),
        ytm-rich-section-renderer:has(ytm-shorts-lockup-view-model-v2),
        grid-shelf-view-model:has(ytm-shorts-lockup-view-model),
        grid-shelf-view-model:has(ytm-shorts-lockup-view-model-v2),
        grid-shelf-view-model:has(a[href*="/shorts/"]),
        /* Video cards that link to Shorts */
        ytm-video-with-context-renderer:has(a[href*="/shorts/"]),
        ytm-compact-video-renderer:has(a[href*="/shorts/"]),
        ytm-rich-item-renderer:has(a[href*="/shorts/"]),
        ytd-video-renderer:has(a[href*="/shorts/"]),
        ytd-grid-video-renderer:has(a[href*="/shorts/"]),
        ytd-rich-item-renderer:has(a[href*="/shorts/"]),
        ytm-video-with-context-renderer:has([overlay-style="SHORTS"]),
        ytm-compact-video-renderer:has([overlay-style="SHORTS"]),
        /* Channel Shorts tab */
        yt-tab-shape[tab-title="Shorts"],
        yt-tab-shape[tab-title="쇼츠"],
        a[tab-title="Shorts"],
        a[tab-title="쇼츠"] {
            display: none !important;
        }
    """
}
