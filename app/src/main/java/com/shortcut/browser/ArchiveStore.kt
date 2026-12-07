package com.shortcut.browser

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

data class SavedItem(
    val url: String,
    val title: String,
    val videoId: String?,
    val timestamp: Long
) {
    val thumbnailUrl: String?
        get() = videoId?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }
}

class ArchiveStore(context: Context) {
    private val prefs = context.getSharedPreferences("shortcut_archive", Context.MODE_PRIVATE)

    fun getHistory(): List<SavedItem> = loadList(KEY_HISTORY)
    fun getBookmark1(): List<SavedItem> = loadList(KEY_BOOKMARK_1)
    fun getBookmark2(): List<SavedItem> = loadList(KEY_BOOKMARK_2)

    fun recordWatchHistory(url: String, rawTitle: String?) {
        val videoId = extractWatchVideoId(url) ?: return
        val normalizedUrl = "https://m.youtube.com/watch?v=$videoId"
        val cleanTitle = cleanYouTubeTitle(rawTitle).ifBlank { "YouTube 영상 ($videoId)" }

        val list = loadList(KEY_HISTORY).toMutableList()
        val existingIdx = list.indexOfFirst { it.videoId == videoId }
        val finalTitle = if (existingIdx >= 0 && cleanTitle.startsWith("YouTube 영상")) {
            list[existingIdx].title
        } else {
            cleanTitle
        }
        if (existingIdx >= 0) {
            list.removeAt(existingIdx)
        }
        list.add(0, SavedItem(normalizedUrl, finalTitle, videoId, System.currentTimeMillis()))
        if (list.size > MAX_HISTORY) {
            list.subList(MAX_HISTORY, list.size).clear()
        }
        saveList(KEY_HISTORY, list)
    }

    fun updateHistoryTitle(url: String, rawTitle: String?) {
        val videoId = extractWatchVideoId(url) ?: return
        val cleanTitle = cleanYouTubeTitle(rawTitle)
        if (cleanTitle.isBlank()) return

        val list = loadList(KEY_HISTORY).toMutableList()
        val idx = list.indexOfFirst { it.videoId == videoId }
        if (idx >= 0 && list[idx].title != cleanTitle) {
            list[idx] = list[idx].copy(title = cleanTitle)
            saveList(KEY_HISTORY, list)
        }
    }

    /**
     * Returns true if newly added, false if already existed (moved to top).
     */
    fun saveBookmark(slot: Int, url: String, rawTitle: String?): Boolean {
        val key = if (slot == 1) KEY_BOOKMARK_1 else KEY_BOOKMARK_2
        val videoId = extractWatchVideoId(url)
        val cleanTitle = cleanYouTubeTitle(rawTitle).ifBlank { url }
        val list = loadList(key).toMutableList()
        val existingIdx = list.indexOfFirst {
            it.url == url || (videoId != null && it.videoId == videoId)
        }
        val isNew = existingIdx < 0
        if (existingIdx >= 0) {
            list.removeAt(existingIdx)
        }
        list.add(0, SavedItem(url, cleanTitle, videoId, System.currentTimeMillis()))
        if (list.size > MAX_BOOKMARKS) {
            list.subList(MAX_BOOKMARKS, list.size).clear()
        }
        saveList(key, list)
        return isNew
    }

    fun removeHistoryItem(url: String) = removeItem(KEY_HISTORY, url)
    fun removeBookmarkItem(slot: Int, url: String) {
        val key = if (slot == 1) KEY_BOOKMARK_1 else KEY_BOOKMARK_2
        removeItem(key, url)
    }

    fun clearHistory() = saveList(KEY_HISTORY, emptyList())
    fun clearBookmarks(slot: Int) {
        val key = if (slot == 1) KEY_BOOKMARK_1 else KEY_BOOKMARK_2
        saveList(key, emptyList())
    }

    private fun removeItem(key: String, url: String) {
        val list = loadList(key).filterNot { it.url == url }
        saveList(key, list)
    }

    private fun loadList(key: String): List<SavedItem> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<SavedItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                result.add(
                    SavedItem(
                        url = obj.getString("url"),
                        title = obj.optString("title", ""),
                        videoId = obj.optString("videoId", "").ifBlank { null },
                        timestamp = obj.optLong("timestamp", 0L)
                    )
                )
            }
            result
        }.getOrDefault(emptyList())
    }

    private fun saveList(key: String, items: List<SavedItem>) {
        val arr = JSONArray()
        for (item in items) {
            val obj = JSONObject()
            obj.put("url", item.url)
            obj.put("title", item.title)
            obj.put("videoId", item.videoId ?: "")
            obj.put("timestamp", item.timestamp)
            arr.put(obj)
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    companion object {
        private const val KEY_HISTORY = "watch_history"
        private const val KEY_BOOKMARK_1 = "bookmark_slot_1"
        private const val KEY_BOOKMARK_2 = "bookmark_slot_2"
        private const val MAX_HISTORY = 100
        private const val MAX_BOOKMARKS = 100

        fun extractWatchVideoId(url: String?): String? {
            if (url.isNullOrBlank() || !ShortsBlocker.isYouTubeHost(url)) return null
            val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (host == "youtu.be") {
                return uri.pathSegments.firstOrNull()?.takeIf { it.length >= 6 }
            }
            if (uri.path == "/watch") {
                return uri.getQueryParameter("v")?.takeIf { it.length >= 6 }
            }
            return null
        }

        fun cleanYouTubeTitle(rawTitle: String?): String {
            if (rawTitle.isNullOrBlank()) return ""
            val trimmed = rawTitle
                .replace(Regex("\\s*-\\s*YouTube\\s*$", RegexOption.IGNORE_CASE), "")
                .trim()
            return if (trimmed.equals("YouTube", ignoreCase = true)) "" else trimmed
        }
    }
}
