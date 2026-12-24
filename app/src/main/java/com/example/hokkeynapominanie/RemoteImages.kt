package com.example.hokkeynapominanie

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Small async loader for news thumbnails (no third-party image libraries). */
object RemoteImages {
    private val memory = LruCache<String, Bitmap>(32)
    private val executor = Executors.newFixedThreadPool(2)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun load(url: String, target: ImageView, onMissing: (() -> Unit)? = null) {
        val u = url.trim()
        if (u.isEmpty()) {
            onMissing?.invoke()
            return
        }
        val cached = memory.get(u)
        if (cached != null) {
            target.setImageBitmap(cached)
            return
        }
        target.tag = u
        executor.execute {
            val bitmap = fetch(u)
            mainHandler.post {
                if (target.tag != u) return@post
                if (bitmap != null) target.setImageBitmap(bitmap) else onMissing?.invoke()
            }
        }
    }

    private fun fetch(url: String): Bitmap? {
        repeat(3) { attempt ->
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("User-Agent", "HokkeyNapominanie/1.0 (Android)")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val bytes = conn.inputStream.use { it.readBytes() }
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                }
                if (code in 400..499) return null
            } catch (_: Exception) {
                // VPN tunnels can drop a handshake/connection; retry below.
            } finally {
                conn?.disconnect()
            }
            if (attempt < 2) runCatching { Thread.sleep(400L * (attempt + 1)) }
        }
        return null
    }
}
