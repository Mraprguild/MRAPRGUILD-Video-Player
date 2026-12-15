package online.mraprguild.videoplayer

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import java.util.concurrent.Executors

data class MediaEntry(
    val uri: Uri,
    val name: String,
    val durationMs: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val audio: Boolean,
) {
    val title: String get() = name.substringBeforeLast('.')
    val quality: String? get() = PlaybackMath.quality(width, height)
    val category: Category get() = PlaybackMath.category(name, durationMs)
}

/** One entry of the "Recently Played" history. */
data class Recent(val uri: Uri, val name: String, val position: Long, val duration: Long) {
    val percent: Int get() = PlaybackMath.percent(position, duration)
}

object MediaLibrary {
    /** Reads device media from MediaStore. Throws SecurityException when access has not been granted. */
    fun load(context: Context, audio: Boolean): List<MediaEntry> {
        val base = if (audio) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val columns = if (audio) {
            arrayOf("_id", "_display_name", "duration", "_size")
        } else {
            arrayOf("_id", "_display_name", "duration", "_size", "width", "height")
        }
        val rows = mutableListOf<MediaEntry>()
        context.contentResolver.query(base, columns, null, null, "date_added DESC")?.use { c ->
            while (c.moveToNext()) {
                rows.add(
                    MediaEntry(
                        uri = ContentUris.withAppendedId(base, c.getLong(0)),
                        name = c.getString(1) ?: "Media",
                        durationMs = c.getLong(2),
                        size = c.getLong(3),
                        width = if (audio) 0 else c.getInt(4),
                        height = if (audio) 0 else c.getInt(5),
                        audio = audio,
                    )
                )
            }
        }
        return rows
    }
}

/** Small thumbnail loader with an in-memory cache. Calls back on the main thread; null means no thumbnail available. */
object Thumbs {
    private val cache = LruCache<String, Bitmap>(64)
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    fun get(context: Context, uri: Uri, width: Int, height: Int, done: (Bitmap?) -> Unit) {
        if (uri.scheme != "content") return
        val key = "$uri@$width"
        cache.get(key)?.let { done(it); return }
        val app = context.applicationContext
        pool.execute {
            val bitmap = runCatching { read(app, uri, width, height) }.getOrNull()
            if (bitmap != null) cache.put(key, bitmap)
            main.post { done(bitmap) }
        }
    }

    @Suppress("DEPRECATION")
    private fun read(context: Context, uri: Uri, width: Int, height: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= 29) return context.contentResolver.loadThumbnail(uri, Size(width, height), null)
        if (uri.authority == MediaStore.AUTHORITY) {
            return MediaStore.Video.Thumbnails.getThumbnail(
                context.contentResolver, ContentUris.parseId(uri), MediaStore.Video.Thumbnails.MINI_KIND, null
            )
        }
        return null
    }
}
