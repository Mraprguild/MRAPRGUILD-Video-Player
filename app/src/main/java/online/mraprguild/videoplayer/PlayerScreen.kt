package online.mraprguild.videoplayer

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlin.math.abs
import kotlin.math.roundToInt

/** Real-time audio/video info card (resolution, frame rate, audio format, buffer, bandwidth, decoder). */
@UnstableApi
class InfoCard(private val a: MainActivity) {
    val root = LinearLayout(a)
    private val values = LinkedHashMap<String, TextView>()

    init {
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(a.dp(14), a.dp(12), a.dp(14), a.dp(12))
        root.background = shape(Color.argb(235, 22, 23, 32), a.dpf(16f), withAlpha(Theme.accent, 120), a.dp(1))
        root.addView(a.label("Audio & Video Info (Real-time)", 13f, Color.WHITE, true).apply { setPadding(0, 0, 0, a.dp(6)) })
        for (key in listOf("Resolution", "Frame Rate", "Audio", "Buffer", "Bandwidth", "Decoder")) {
            val row = LinearLayout(a).apply { setPadding(0, a.dp(3), 0, a.dp(3)) }
            row.addView(a.label(key, 12f, Theme.muted), lin(a.dp(84), WRAP))
            val value = a.label("—", 12f, Color.WHITE)
            values[key] = value
            row.addView(value, lin(0, WRAP, 1f))
            root.addView(row)
        }
    }

    private fun set(key: String, text: String) {
        values[key]?.text = text
    }

    fun update(p: ExoPlayer) {
        val v = p.videoFormat
        val audio = p.audioFormat
        set(
            "Resolution",
            if (v == null) "—" else "${v.width} × ${v.height}" + (PlaybackMath.quality(v.width, v.height)?.let { " ($it)" } ?: "")
        )
        set("Frame Rate", if (v != null && v.frameRate > 0f) "${v.frameRate.roundToInt()} FPS" else "—")
        set(
            "Audio",
            if (audio == null) "—" else PlaybackMath.audioCodec(audio.sampleMimeType) + " (" + PlaybackMath.channels(audio.channelCount) + ")"
        )
        set("Buffer", "${p.bufferedPercentage}%")
        set("Bandwidth", PlaybackMath.bandwidth(a.bandwidth))
        val d = a.decoder
        set(
            "Decoder",
            if (d.isEmpty()) "—" else (if (d.startsWith("c2.android.") || d.startsWith("OMX.google.")) "Software" else "Hardware") + " ($d)"
        )
    }
}

/** Landscape player with the overlay from the design: top bar, brightness/volume sliders, lock, ±10 s, seek bar and badges. */
@UnstableApi
class PlayerScreen(private val a: MainActivity) {
    val root = FrameLayout(a)
    private val video = PlayerView(a)
    private val controls = FrameLayout(a)
    private val title = a.label("", 16f, Color.WHITE, true)
    private val elapsed = a.label("00:00:00", 12f)
    private val total = a.label("00:00:00", 12f)
    private val seek = SeekBar(a)
    private val playPause = a.label("❚❚", 26f, Color.WHITE, true)
    private val brightness = VerticalSlider(a)
    private val volumeSlider = VerticalSlider(a)
    private val badges = LinearLayout(a)
    private val info = InfoCard(a)
    private val unlock = a.label("🔒  Tap to unlock", 13f, Color.WHITE, true)
    private val feedback = a.label("", 16f, Color.WHITE, true)
    private val handler = Handler(Looper.getMainLooper())
    private val audioManager = a.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var locked = false
    private var dragging = false
    private var badgeKey = ""

    private val hideControls = Runnable { if (a.player.isPlaying && !dragging) controls.visibility = View.GONE }
    private val hideUnlock = Runnable { unlock.visibility = View.GONE }
    private val hideFeedback = Runnable { feedback.visibility = View.GONE }
    private val ticker = object : Runnable {
        override fun run() {
            update()
            handler.postDelayed(this, 500)
        }
    }

    init {
        build()
    }

    private fun fade(top: Boolean): GradientDrawable =
        GradientDrawable(
            if (top) GradientDrawable.Orientation.TOP_BOTTOM else GradientDrawable.Orientation.BOTTOM_TOP,
            intArrayOf(Color.argb(210, 0, 0, 0), Color.TRANSPARENT)
        )

