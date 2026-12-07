package com.shortcut.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object ThumbnailLoader {

    private val executor = Executors.newFixedThreadPool(4)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun load(imageView: ImageView, url: String?) {
        imageView.tag = url
        if (url.isNullOrBlank()) {
            imageView.setImageResource(R.drawable.ic_video_placeholder)
            return
        }

        cache.get(url)?.let { cached ->
            imageView.setImageBitmap(cached)
            return
        }

        imageView.setImageResource(R.drawable.ic_video_placeholder)
        executor.execute {
            val bitmap = fetchBitmap(url)
            if (bitmap != null) {
                cache.put(url, bitmap)
                mainHandler.post {
                    if (imageView.tag == url) {
                        imageView.setImageBitmap(bitmap)
                    }
                }
            }
        }
    }

    private fun fetchBitmap(urlStr: String): Bitmap? {
        return runCatching {
            val conn = URL(urlStr).openConnection() as HttpURLConnection
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.instanceFollowRedirects = true
            conn.inputStream.use { input ->
                BitmapFactory.decodeStream(input)
            }
        }.getOrNull()
    }
}
