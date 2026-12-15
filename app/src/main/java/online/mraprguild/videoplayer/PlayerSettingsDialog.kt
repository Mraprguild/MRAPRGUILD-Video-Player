package online.mraprguild.videoplayer

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import kotlin.math.abs

/** One panel with every player option: speed, screen mode, subtitle text, gesture switches and quick actions. */
@UnstableApi
class PlayerSettingsDialog(private val a: MainActivity) {
    private lateinit var dialog: Dialog

    fun show() {
        val card = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(16))
            background = shape(Theme.surface, a.dpf(20f), withAlpha(Theme.accent, 120), a.dp(1))
        }
        val header = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(a.label("Player Settings", 18f, Color.WHITE, true), lin(0, WRAP, 1f))
        header.addView(a.iconButton("✕") { dialog.dismiss() })
        card.addView(header)

        // Playback speed
        card.addView(section("Playback speed"))
        val speeds = floatArrayOf(.25f, .5f, .75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f)
        val speedIndex = speeds.indexOfFirst { abs(it - a.player.playbackParameters.speed) < 0.01f }
        card.addView(choice(speeds.map { "${it}x" }, speedIndex, 5) { a.player.setPlaybackSpeed(speeds[it]) })

        card.addView(section("Volume boost (above 100 %)"))
        card.addView(choice(listOf("Off", "+3 dB", "+6 dB", "+9 dB"), a.prefs.getInt("boost", 0), 4) { a.setBoost(it) })

        card.addView(section("Repeat"))
        card.addView(choice(listOf("Off", "Repeat this video"), if (a.prefs.getBoolean("repeat", false)) 1 else 0, 2) {
            a.setFlag("repeat", it == 1)
            a.applyRepeat()
        })

        // Screen mode
        card.addView(section("Video screen"))
        card.addView(choice(listOf("Fit", "Stretch", "Zoom"), a.prefs.getInt("screen_mode", 0), 3) { a.setScreenMode(it) })

        // Subtitle text
        card.addView(section("Subtitle text size"))
        card.addView(choice(listOf("Small", "Medium", "Large", "Extra"), a.prefs.getInt("sub_size", 1), 4) {
            a.prefs.edit().putInt("sub_size", it).apply()
            a.refreshPlayerPrefs()
        })
        card.addView(section("Subtitle colour"))
        card.addView(choice(listOf("White", "Yellow", "Cyan", "Green"), a.prefs.getInt("sub_color", 0), 4) {
            a.prefs.edit().putInt("sub_color", it).apply()
            a.refreshPlayerPrefs()
        })
        card.addView(section("Subtitle background"))
        card.addView(choice(listOf("Off", "Dark box"), if (a.prefs.getBoolean("sub_bg", false)) 1 else 0, 2) {
            a.setFlag("sub_bg", it == 1)
            a.refreshPlayerPrefs()
        })

        // Gestures
        card.addView(section("Touch gestures (tap to switch on / off)"))
        card.addView(switches(listOf(
            "Left swipe: brightness" to "g_bright",
            "Right swipe: volume" to "g_volume",
            "Swipe: seek" to "g_seek",
            "Double-tap: ±10 s" to "g_double",
            "Pinch: zoom" to "g_pinch",
            "Hold: 2× speed" to "g_long",
        )))

        // Quick actions
        card.addView(section("More"))
        val actions = listOf<Pair<String, () -> Unit>>(
            "Playback engine" to { a.chooseEngine() },
            "Repeat" to { a.repeatMode() },
            "Quick seek" to { a.seekInterval() },
            "Media details" to { a.mediaDetails() },
            "Audio track" to { a.tracks(C.TRACK_TYPE_AUDIO) },
            "Subtitle track" to { a.tracks(C.TRACK_TYPE_TEXT) },
            "Video quality" to { a.tracks(C.TRACK_TYPE_VIDEO) },
            "External subtitle" to { a.pickSubtitle() },
            "Equalizer" to { a.showEqualizer() },
            "Sleep timer" to { a.sleep() },
            "Picture-in-picture" to { a.enterPip() },
            "Playback info" to { a.showInfo() },
            "Media details" to { a.showMediaDetails() },
            "About" to { a.showAbout() },
            "Design style" to { a.designStyle() },
        )
        card.addView(grid(actions.map { it.first }, 3) { index ->
            dialog.dismiss()
            actions[index].second()
        }.first.also { column ->
            // quick actions are plain buttons, not a selection
            for (r in 0 until column.childCount) {
                val row = column.getChildAt(r) as LinearLayout
                for (c in 0 until row.childCount) (row.getChildAt(c) as? TextView)?.background = shape(Theme.surfaceHi, a.dpf(12f))
            }
        })

        val wrap = FrameLayout(a).apply {
            setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12))
            addView(ScrollView(a).apply { addView(card) })
        }
        dialog = Dialog(a).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(wrap)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            show()
        }
    }

    private fun section(title: String): TextView =
        a.label(title, 12f, Theme.muted, true).apply { setPadding(0, a.dp(14), 0, a.dp(6)) }

    private fun chip(text: String): TextView =
        a.label(text, 12f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(a.dp(6), a.dp(9), a.dp(6), a.dp(9))
            isClickable = true
            isFocusable = true
        }

    /** Rows of equal-width chips; a click calls [onClick] with the chip index. */
    private fun grid(items: List<String>, perRow: Int, onClick: (Int) -> Unit): Pair<LinearLayout, List<TextView>> {
        val column = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        val chips = ArrayList<TextView>()
        items.chunked(perRow).forEachIndexed { rowIndex, rowItems ->
            val row = LinearLayout(a)
            for (i in 0 until perRow) {
                if (i < rowItems.size) {
                    val index = rowIndex * perRow + i
                    val c = chip(rowItems[i]).apply { setOnClickListener { onClick(index) } }
                    chips.add(c)
                    row.addView(c, lin(0, WRAP, 1f).apply { setMargins(a.dp(3), a.dp(3), a.dp(3), a.dp(3)) })
                } else {
                    row.addView(View(a), lin(0, 0, 1f))
                }
            }
            column.addView(row)
        }
        return column to chips
    }

    private fun choice(items: List<String>, selected: Int, perRow: Int, onPick: (Int) -> Unit): View {
        var current = selected
        lateinit var chips: List<TextView>
        fun style() {
            chips.forEachIndexed { i, c ->
                c.background = if (i == current) shape(Theme.accent, a.dpf(12f)) else shape(Theme.surfaceHi, a.dpf(12f))
                c.setTextColor(if (i == current) Color.WHITE else Theme.muted)
            }
        }
        val (view, made) = grid(items, perRow) { index ->
            current = index
            style()
            onPick(index)
        }
        chips = made
        style()
        return view
    }

    private fun switches(items: List<Pair<String, String>>): View {
        lateinit var chips: List<TextView>
        fun style() {
            chips.forEachIndexed { i, c ->
                val on = a.flag(items[i].second)
                c.text = (if (on) "✓ " else "✗ ") + items[i].first
                c.background = if (on) shape(Theme.accent, a.dpf(12f)) else shape(Theme.surfaceHi, a.dpf(12f))
                c.setTextColor(if (on) Color.WHITE else Theme.muted)
            }
        }
        val (view, made) = grid(items.map { it.first }, 2) { index ->
            val key = items[index].second
            a.setFlag(key, !a.flag(key))
            style()
        }
        chips = made
        style()
        return view
    }
}
