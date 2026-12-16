package online.mraprguild.videoplayer

import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import java.util.concurrent.Executors

/**
 * Single-activity host. Screens (Splash, Home, List, Settings, Player) are plain views swapped into [content];
 * all playback state lives here so it survives screen changes.
 */
@UnstableApi
class MainActivity : ComponentActivity() {
    private enum class Screen { SPLASH, HOME, LIST, SETTINGS, PLAYER }

    lateinit var player: ExoPlayer
        private set
    val prefs by lazy { getSharedPreferences("playback", MODE_PRIVATE) }

    var current: Uri? = null
        private set
    var bandwidth = 0L
        private set
    var decoder = ""
        private set
    var videos: List<MediaEntry> = emptyList()
        private set
    var audios: List<MediaEntry> = emptyList()
        private set
    var loading = false
        private set

    val gesturesEnabled: Boolean get() = prefs.getBoolean("gestures", true)
    fun flag(key: String, default: Boolean = true): Boolean = prefs.getBoolean(key, default)
    fun setFlag(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
    val favorites: Set<String> get() = prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var content: FrameLayout
    private lateinit var playerScreen: PlayerScreen
    private var splash: SplashScreen? = null
    private var listScreen: ListScreen? = null
    private var screen = Screen.SPLASH
    private var lastShown: () -> Unit = { showHome() }
    private var subtitle: Uri? = null
    private var eq: Equalizer? = null
    private var bassEffect: BassBoost? = null
    private var boostEffect: android.media.audiofx.LoudnessEnhancer? = null
    private var fallbackDialog: android.app.Dialog? = null
    private var fallbackPlayer: org.videolan.libvlc.MediaPlayer? = null
    private var fallbackAttempted = false

    private fun startFallback(uri: Uri, position: Long): Boolean {
        if (fallbackAttempted || isFinishing || isDestroyed) return false
        fallbackAttempted = true
        var core: org.videolan.libvlc.LibVLC? = null
        var engine: org.videolan.libvlc.MediaPlayer? = null
        var dialog: android.app.Dialog? = null
        try {
            player.pause()
            core = org.videolan.libvlc.LibVLC(this, arrayListOf<String>())
            val vlc = org.videolan.libvlc.MediaPlayer(core)
            engine = vlc
            val layout = org.videolan.libvlc.util.VLCVideoLayout(this)
            val panel = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
            panel.addView(label("LibVLC • "+titleFor(uri), 16f, Color.WHITE, true))
            panel.addView(layout, lin(MATCH, 0, 1f))
            val controls = android.widget.LinearLayout(this)
            val timeline = SeekBar(this).apply { max = 1000 }
            val status = label("Opening secondary engine…", 12f, Color.WHITE)
            panel.addView(status)
            panel.addView(timeline)
            val d = android.app.Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen)
            dialog = d
            controls.addView(iconButton("←") { d.dismiss() })
            controls.addView(iconButton("−10") { vlc.time = (vlc.time - 10000).coerceAtLeast(0) })
            controls.addView(iconButton("▶/Ⅱ") { if (vlc.isPlaying) vlc.pause() else vlc.play() })
            controls.addView(iconButton("+10") { if (vlc.length > 0) vlc.time = (vlc.time + 10000).coerceAtMost(vlc.length) })
            panel.addView(controls)
            d.setContentView(panel)
            val lib = core
            var closed = false
            var pendingSeek = position.coerceAtLeast(0)
            var dragging = false
            val tick = object : Runnable {
                override fun run() {
                    if (closed) return
                    val length = vlc.length
                    val time = vlc.time.coerceAtLeast(0)
                    if (!dragging && length > 0) timeline.progress = (time.toDouble() / length * 1000).toInt().coerceIn(0,1000)
                    status.text = "LibVLC  •  "+PlaybackMath.time(time)+" / "+PlaybackMath.time(length)
                    handler.postDelayed(this, 500)
                }
            }
            timeline.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(bar: SeekBar) { dragging = true }
                override fun onStopTrackingTouch(bar: SeekBar) { if (vlc.length > 0) vlc.time = vlc.length * bar.progress / 1000; dragging = false }
            })
            d.setOnDismissListener {
                if (!closed) {
                    closed = true
                    handler.removeCallbacks(tick)
                    prefs.edit().putString("last",uri.toString()).putLong("pos:$uri",vlc.time.coerceAtLeast(0)).putLong("dur:$uri",vlc.length.coerceAtLeast(0)).apply()
                    vlc.setEventListener(null)
                    vlc.stop()
                    vlc.detachViews()
                    vlc.release()
                    lib.release()
                    fallbackPlayer = null
                    fallbackDialog = null
                    if (!isFinishing && !isDestroyed) leavePlayer()
                }
            }
            vlc.setEventListener { event ->
                runOnUiThread {
                    if (!closed) when (event.type) {
                        org.videolan.libvlc.MediaPlayer.Event.Playing -> { if (pendingSeek > 0 && vlc.isSeekable) { vlc.time = pendingSeek; pendingSeek = 0 } }
                        org.videolan.libvlc.MediaPlayer.Event.EncounteredError -> { toast("LibVLC could not play this media"); d.dismiss() }
                        else -> {}
                    }
                }
            }
            fallbackDialog = d
            fallbackPlayer = vlc
            d.show()
            vlc.attachViews(layout, null, false, false)
            val media = org.videolan.libvlc.Media(lib, uri)
            try { vlc.media = media } finally { media.release() }
            vlc.play()
            handler.post(tick)
            return true
        } catch (e: Exception) {
            if (dialog?.isShowing == true) dialog.dismiss() else {
                runCatching { engine?.release() }
                runCatching { core?.release() }
            }
            fallbackDialog = null
            fallbackPlayer = null
            return false
        } catch (e: LinkageError) {
            runCatching { engine?.release() }
            runCatching { core?.release() }
            return false
        }
    }

    private var generation = 0
    private val stopPlayback = Runnable { player.pause() }

    private val picker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            open(it, displayName(it))
        }
    }
    private val subPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            subtitle = it
            current?.let { source -> load(source, player.currentPosition) }
        }
    }
    private val permissionRequest = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refreshLibrary() }

    // ---------------------------------------------------------------- lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val style = prefs.getInt("style", 0).coerceIn(0, Theme.styles.lastIndex)
        Theme.applyStyle(style)
        Theme.accent = prefs.getInt("accent", Theme.styles[style].accent)
        buildPlayer()
        content = FrameLayout(this).apply { setBackgroundColor(Theme.bg) }
        setContentView(content)
        playerScreen = PlayerScreen(this)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when (screen) {
                    Screen.PLAYER -> playerScreen.back()
                    Screen.LIST, Screen.SETTINGS -> showHome()
                    else -> finish()
                }
            }
        })

        val incoming = intent.data
        if (incoming != null) {
            lastShown = { showHome() }
            open(incoming, displayName(incoming))
            refreshLibrary()
        } else {
            showSplash()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.data?.let { open(it, displayName(it)) }
    }

    override fun onResume() {
        super.onResume()
        if (screen == Screen.HOME || screen == Screen.LIST || screen == Screen.SETTINGS) refreshLibrary()
    }

    override fun onStop() {
        super.onStop()
        fallbackPlayer?.pause()
        save()
        if (Build.VERSION.SDK_INT < 24 || !isInPictureInPictureMode) player.pause()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (screen == Screen.PLAYER) playerScreen.setPip(isInPictureInPictureMode)
    }

    override fun onDestroy() {
        fallbackDialog?.dismiss()
        handler.removeCallbacksAndMessages(null)
        splash?.cancel()
        playerScreen.onHide()
        executor.shutdownNow()
        save()
        releaseEffects()
        player.release()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- player

    private fun buildPlayer() {
        player = ExoPlayer.Builder(this).build()
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onBandwidthEstimate(eventTime: AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) {
                bandwidth = bitrateEstimate
            }

            override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                decoder = decoderName
            }
        })
        player.setAudioAttributes(AudioAttributes.DEFAULT, true)
        applyRepeat()
        player.setHandleAudioBecomingNoisy(true)
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (isFinishing || fallbackPlayer != null) return
                val uri = current
                if (uri != null && error.errorCode in 3000..4999 && startFallback(uri, player.currentPosition)) return
                AlertDialog.Builder(this@MainActivity, R.style.CinemaDialog)
                    .setTitle("Playback unavailable")
                    .setMessage(error.errorCodeName)
                    .setPositiveButton("Retry") { _, _ -> player.prepare(); player.play() }
                    .setNegativeButton("Close", null)
                    .show()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                content.keepScreenOn = isPlaying
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                releaseEffects()
                applyBoost()
            }
        })
    }

    private fun releaseEffects() {
        boostEffect?.release()
        boostEffect = null
        eq?.release()
        eq = null
        bassEffect?.release()
        bassEffect = null
    }

    fun open(uri: Uri, name: String? = null) {
        fallbackDialog?.dismiss()
        save()
        fallbackAttempted = false
        bandwidth = 0
        decoder = ""
        subtitle = null
        current = uri
        name?.let { prefs.edit().putString("name:$uri", it).apply() }
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
            .build()
        remember(uri)
        val saved = prefs.getLong("pos:$uri", 0)
        val duration = prefs.getLong("dur:$uri", 0)
        load(uri, if (duration > 0 && saved > duration * 0.95) 0 else saved)
        showPlayer()
    }

    fun play(uri: Uri, name: String) = open(uri, name)

    private fun load(uri: Uri, position: Long) {
        val item = MediaItem.Builder().setUri(uri)
        subtitle?.let {
            val mime = when ((displayName(it) ?: it.toString()).substringAfterLast('.').lowercase()) {
                "vtt" -> MimeTypes.TEXT_VTT
                "ass", "ssa" -> MimeTypes.TEXT_SSA
                else -> MimeTypes.APPLICATION_SUBRIP
            }
            item.setSubtitleConfigurations(
                listOf(MediaItem.SubtitleConfiguration.Builder(it).setMimeType(mime).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build())
            )
        }
        player.setMediaItem(item.build(), position.coerceAtLeast(0))
        player.prepare()
        player.play()
    }

    private fun save() {
        val uri = current ?: return
        if (fallbackPlayer != null || fallbackAttempted) return
        val duration = player.duration
        prefs.edit()
            .putString("last", uri.toString())
            .putLong("pos:$uri", player.currentPosition)
            .putLong("dur:$uri", if (duration > 0) duration else 0L)
            .apply()
    }

    fun previousMedia() {
        val items = if (audios.any { it.uri == current }) audios else videos
        val index = items.indexOfFirst { it.uri == current }
        if (index > 0) open(items[index - 1].uri) else toast("No previous media")
    }

    fun repeatMode() = menu("Repeat playback", listOf("Off" to { player.repeatMode = Player.REPEAT_MODE_OFF }, "Repeat current" to { player.repeatMode = Player.REPEAT_MODE_ONE }))

    fun seekInterval() = menu("Quick seek interval", listOf(5,10,15,30).map { seconds -> "$seconds seconds" to { prefs.edit().putInt("seek_seconds", seconds).apply() } })

    fun mediaDetails() {
        val uri = current ?: return toast("Play something first")
        val v = player.videoFormat
        val au = player.audioFormat
        val size = runCatching { contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull()
        menu("Media details", listOf("Title: "+titleFor(uri), "Duration: "+PlaybackMath.time(player.duration), "Size: "+(size?.takeIf { it >= 0 }?.let { "${it / 1048576} MB" } ?: "Unknown"), "Video: "+(v?.sampleMimeType ?: "—"), "Resolution: "+(v?.let { "${it.width} × ${it.height}" } ?: "—"), "Audio: "+(au?.sampleMimeType ?: "—")).map { it to {} })
    }

    fun nextMedia() {
        val items = if (audios.any { it.uri == current }) audios else videos
        val index = items.indexOfFirst { it.uri == current }
        if (index >= 0 && index + 1 < items.size) open(items[index + 1].uri) else toast("No next media")
    }

    fun resumeLast() {
        val last = prefs.getString("last", null)
        if (last == null) toast("Nothing to resume") else open(Uri.parse(last))
    }

    fun titleFor(uri: Uri?): String {
        if (uri == null) return ""
        return prefs.getString("name:$uri", null)?.substringBeforeLast('.')
            ?: (uri.lastPathSegment ?: "Online video").takeLast(70)
    }

    private fun displayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    // ---------------------------------------------------------------- navigation

    private fun swap(view: View) {
        content.removeAllViews()
        content.addView(view, FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun showSplash() {
        screen = Screen.SPLASH
        val s = SplashScreen(this)
        splash = s
        swap(s.build(1400))
        handler.postDelayed({
            splash?.cancel()
            splash = null
            showHome()
            refreshLibrary()
            if (!prefs.getBoolean("permissionExplained", false)) {
                prefs.edit().putBoolean("permissionExplained", true).apply()
                requestLibrary()
            }
        }, 1500L)
    }

    fun showHome() {
        screen = Screen.HOME
        listScreen = null
        lastShown = { showHome() }
        swap(HomeScreen(this).build())
    }

    fun showList(audio: Boolean, favoritesOnly: Boolean, search: Boolean = false) {
        screen = Screen.LIST
        lastShown = { showList(audio, favoritesOnly) }
        val s = ListScreen(this, audio, favoritesOnly, search)
        listScreen = s
        swap(s.build())
    }

    fun showSettings() {
        screen = Screen.SETTINGS
        listScreen = null
        lastShown = { showSettings() }
        swap(SettingsScreen(this).build())
    }

    private fun showPlayer(showInfo: Boolean = false) {
        screen = Screen.PLAYER
        listScreen = null
        swap(playerScreen.root)
        playerScreen.onShow(showInfo)
        setCinema(true)
    }

    fun leavePlayer() {
        player.pause()
        save()
        playerScreen.onHide()
        setCinema(false)
        lastShown()
    }

    @Suppress("DEPRECATION")
    private fun setCinema(on: Boolean) {
        // LAYOUT_STABLE | HIDE_NAVIGATION | FULLSCREEN | IMMERSIVE_STICKY | LAYOUT_HIDE_NAVIGATION | LAYOUT_FULLSCREEN
        window.decorView.systemUiVisibility = if (on) 5894 else 0
        requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    // ---------------------------------------------------------------- library

    private fun granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun permissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_AUDIO", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
        Build.VERSION.SDK_INT >= 33 -> arrayOf("android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_AUDIO")
        else -> arrayOf("android.permission.READ_EXTERNAL_STORAGE")
    }

    fun canRead(audio: Boolean): Boolean =
        if (Build.VERSION.SDK_INT >= 33) {
            granted(if (audio) "android.permission.READ_MEDIA_AUDIO" else "android.permission.READ_MEDIA_VIDEO") ||
                (!audio && Build.VERSION.SDK_INT >= 34 && granted("android.permission.READ_MEDIA_VISUAL_USER_SELECTED"))
        } else {
            granted("android.permission.READ_EXTERNAL_STORAGE")
        }

    fun requestLibrary() {
        val missing = permissions().filterNot { granted(it) }
        if (missing.isEmpty()) {
            refreshLibrary()
            return
        }
        AlertDialog.Builder(this, R.style.CinemaDialog)
            .setTitle("Import mobile media")
            .setMessage("Allow access to videos and audio to list and play files on your device. Files stay on your phone. You can also choose individual files without granting library access.")
            .setPositiveButton("Continue") { _, _ -> permissionRequest.launch(missing.toTypedArray()) }
            .setNegativeButton("Not now") { _, _ -> refreshLibrary() }
            .show()
    }

    fun refreshLibrary() {
        val gen = ++generation
        loading = true
        executor.execute {
            val v: List<MediaEntry> = if (canRead(false)) runCatching { MediaLibrary.load(this, false) }.getOrDefault(emptyList()) else emptyList()
            val au: List<MediaEntry> = if (canRead(true)) runCatching { MediaLibrary.load(this, true) }.getOrDefault(emptyList()) else emptyList()
            runOnUiThread {
                if (isDestroyed || gen != generation) return@runOnUiThread
                videos = v
                audios = au
                loading = false
                when (screen) {
                    Screen.HOME -> showHome()
                    Screen.LIST -> listScreen?.refresh()
                    else -> {}
                }
            }
        }
    }

    fun toggleFavorite(uri: Uri) {
        val next = favorites.toMutableSet()
        if (!next.add(uri.toString())) next.remove(uri.toString())
        prefs.edit().putStringSet("favorites", next).apply()
    }

    private fun remember(uri: Uri) {
        val old = runCatching { org.json.JSONArray(prefs.getString("history", "[]")) }.getOrDefault(org.json.JSONArray())
        val next = org.json.JSONArray().put(uri.toString())
        for (i in 0 until old.length()) {
            if (next.length() >= 30) break
            if (old.optString(i) != uri.toString()) next.put(old.optString(i))
        }
        prefs.edit().putString("history", next.toString()).apply()
    }

    fun recent(): List<Recent> {
        val array = runCatching { org.json.JSONArray(prefs.getString("history", "[]")) }.getOrDefault(org.json.JSONArray())
        return (0 until minOf(array.length(), 10))
            .map { array.optString(it) }
            .filter { it.isNotEmpty() }
            .map { url ->
                val uri = Uri.parse(url)
                Recent(uri, prefs.getString("name:$url", null) ?: uri.lastPathSegment ?: "Video", prefs.getLong("pos:$url", 0), prefs.getLong("dur:$url", 0))
            }
    }

    fun showHistory() {
        val items = recent()
        if (items.isEmpty()) {
            toast("No recent videos")
            return
        }
        menu("Continue watching", items.map { r -> r.name.substringBeforeLast('.') to { play(r.uri, r.name) } })
    }

    fun browse() = picker.launch(arrayOf("video/*", "audio/*"))
    fun pickSubtitle() = subPicker.launch(arrayOf("*/*"))

    // ---------------------------------------------------------------- dialogs and settings actions

    fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    fun menu(title: String, items: List<Pair<String, () -> Unit>>) {
        val dialog = android.app.Dialog(this)
        val card = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = shape(Theme.surface, dpf(24f))
        }
        card.addView(label(title, 22f, Color.WHITE, true))
        val descriptions = mapOf("Playback speed" to "Adjust playback tempo", "Sleep timer" to "Automatically pause playback", "Resume last video" to "Continue from saved position", "Recent media" to "Browse your playback history")
        items.forEachIndexed { index, item ->
            val row = android.widget.LinearLayout(this).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = shape(Theme.surfaceHi, dpf(14f))
                isClickable = true
                isFocusable = true
                setOnClickListener { dialog.dismiss(); item.second() }
            }
            row.addView(label(listOf("▶", "◷", "↻", "▤")[index % 4], 22f, Theme.accent, true))
            val words = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL }
            words.addView(label(item.first, 16f, Color.WHITE, true))
            descriptions[item.first]?.let { words.addView(label(it, 12f, Theme.muted)) }
            row.addView(words, lin(0, WRAP, 1f))
            row.addView(label("›", 22f, Theme.accent))
            card.addView(row, lin(MATCH, WRAP).apply { topMargin = dp(8) })
        }
        dialog.setContentView(android.widget.ScrollView(this).apply { addView(card) })
        dialog.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        dialog.show()
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * .9f).toInt().coerceAtMost(dp(560)), WRAP)
        card.alpha = 0f
        card.translationY = dp(24).toFloat()
        card.animate().alpha(1f).translationY(0f).setDuration(220).start()
    }

    fun askStream() {
        val input = EditText(this).apply {
            hint = "https://… or rtsp://…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        AlertDialog.Builder(this, R.style.CinemaDialog)
            .setTitle("Online stream")
            .setView(input)
            .setPositiveButton("Play") { _, _ ->
                val uri = Uri.parse(input.text.toString().trim())
                if (uri.scheme in listOf("https", "rtsp") && !uri.host.isNullOrBlank()) open(uri, uri.host) else toast("Use HTTPS or RTSP")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun speed() {
        val values = floatArrayOf(.25f, .5f, .75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)
        menu("Playback speed", values.map { v -> "${v}x" to { player.setPlaybackSpeed(v) } })
    }

    fun sleep() {
        val minutes = intArrayOf(0, 15, 30, 60, 90)
        menu("Sleep timer", minutes.map { m ->
            (if (m == 0) "Off" else "$m minutes") to {
                handler.removeCallbacks(stopPlayback)
                if (m > 0) handler.postDelayed(stopPlayback, m * 60_000L)
            }
        })
    }

    fun tracks(type: Int) {
        val options = mutableListOf<Pair<String, TrackSelectionOverride?>>("Auto" to null)
        player.currentTracks.groups.filter { it.type == type }.forEach { group ->
            for (i in 0 until group.length) {
                if (group.isTrackSupported(i)) {
                    val format = group.getTrackFormat(i)
                    val name = format.label ?: format.language ?: if (type == C.TRACK_TYPE_VIDEO) "${format.height}p" else "Track ${i + 1}"
                    options.add(name to TrackSelectionOverride(group.mediaTrackGroup, i))
                }
            }
        }
        if (type == C.TRACK_TYPE_TEXT) options.add("Off" to null)
        if (options.none { it.second != null }) {
            toast("No alternative tracks in this media")
            return
        }
        AlertDialog.Builder(this, R.style.CinemaDialog)
            .setTitle("Select track")
            .setItems(options.map { it.first }.toTypedArray()) { _, i ->
                val builder = player.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(type)
                    .setTrackTypeDisabled(type, options[i].first == "Off")
                options[i].second?.let { builder.addOverride(it) }
                player.trackSelectionParameters = builder.build()
            }
            .show()
    }

    fun audioOnly() {
        val disabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO)
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !disabled).build()
        toast(if (disabled) "Video enabled" else "Audio only")
    }

    fun toggleGestures() {
        val on = !gesturesEnabled
        prefs.edit().putBoolean("gestures", on).apply()
        toast("Double-tap to seek: " + if (on) "on" else "off")
    }

    fun toggleFit() {
        toast(playerScreen.cycleScreenMode())
    }

    fun setScreenMode(index: Int) {
        prefs.edit().putInt("screen_mode", index).apply()
        playerScreen.applyPrefs()
    }

    fun refreshPlayerPrefs() = playerScreen.applyPrefs()

    fun chooseEngine() = menu("Playback engine", listOf("Media3 (default)" to { current?.let { open(it) } }, "LibVLC (secondary)" to { current?.let { fallbackAttempted = false; if (!startFallback(it, player.currentPosition)) toast("LibVLC unavailable") } }))

    fun showPlayerSettings() = PlayerSettingsDialog(this).show()

    /** Volume boost above 100 % using the platform LoudnessEnhancer (0 / +3 / +6 / +9 dB). May be unsupported on some devices. */
    fun applyBoost() {
        val level = prefs.getInt("boost", 0).coerceIn(0, 3)
        if (level == 0) {
            boostEffect?.enabled = false
            return
        }
        try {
            val effect = boostEffect ?: android.media.audiofx.LoudnessEnhancer(player.audioSessionId).also { boostEffect = it }
            effect.setTargetGain(level * 300)
            effect.enabled = true
        } catch (e: Exception) {
            toast("Volume boost unavailable on this device")
        }
    }

    fun setBoost(level: Int) {
        prefs.edit().putInt("boost", level).apply()
        applyBoost()
    }

    fun applyRepeat() {
        player.repeatMode = if (prefs.getBoolean("repeat", false)) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    fun showMediaDetails() {
        val uri = current
        if (uri == null) {
            toast("No media playing")
            return
        }
        val v = player.videoFormat
        val au = player.audioFormat
        val d = player.duration
        val lines = mutableListOf<String>()
        lines += "Title: " + titleFor(uri)
        lines += "Source: " + (uri.scheme ?: "file") + (uri.host?.let { "://$it" } ?: "")
        lines += "Duration: " + if (d > 0) PlaybackMath.time(d) else "Live / unknown"
        if (v != null) {
            lines += "Video: ${v.width} × ${v.height}" + (PlaybackMath.quality(v.width, v.height)?.let { " ($it)" } ?: "")
            if (v.frameRate > 0f) lines += "Frame rate: ${Math.round(v.frameRate)} fps"
            lines += "Video format: " + (v.sampleMimeType?.substringAfter('/')?.uppercase() ?: "—")
            if (v.bitrate > 0) lines += "Video bitrate: " + PlaybackMath.bandwidth(v.bitrate.toLong())
        }
        if (au != null) {
            lines += "Audio: " + PlaybackMath.audioCodec(au.sampleMimeType) + " • " + PlaybackMath.channels(au.channelCount) + " • ${au.sampleRate} Hz"
        }
        if (decoder.isNotEmpty()) lines += "Decoder: $decoder"
        lines += "Network estimate: " + PlaybackMath.bandwidth(bandwidth)
        AlertDialog.Builder(this, R.style.CinemaDialog)
            .setTitle("Media details")
            .setMessage(lines.joinToString("\n"))
            .setPositiveButton("Close", null)
            .show()
    }

    fun showAbout() {
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull() ?: "—"
        val text = listOf(
            "MRAPRGUILD Video Player Pro  v$version",
            "",
            "ENGINE",
            "AndroidX Media3 ExoPlayer 1.5.1 (default, hardware decoding where the device supports it) with VideoLAN LibVLC as an optional second engine.",
            "",
            "PLAYS",
            "Local video and audio, HTTPS and RTSP streams, HLS and DASH, SRT / ASS / VTT subtitles. Dolby, DTS and HDR output depend on your device codecs.",
            "",
            "PLAYER FEATURES",
            "• Swipe left half: brightness, right half: volume, with % readout",
            "• Swipe sideways to seek, double-tap ±10 s",
            "• Pinch to zoom, hold for 2× speed",
            "• Speed 0.25×–4×, sleep timer, repeat, resume",
            "• Volume boost up to +9 dB, equalizer, bass boost",
            "• Audio / subtitle / video track selection",
            "• Picture-in-picture, screen lock, rotate, fit / stretch / zoom",
            "• Subtitle size, colour and background",
            "• 5 design styles and 30 accent colours",
            "",
            "INSPIRED BY",
            "Gesture and zoom controls familiar from MX Player, track and boost options from VLC, hardware-accelerated HD/4K playback like KMPlayer, and library browsing like Nova Video Player. Apart from VideoLAN LibVLC, this app does not use code from those players.",
            "",
            "NOT YET BUILT",
            "Background audio service, Cast, downloads, app lock, playlists, A-B repeat.",
        ).joinToString("\n")
        AlertDialog.Builder(this, R.style.CinemaDialog).setTitle("About & Features").setMessage(text).setPositiveButton("Close", null).show()
    }

    fun showInfo() {
        if (current == null) toast("No media playing") else showPlayer(showInfo = true)
    }

    fun enterPip() {
        if (current == null) {
            toast("Play something first")
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            if (screen != Screen.PLAYER) showPlayer()
            enterPictureInPictureMode(PictureInPictureParams.Builder().build())
        } else {
            toast("Picture-in-picture is not supported on this device")
        }
    }

    fun theme() {
        menu("Theme & Interface", listOf("Design style" to { designStyle() }, "Accent colour (30)" to { accentColour() }))
    }

    fun designStyle() {
        menu("Design style", Theme.styles.mapIndexed { index, style ->
            style.name to {
                Theme.applyStyle(index)
                Theme.accent = style.accent
                prefs.edit().putInt("style", index).putInt("accent", style.accent).apply()
                content.setBackgroundColor(Theme.bg)
                lastShown()
            }
        })
    }

    fun accentColour() {
        val colors = IntArray(30) { i -> Color.HSVToColor(floatArrayOf(i * 12f, .72f, 1f)) }
        AlertDialog.Builder(this, R.style.CinemaDialog)
            .setTitle("Accent colour")
            .setItems(Array(30) { "Colour " + (it + 1) }) { _, i ->
                Theme.accent = colors[i]
                prefs.edit().putInt("accent", colors[i]).apply()
                lastShown()
            }
            .show()
    }

    // ---------------------------------------------------------------- audio effects

    fun equalizerOrNull(): Equalizer? {
        if (current == null) {
            toast("Play something first")
            return null
        }
        return try {
            eq ?: Equalizer(0, player.audioSessionId).also {
                it.enabled = true
                eq = it
            }
        } catch (e: Exception) {
            toast("Equalizer unavailable")
            null
        }
    }

    fun showEqualizer() = EqualizerDialog(this).show()

    fun bass() {
        if (current == null) {
            toast("Play something first")
            return
        }
        try {
            val effect = bassEffect ?: BassBoost(0, player.audioSessionId).also { bassEffect = it }
            if (!effect.strengthSupported) {
                toast("Bass strength unavailable")
                return
            }
            effect.enabled = true
            val bar = SeekBar(this).apply {
                max = 1000
                progress = effect.roundedStrength.toInt()
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {
                        if (user) runCatching { effect.setStrength(p.toShort()) }
                    }

                    override fun onStartTrackingTouch(s: SeekBar) {}
                    override fun onStopTrackingTouch(s: SeekBar) {}
                })
            }
            AlertDialog.Builder(this, R.style.CinemaDialog)
                .setTitle("Bass boost")
                .setView(bar)
                .setPositiveButton("Done", null)
                .setNeutralButton("Off") { _, _ -> effect.enabled = false }
                .show()
        } catch (e: Exception) {
            toast("Bass boost unavailable")
        }
    }

    fun volume() {
        val bar = SeekBar(this).apply {
            max = 100
            progress = (player.volume * 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {
                    if (user) player.volume = p / 100f
                }

                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        AlertDialog.Builder(this, R.style.CinemaDialog).setTitle("Playback volume").setView(bar).setPositiveButton("Done", null).show()
    }
}
