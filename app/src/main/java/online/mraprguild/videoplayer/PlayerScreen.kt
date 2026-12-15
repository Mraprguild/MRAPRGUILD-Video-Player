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
import androidx.media3.ui.CaptionStyleCompat
import android.provider.Settings
import android.util.TypedValue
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
        for (key in listOf("Resolution", "Frame Rate", "Audio", "Sample rate", "Video codec", "Buffer", "Bandwidth", "Decoder")) {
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
        set("Sample rate", audio?.sampleRate?.takeIf { it > 0 }?.let { "$it Hz" } ?: "—")
        set("Video codec", v?.sampleMimeType ?: "—")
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
    private val brightnessPct = a.label("50%", 12f, Color.WHITE, true)
    private val volumePct = a.label("50%", 12f, Color.WHITE, true)
    private val hud = LinearLayout(a)
    private val hudIcon = a.label("", 30f, Color.WHITE, true)
    private val hudText = a.label("", 28f, Color.WHITE, true)
    private val hudFill = View(a)
    private val hudRest = View(a)
    private var gestureMode = 0
    private var brightValue = 0.5f
    private var volumeValue = 0.5f
    private var lastVolume = 0.5f
    private var seekStart = 0L
    private var seekTarget = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val audioManager = a.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var locked = false
    private var dragging = false
    private var badgeKey = ""

    private val hideControls = Runnable { if (a.player.isPlaying && !dragging) controls.visibility = View.GONE }
    private val hideUnlock = Runnable { unlock.visibility = View.GONE }
    private val hideFeedback = Runnable { feedback.visibility = View.GONE }
    private val hideHud = Runnable { hud.visibility = View.GONE }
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
            override fun onDown(e: MotionEvent): Boolean = true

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
                if (locked || !a.flag("g_double")) return true
                if (e.x < root.width / 2f) seekBy(-a.prefs.getInt("seek_seconds", 10)*1000L, "Backward") else seekBy(a.prefs.getInt("seek_seconds", 10)*1000L, "Forward")
                return true
            }

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
                if (locked) return false
                val startX = e1?.x ?: e2.x
                val startY = e1?.y ?: e2.y
                if (gestureMode == 0) {
                    val horizontal = abs(e2.x - startX) > abs(e2.y - startY)
                    val duration = a.player.duration
                    gestureMode = when {
                        horizontal -> if (a.flag("g_seek") && duration > 0) 3 else -1
                        startX < root.width / 2f -> if (a.flag("g_bright")) 1 else -1
                        else -> if (a.flag("g_volume")) 2 else -1
                    }
                    brightValue = currentBrightness()
                    volumeValue = currentVolume()
                    seekStart = a.player.currentPosition
                    if (gestureMode > 0) {
                        controls.visibility = View.GONE
                        handler.removeCallbacks(hideControls)
                    }
                }
                val h = root.height.coerceAtLeast(1) * 0.7f
                when (gestureMode) {
                    1 -> {
                        brightValue = (brightValue + distanceY / h).coerceIn(0.01f, 1f)
                        setBrightness(brightValue)
                        showHud("☀", brightValue)
                    }
                    2 -> {
                        volumeValue = (volumeValue + distanceY / h).coerceIn(0f, 1f)
                        setVolume(volumeValue)
                        showHud(if (volumeValue <= 0f) "🔇" else "🔊", volumeValue)
                    }
                    3 -> {
                        val d = a.player.duration
                        val delta = ((e2.x - startX) / root.width.coerceAtLeast(1) * 120_000).toLong()
                        seekTarget = (seekStart + delta).coerceIn(0, d.coerceAtLeast(0))
                        val sign = if (seekTarget >= seekStart) "+" else "-"
                        showHudText("⏩", PlaybackMath.time(seekTarget), "$sign${abs(seekTarget - seekStart) / 1000} s")
                    }
                }
                return gestureMode > 0
            }
        })
        val touch = View(a)
        touch.setOnTouchListener { _, event ->
            gestures.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) endGesture()
            true
        }
        root.addView(touch, FrameLayout.LayoutParams(MATCH, MATCH))

        root.addView(controls, FrameLayout.LayoutParams(MATCH, MATCH))
        buildTopBar()
        buildCenter()
        buildBottom()

        root.addView(info.root, FrameLayout.LayoutParams(a.dp(250), WRAP, Gravity.TOP or Gravity.END).apply {
            setMargins(0, a.dp(64), a.dp(72), 0)
        })
        info.root.visibility = View.GONE

        hud.apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(a.dp(18), a.dp(10), a.dp(18), a.dp(10))
            background = shape(Color.argb(190, 0, 0, 0), a.dpf(22f))
        }
        hud.addView(hudIcon)
        hud.addView(hudText)
        val hudBar = LinearLayout(a).apply { background = shape(Color.argb(90, 255, 255, 255), a.dpf(2f)) }
        hudFill.background = shape(Theme.accent, a.dpf(2f))
        hudBar.addView(hudFill, lin(0, a.dp(4), 50f))
        hudBar.addView(hudRest, lin(0, a.dp(4), 50f))
        hud.addView(hudBar, lin(a.dp(100), a.dp(4)).apply { setMargins(0, a.dp(8), 0, 0) })
        root.addView(hud, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.CENTER))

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
        bar.addView(a.iconButton("⏮") { a.previousMedia() })
        bar.addView(a.iconButton("⏭") { a.nextMedia() })
        bar.addView(a.iconButton("♪") { a.audioOnly() })
        bar.addView(a.iconButton("CC", 15f) { a.tracks(C.TRACK_TYPE_TEXT) })
        bar.addView(a.iconButton("ⓘ") { setInfoVisible(info.root.visibility != View.VISIBLE) })
        bar.addView(a.iconButton("⚙") { a.showPlayerSettings() })
        controls.addView(bar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
    }

    private fun buildSliders() {
        brightness.onChange = { v ->
            brightValue = v.coerceAtLeast(0.01f)
            setBrightness(brightValue)
        }
        volumeSlider.onChange = { v ->
            volumeValue = v
            setVolume(v)
        }
        fun column(glyph: TextView, pct: TextView, slider: VerticalSlider, gravity: Int, marginStart: Int, marginEnd: Int) {
            val box = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                this.gravity = Gravity.CENTER_HORIZONTAL
            }
            glyph.apply {
                this.gravity = Gravity.CENTER
                minWidth = a.dp(44)
                minHeight = a.dp(36)
                isClickable = true
            }
            box.addView(glyph)
            box.addView(slider, lin(a.dp(36), a.dp(130)))
            box.addView(pct)
            controls.addView(box, FrameLayout.LayoutParams(WRAP, WRAP, gravity).apply { setMargins(marginStart, 0, marginEnd, 0) })
        }
        val sun = a.label("☀", 18f, Color.WHITE).apply {
            setOnClickListener {
                val params = a.window.attributes
                params.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                a.window.attributes = params
                brightValue = currentBrightness()
                brightness.value = brightValue
                brightnessPct.text = "${(brightValue * 100).roundToInt()}%"
                flash("Auto brightness")
            }
        }
        val speaker = a.label("🔊", 18f, Color.WHITE).apply {
            setOnClickListener {
                if (volumeValue > 0f) {
                    lastVolume = volumeValue
                    volumeValue = 0f
                } else {
                    volumeValue = lastVolume.coerceAtLeast(0.2f)
                }
                setVolume(volumeValue)
                text = if (volumeValue <= 0f) "🔇" else "🔊"
            }
        }
        column(sun, brightnessPct, brightness, Gravity.START or Gravity.CENTER_VERTICAL, a.dp(14), 0)
        column(speaker, volumePct, volumeSlider, Gravity.END or Gravity.CENTER_VERTICAL, 0, a.dp(14))
    }

    private fun currentBrightness(): Float {
        val b = a.window.attributes.screenBrightness
        if (b >= 0f) return b
        return try {
            Settings.System.getInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        } catch (e: Exception) {
            0.5f
        }
    }

    private fun setBrightness(v: Float) {
        val value = v.coerceIn(0.01f, 1f)
        val params = a.window.attributes
        params.screenBrightness = value
        a.window.attributes = params
        brightness.value = value
        brightnessPct.text = "${(value * 100).roundToInt()}%"
    }

    private fun currentVolume(): Float {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / max
    }

    private fun setVolume(v: Float) {
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, (v * max).roundToInt(), 0)
        volumeSlider.value = v
        volumePct.text = "${(v * 100).roundToInt()}%"
    }

    private fun showHud(glyph: String, fraction: Float) {
        showHudText(glyph, "${(fraction * 100).roundToInt()}%", null)
        setHudBar(fraction)
    }

    private fun showHudText(glyph: String, text: String, subtitle: String?) {
        hudIcon.text = glyph
        hudText.text = if (subtitle == null) text else "$text  ($subtitle)"
        if (subtitle != null) setHudBar(if (a.player.duration > 0) seekTarget.toFloat() / a.player.duration else 0f)
        if (hud.visibility != View.VISIBLE) { hud.alpha = 0f; hud.scaleX = .9f; hud.scaleY = .9f; hud.visibility = View.VISIBLE; hud.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start() }
        handler.removeCallbacks(hideHud)
    }

    private fun setHudBar(fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        (hudFill.layoutParams as LinearLayout.LayoutParams).weight = f * 100f + 0.01f
        (hudRest.layoutParams as LinearLayout.LayoutParams).weight = (1f - f) * 100f + 0.01f
        (hudFill.parent as View).requestLayout()
    }

    private fun endGesture() {
        if (gestureMode == 3) a.player.seekTo(seekTarget)
        if (gestureMode != 0) {
            handler.removeCallbacks(hideHud)
            handler.postDelayed(hideHud, 700)
        }
        gestureMode = 0
    }

    private fun buildCenter() {
        val row = LinearLayout(a).apply { gravity = Gravity.CENTER }
        row.addView(a.iconButton("↶", 16f) { seekBy(-a.prefs.getInt("seek_seconds", 10)*1000L, "Backward") }, lin(a.dp(56), a.dp(56)))
        playPause.apply {
            gravity = Gravity.CENTER
            background = shape(Color.argb(150, 0, 0, 0), a.dpf(40f), Theme.accent, a.dp(3))
            isClickable = true
            setOnClickListener { togglePlay() }
        }
        row.addView(playPause, lin(a.dp(72), a.dp(72)).apply { setMargins(a.dp(28), 0, a.dp(28), 0) })
        row.addView(a.iconButton("↷", 16f) { seekBy(a.prefs.getInt("seek_seconds", 10)*1000L, "Forward") }, lin(a.dp(56), a.dp(56)))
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
        tools.addView(a.iconButton("⛶", 20f) { flash(cycleScreenMode()) })
        tools.addView(a.iconButton("↻", 22f) { rotate() })
        bottom.addView(tools)
        controls.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
    }

    fun onShow(showInfo: Boolean) {
        title.text = a.titleFor(a.current)
        locked = false
        unlock.visibility = View.GONE
        setInfoVisible(showInfo)
        brightValue = currentBrightness()
        brightness.value = brightValue
        brightnessPct.text = "${(brightValue * 100).roundToInt()}%"
        syncVolume(force = true)
        applyPrefs()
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

    private val screenModes = listOf("Fit to screen", "Stretch to fill", "Zoom (crop)")

    fun cycleScreenMode(): String {
        val next = (a.prefs.getInt("screen_mode", 0) + 1) % screenModes.size
        a.prefs.edit().putInt("screen_mode", next).apply()
        applyPrefs()
        return screenModes[next]
    }

    /** Applies saved screen mode and subtitle text style to the player view. */
    fun applyPrefs() {
        val modes = intArrayOf(AspectRatioFrameLayout.RESIZE_MODE_FIT, AspectRatioFrameLayout.RESIZE_MODE_FILL, AspectRatioFrameLayout.RESIZE_MODE_ZOOM)
        video.resizeMode = modes[a.prefs.getInt("screen_mode", 0).coerceIn(0, 2)]
        val sizes = floatArrayOf(14f, 18f, 22f, 28f)
        val colors = intArrayOf(Color.WHITE, Color.YELLOW, Color.CYAN, Color.GREEN)
        val size = sizes[a.prefs.getInt("sub_size", 1).coerceIn(0, 3)]
        val fg = colors[a.prefs.getInt("sub_color", 0).coerceIn(0, 3)]
        val bg = if (a.prefs.getBoolean("sub_bg", false)) Color.argb(170, 0, 0, 0) else Color.TRANSPARENT
        video.subtitleView?.apply {
            setApplyEmbeddedStyles(false)
            setApplyEmbeddedFontSizes(false)
            setStyle(CaptionStyleCompat(fg, bg, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, null))
            setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        }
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
        handler.postDelayed(hideControls, 5000)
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
        if (force || abs(v - volumeSlider.value) > 0.08f) {
            volumeSlider.value = v
            volumeValue = v
            volumePct.text = "${(v * 100).roundToInt()}%"
        }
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
