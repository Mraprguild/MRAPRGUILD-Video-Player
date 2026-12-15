package online.mraprguild.videoplayer

import java.util.Locale

enum class Category { MOVIES, SERIES, CLIPS }

/** Pure helpers (no Android dependencies) so they can be unit tested on the JVM. */
object PlaybackMath {
    private val seriesPattern = Regex("(?i)(s\\d{1,2}[ ._-]?e\\d{1,3}|\\b\\d{1,2}x\\d{2}\\b|episode|\\bep[ ._-]?\\d+)")

    fun time(ms: Long): String {
        val s = ms.coerceAtLeast(0) / 1000
        return String.format(Locale.US, "%02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
    }

    fun percent(position: Long, duration: Long): Int =
        if (duration <= 0) 0 else (position.toDouble() / duration * 100).coerceIn(0.0, 100.0).toInt()

    /** Resolution label from the real frame size; null when the size is unknown or below HD. */
    fun quality(width: Int, height: Int): String? {
        val long = maxOf(width, height)
        return when {
            long >= 3840 -> "4K"
            long >= 1920 -> "FHD"
            long >= 1280 -> "HD"
            else -> null
        }
    }

    /** Heuristic grouping used by the filter chips: file names that look like episodes are Series, under 5 minutes are Clips. */
    fun category(name: String, durationMs: Long): Category = when {
        seriesPattern.containsMatchIn(name) -> Category.SERIES
        durationMs in 1L until 300_000L -> Category.CLIPS
        else -> Category.MOVIES
    }

    fun size(bytes: Long): String {
        val gb = bytes / 1073741824.0
        return if (gb >= 1.0) String.format(Locale.US, "%.1f GB", gb) else String.format(Locale.US, "%.0f MB", bytes / 1048576.0)
    }

    fun channels(count: Int): String = when (count) {
        1 -> "Mono"
        2 -> "Stereo"
        6 -> "5.1"
        8 -> "7.1"
        else -> if (count > 0) "$count ch" else "—"
    }

    /** Friendly name for the audio format the decoder reports. Whether it is decoded or passed through depends on the device. */
    fun audioCodec(mime: String?): String = when (mime) {
        null -> "—"
        "audio/ac3" -> "Dolby Digital"
        "audio/eac3" -> "Dolby Digital+"
        "audio/eac3-joc" -> "Dolby Atmos (E-AC-3 JOC)"
        "audio/true-hd" -> "Dolby TrueHD"
        "audio/vnd.dts" -> "DTS"
        "audio/vnd.dts.hd" -> "DTS-HD"
        "audio/vnd.dts.uhd;profile=p2" -> "DTS:X"
        "audio/mp4a-latm" -> "AAC"
        "audio/opus" -> "Opus"
        "audio/mpeg" -> "MP3"
        "audio/flac" -> "FLAC"
        "audio/vorbis" -> "Vorbis"
        else -> mime.substringAfter('/').uppercase(Locale.US)
    }

    fun bandwidth(bitsPerSecond: Long): String =
        if (bitsPerSecond <= 0) "—" else String.format(Locale.US, "%.1f Mbps", bitsPerSecond / 1_000_000.0)

    fun frequency(hz: Int): String = when {
        hz >= 1000 && hz % 1000 == 0 -> "${hz / 1000}K"
        hz >= 1000 -> String.format(Locale.US, "%.1fK", hz / 1000.0)
        else -> hz.toString()
    }

    /** Relative boost (-1..1 of the band range) for each preset at position t (0 = lowest band, 1 = highest). */
    fun presetCurve(preset: String, t: Double): Double {
        val edge = Math.abs(2 * t - 1)
        return when (preset) {
            "Music" -> 0.4 * edge - 0.05
            "Cinema" -> 0.55 * edge - 0.1 + if (t < 0.3) 0.15 else 0.0
            "Bass" -> 0.9 * (1 - t) * (1 - t) - 0.15
            "Vocal" -> 0.6 * Math.exp(-((t - 0.55) * (t - 0.55)) / 0.04) - 0.15
            else -> 0.0
        }
    }
}
