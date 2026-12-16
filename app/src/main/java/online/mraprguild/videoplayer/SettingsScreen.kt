package online.mraprguild.videoplayer

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi

/** Grouped settings list. Every row opens a short menu of actions that really exist in the app. */
@UnstableApi
class SettingsScreen(private val a: MainActivity) {
    private class Row(val glyph: String, val title: String, val subtitle: String, val open: () -> Unit)

    fun build(): View {
        val root = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = screenBackground()
        }
        val top = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(a.dp(8), a.dp(12), a.dp(8), a.dp(8))
        }
        top.addView(a.iconButton("←") { a.showHome() })
        top.addView(a.label("Settings", 20f, Color.WHITE, true), lin(0, WRAP, 1f))
        root.addView(top)

        val rows = listOf(
            Row("⚙", "Player settings", "Gestures, Screen mode, Subtitle text, Speed") { a.showPlayerSettings() },
            Row("▶", "Playback", "Speed, Sleep timer, Resume") {
                a.menu(
                    "Playback",
                    listOf(
                        "Playback speed" to { a.speed() },
                        "Sleep timer" to { a.sleep() },
                        "Resume last video" to { a.resumeLast() },
                        "Recent media" to { a.showHistory() },
                    )
                )
            },
            Row("♪", "Audio", "Equalizer, Bass boost, Audio only") {
                a.menu(
                    "Audio",
                    listOf(
                        "Equalizer" to { a.showEqualizer() },
                        "Bass boost" to { a.bass() },
                        "Audio only (hide video)" to { a.audioOnly() },
                        "Playback volume" to { a.volume() },
                        "Audio tracks" to { a.tracks(C.TRACK_TYPE_AUDIO) },
                    )
                )
            },
            Row("▣", "Video", "Quality, Picture-in-picture") {
                a.menu(
                    "Video",
                    listOf(
                        "Video quality" to { a.tracks(C.TRACK_TYPE_VIDEO) },
                        "Picture-in-picture" to { a.enterPip() },
                    )
                )
            },
            Row("CC", "Subtitles", "Tracks, External file") {
                a.menu(
                    "Subtitles",
                    listOf(
                        "Subtitle track" to { a.tracks(C.TRACK_TYPE_TEXT) },
                        "Load external subtitle (SRT / ASS / VTT)" to { a.pickSubtitle() },
                    )
                )
            },
            Row("☝", "Gestures", "Brightness, Volume, Seek, Double-tap") { a.showPlayerSettings() },
            Row("▭", "Display", "Fit / Zoom, Orientation") {
                a.menu(
                    "Display",
                    listOf(
                        "Screen mode (fit / stretch / zoom)" to { a.toggleFit() },
                        "Playback information" to { a.showInfo() },
                    )
                )
            },
            Row("☰", "Library", "Scan, Folders, Permissions") {
                a.menu(
                    "Library",
                    listOf(
                        "Import device media" to { a.requestLibrary() },
                        "Refresh library" to { a.refreshLibrary() },
                        "Browse files…" to { a.browse() },
                        "Android app settings" to {
                            a.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.packageName)))
                        },
                    )
                )
            },
            Row("◎", "Online & Network", "HLS, DASH, RTSP (HTTPS only)") { a.askStream() },
            Row("♥", "Theme & Interface", "5 design styles, 30 accent colours") { a.theme() },
            Row("ⓘ", "About & Features", "Engine, formats, supported features") { a.showAbout() },
            Row("✱", "Advanced", "Info, Sleep timer, App settings") {
                a.menu(
                    "Advanced",
                    listOf(
                        "Playback information" to { a.showInfo() },
                        "Sleep timer" to { a.sleep() },
                        "Android app settings" to {
                            a.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.packageName)))
                        },
                    )
                )
            },
        )

        val list = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(12), a.dp(4), a.dp(12), a.dp(12))
        }
        rows.forEach { list.addView(rowView(it), lin(MATCH, WRAP).apply { setMargins(0, a.dp(4), 0, a.dp(4)) }) }
        root.addView(ScrollView(a).apply { addView(list) }, lin(MATCH, 0, 1f))
        root.addView(bottomNav(a, 4))
        return root
    }

    private fun rowView(row: Row): View {
        val view = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12))
            background = shape(Theme.surface, a.dpf(16f))
            isClickable = true
            isFocusable = true
            setOnClickListener { row.open() }
        }
        view.addView(a.label(row.glyph, 16f, Theme.accent, true).apply {
            gravity = Gravity.CENTER
            background = shape(withAlpha(Theme.accent, 40), a.dpf(12f))
        }, lin(a.dp(44), a.dp(44)))
        val texts = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(14), 0, a.dp(8), 0)
        }
        texts.addView(a.label(row.title, 15f, Color.WHITE, true))
        texts.addView(a.label(row.subtitle, 12f, Theme.muted).apply { setPadding(0, a.dp(2), 0, 0) })
        view.addView(texts, lin(0, WRAP, 1f))
        view.addView(a.label("›", 22f, Theme.muted))
        return view
    }
}
