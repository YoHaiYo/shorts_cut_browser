package com.shortcut.browser

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("shortcut_prefs", Context.MODE_PRIVATE)

    var shortsBlockEnabled: Boolean
        get() = prefs.getBoolean(KEY_SHORTS_BLOCK_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_SHORTS_BLOCK_ENABLED, value).apply()

    var redirectShortsToWatch: Boolean
        get() = prefs.getBoolean(KEY_REDIRECT_TO_WATCH, false)
        set(value) = prefs.edit().putBoolean(KEY_REDIRECT_TO_WATCH, value).apply()

    var adBlockEnabled: Boolean
        get() = prefs.getBoolean(KEY_AD_BLOCK_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_AD_BLOCK_ENABLED, value).apply()

    var uiHidden: Boolean
        get() = prefs.getBoolean(KEY_UI_HIDDEN, false)
        set(value) = prefs.edit().putBoolean(KEY_UI_HIDDEN, value).apply()

    var desktopMode: Boolean
        get() = prefs.getBoolean(KEY_DESKTOP_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_DESKTOP_MODE, value).apply()

    var darkMode: Boolean
        get() = prefs.getBoolean(KEY_DARK_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_DARK_MODE, value).apply()

    companion object {
        private const val KEY_SHORTS_BLOCK_ENABLED = "shorts_block_enabled"
        private const val KEY_REDIRECT_TO_WATCH = "redirect_to_watch"
        private const val KEY_AD_BLOCK_ENABLED = "ad_block_enabled"
        private const val KEY_UI_HIDDEN = "ui_hidden"
        private const val KEY_DESKTOP_MODE = "desktop_mode"
        private const val KEY_DARK_MODE = "dark_mode"
    }
}