    private fun build() {
        root.setBackgroundColor(Color.BLACK)
        video.useController = false
        video.setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
        video.player = a.player
        root.addView(video, FrameLayout.LayoutParams(MATCH, MATCH))

        val gestures = GestureDetector(a, object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (locked) {
                    showUnlock()
                } else if (controls.visibility == View.VISIBLE) {
                    controls.visibility = View.GONE
                } else {
                    showControls()
                }
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (locked || !a.gesturesEnabled) return true
                if (e.x < root.width / 2f) seekBy(-10_000, "⏪ 10 s") else seekBy(10_000, "10 s ⏩")
                return true
            }
        })
        val touch = View(a)
        touch.setOnTouchListener { _, event ->
            gestures.onTouchEvent(event)
            true
        }
        root.addView(touch, FrameLayout.LayoutParams(MATCH, MATCH))

        root.addView(controls, FrameLayout.LayoutParams(MATCH, MATCH))
        buildTopBar()
        buildSliders()
        buildCenter()
        buildBottom()

        root.addView(info.root, FrameLayout.LayoutParams(a.dp(250), WRAP, Gravity.TOP or Gravity.END).apply {
            setMargins(0, a.dp(64), a.dp(72), 0)
        })
        info.root.visibility = View.GONE

        feedback.apply {
            visibility = View.GONE
            setPadding(a.dp(18), a.dp(8), a.dp(18), a.dp(8))
            background = shape(Color.argb(170, 0, 0, 0), a.dpf(20f))
        }
        root.addView(feedback, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply {
            setMargins(0, a.dp(70), 0, 0)
        })

        unlock.apply {
            visibility = View.GONE
            setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10))
            background = shape(Color.argb(200, 0, 0, 0), a.dpf(22f), Theme.accent, a.dp(1))
            setOnClickListener {
                locked = false
                unlock.visibility = View.GONE
                showControls()
            }
        }
        root.addView(unlock, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.START).apply {
            setMargins(a.dp(24), 0, 0, a.dp(24))
        })
    }

    private fun buildTopBar() {
        val bar = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(a.dp(8), a.dp(6), a.dp(8), a.dp(14))
            background = fade(true)
        }
        bar.addView(a.iconButton("←") { back() })
        title.maxLines = 1
        title.ellipsize = TextUtils.TruncateAt.END
        bar.addView(title, lin(0, WRAP, 1f))
        bar.addView(a.iconButton("♪") { a.audioOnly() })
        bar.addView(a.iconButton("CC", 15f) { a.tracks(C.TRACK_TYPE_TEXT) })
        bar.addView(a.iconButton("ⓘ") { setInfoVisible(info.root.visibility != View.VISIBLE) })
        bar.addView(a.iconButton("⋮") {
            a.menu(
                "Player",
                listOf(
                    "Playback speed" to { a.speed() },
                    "Audio tracks" to { a.tracks(C.TRACK_TYPE_AUDIO) },
                    "Video quality" to { a.tracks(C.TRACK_TYPE_VIDEO) },
                    "Load external subtitle" to { a.pickSubtitle() },
                    "Equalizer" to { a.showEqualizer() },
                    "Sleep timer" to { a.sleep() },
                    "Fit / zoom" to { a.toggleFit() },
                    "Picture-in-picture" to { a.enterPip() },
                )
            )
        })
        controls.addView(bar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
    }

    private fun buildSliders() {
        brightness.onChange = { v ->
            val params = a.window.attributes
            params.screenBrightness = v.coerceAtLeast(0.02f)
            a.window.attributes = params
        }
        volumeSlider.onChange = { v ->
            val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).roundToInt(), 0)
        }
        fun column(glyph: String, slider: VerticalSlider, gravity: Int, marginStart: Int, marginEnd: Int) {
            val box = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                this.gravity = Gravity.CENTER_HORIZONTAL
            }
            box.addView(a.label(glyph, 16f, Color.WHITE))
            box.addView(slider, lin(a.dp(36), a.dp(140)))
            controls.addView(box, FrameLayout.LayoutParams(WRAP, WRAP, gravity).apply { setMargins(marginStart, 0, marginEnd, 0) })
        }
        column("☀", brightness, Gravity.START or Gravity.CENTER_VERTICAL, a.dp(18), 0)
        column("🔊", volumeSlider, Gravity.END or Gravity.CENTER_VERTICAL, 0, a.dp(18))
    }

    private fun buildCenter() {
        val row = LinearLayout(a).apply { gravity = Gravity.CENTER }
        row.addView(a.iconButton("↺10", 16f) { seekBy(-10_000, "⏪ 10 s") }, lin(a.dp(56), a.dp(56)))
        playPause.apply {
            gravity = Gravity.CENTER
            background = shape(Color.argb(150, 0, 0, 0), a.dpf(40f), Theme.accent, a.dp(3))
            isClickable = true
            setOnClickListener { togglePlay() }
        }
        row.addView(playPause, lin(a.dp(72), a.dp(72)).apply { setMargins(a.dp(28), 0, a.dp(28), 0) })
        row.addView(a.iconButton("10↻", 16f) { seekBy(10_000, "10 s ⏩") }, lin(a.dp(56), a.dp(56)))
        controls.addView(row, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))
    }

    private fun buildBottom() {
        val bottom = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(8))
            background = fade(false)
        }
        seek.max = 1000
        seek.progressTintList = ColorStateList.valueOf(Theme.accent)
        seek.thumbTintList = ColorStateList.valueOf(Theme.accent)
        seek.progressBackgroundTintList = ColorStateList.valueOf(Color.argb(110, 255, 255, 255))
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                val d = a.player.duration
                if (fromUser && d > 0) elapsed.text = PlaybackMath.time(d * progress / 1000)
            }

            override fun onStartTrackingTouch(bar: SeekBar) {
                dragging = true
                handler.removeCallbacks(hideControls)
            }

            override fun onStopTrackingTouch(bar: SeekBar) {
                val d = a.player.duration
                if (d > 0) a.player.seekTo(d * bar.progress / 1000)
                dragging = false
                scheduleHide()
            }
        })
        val times = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        times.addView(elapsed)
        times.addView(seek, lin(0, WRAP, 1f))
        times.addView(total)
        bottom.addView(times)

        val tools = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        tools.addView(a.iconButton("🔓") { lock() })
        badges.apply { gravity = Gravity.CENTER_VERTICAL }
        tools.addView(badges, lin(0, WRAP, 1f).apply { setMargins(a.dp(8), 0, 0, 0) })
        tools.addView(a.iconButton("PiP", 13f) { a.enterPip() })
        tools.addView(a.iconButton("↻", 22f) { rotate() })
        bottom.addView(tools)
        controls.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
    }

    fun onShow(showInfo: Boolean) {
        title.text = a.titleFor(a.current)
        locked = false
        unlock.visibility = View.GONE
        setInfoVisible(showInfo)
        val b = a.window.attributes.screenBrightness
        brightness.value = if (b < 0f) 0.5f else b
        syncVolume(force = true)
        badgeKey = ""
        showControls()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    fun onHide() {
        handler.removeCallbacksAndMessages(null)
        feedback.visibility = View.GONE
    }

    fun setPip(inPip: Boolean) {
        if (inPip) {
            controls.visibility = View.GONE
            info.root.visibility = View.GONE
            unlock.visibility = View.GONE
        } else if (!locked) {
            showControls()
        }
    }

    fun back() {
        if (locked) {
            showUnlock()
            return
        }
        a.leavePlayer()
    }

    fun toggleFit(): String {
        val zoom = video.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT
        video.resizeMode = if (zoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
        return if (zoom) "Zoom to fill" else "Fit to screen"
    }

    fun setInfoVisible(visible: Boolean) {
        info.root.visibility = if (visible) View.VISIBLE else View.GONE
        if (visible) info.update(a.player)
    }

    private fun lock() {
        locked = true
        controls.visibility = View.GONE
        info.root.visibility = View.GONE
        showUnlock()
    }

    private fun showUnlock() {
        unlock.visibility = View.VISIBLE
        handler.removeCallbacks(hideUnlock)
        handler.postDelayed(hideUnlock, 3000)
    }

    private fun showControls() {
        if (locked) return
        controls.visibility = View.VISIBLE
        scheduleHide()
    }

    private fun scheduleHide() {
        handler.removeCallbacks(hideControls)
        handler.postDelayed(hideControls, 4000)
    }

    private fun togglePlay() {
        val p = a.player
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == androidx.media3.common.Player.STATE_ENDED) p.seekTo(0)
            p.play()
        }
        playPause.text = if (p.isPlaying) "❚❚" else "▶"
        scheduleHide()
    }

    private fun seekBy(deltaMs: Long, message: String) {
        val p = a.player
        val d = p.duration
        val target = p.currentPosition + deltaMs
        p.seekTo(if (d > 0) target.coerceIn(0, d) else target.coerceAtLeast(0))
        flash(message)
        scheduleHide()
    }

    private fun flash(message: String) {
        feedback.text = message
        feedback.visibility = View.VISIBLE
        handler.removeCallbacks(hideFeedback)
        handler.postDelayed(hideFeedback, 700)
    }

    private fun rotate() {
        val landscape = a.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        a.requestedOrientation = if (landscape) {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        } else {
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
    }

    private fun syncVolume(force: Boolean) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val v = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
        if (force || abs(v - volumeSlider.value) > 0.08f) volumeSlider.value = v
    }

    /** Refreshes progress, play/pause glyph, quality badges, volume and the info card. Runs twice a second while visible. */
    fun update() {
        val p = a.player
        val d = p.duration
        val pos = p.currentPosition
        if (!dragging) {
            seek.progress = if (d > 0) ((pos.toDouble() / d) * 1000).toInt().coerceIn(0, 1000) else 0
            elapsed.text = PlaybackMath.time(pos)
        }
        seek.secondaryProgress = if (d > 0) p.bufferedPercentage * 10 else 0
        total.text = if (d > 0) PlaybackMath.time(d) else "LIVE"
        playPause.text = if (p.isPlaying) "❚❚" else "▶"

        val format = p.videoFormat
        val quality = format?.let { PlaybackMath.quality(it.width, it.height) }
        val transfer = format?.colorInfo?.colorTransfer
        val hdr = transfer == C.COLOR_TRANSFER_ST2084 || transfer == C.COLOR_TRANSFER_HLG
        val key = "$quality|$hdr"
        if (key != badgeKey) {
            badgeKey = key
            badges.removeAllViews()
            quality?.let { badges.addView(a.badge(it, Theme.gold), lin(WRAP, WRAP).apply { setMargins(0, 0, a.dp(6), 0) }) }
            if (hdr) badges.addView(a.badge("HDR", Theme.gold))
        }
        syncVolume(force = false)
        if (info.root.visibility == View.VISIBLE) info.update(p)
    }
}
