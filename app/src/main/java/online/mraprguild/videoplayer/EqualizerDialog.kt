package online.mraprguild.videoplayer

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.media3.common.util.UnstableApi

/**
 * Equalizer card from the showcase design: ON/OFF pill, preset chips and one vertical slider per band.
 * It drives android.media.audiofx.Equalizer, so the number of bands (and their frequencies) is whatever the device reports.
 */
@UnstableApi
class EqualizerDialog(private val a: MainActivity) {
    private val presets = listOf("Flat", "Music", "Cinema", "Bass", "Vocal", "Custom")

    fun show() {
        val eq = a.equalizerOrNull() ?: return
        val min = eq.bandLevelRange[0].toInt()
        val max = eq.bandLevelRange[1].toInt()
        val bands = eq.numberOfBands.toInt()
        val sliders = ArrayList<VerticalSlider>()
        val chips = ArrayList<TextView>()
        var selected = if ((0 until bands).all { eq.getBandLevel(it.toShort()).toInt() == 0 }) 0 else presets.lastIndex

        fun styleChips() {
            chips.forEachIndexed { i, chip ->
                chip.background = if (i == selected) shape(Theme.accent, a.dpf(16f)) else shape(Theme.surfaceHi, a.dpf(16f))
                chip.setTextColor(if (i == selected) Color.WHITE else Theme.muted)
            }
        }

        fun applyPreset(name: String) {
            for (i in 0 until bands) {
                val t = if (bands == 1) 0.5 else i / (bands - 1.0)
                val f = PlaybackMath.presetCurve(name, t).coerceIn(-1.0, 1.0)
                val level = if (f >= 0) (f * max).toInt() else (f * -min).toInt()
                val clamped = level.coerceIn(min, max)
                runCatching { eq.setBandLevel(i.toShort(), clamped.toShort()) }
                sliders[i].value = (clamped - min).toFloat() / (max - min)
            }
        }

        val card = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(16), a.dp(14), a.dp(16), a.dp(16))
            background = shape(Theme.surface, a.dpf(20f), withAlpha(Theme.accent, 120), a.dp(1))
        }

        val header = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(a.label("Audio Equalizer", 17f, Color.WHITE, true), lin(0, WRAP, 1f))
        val pill = a.label(if (eq.enabled) "ON" else "OFF", 12f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(a.dp(16), a.dp(6), a.dp(16), a.dp(6))
            background = shape(if (eq.enabled) Theme.accent else Theme.surfaceHi, a.dpf(16f))
            isClickable = true
            setOnClickListener {
                val on = !eq.enabled
                eq.enabled = on
                text = if (on) "ON" else "OFF"
                background = shape(if (on) Theme.accent else Theme.surfaceHi, a.dpf(16f))
            }
        }
        header.addView(pill)
        card.addView(header)

        val presetRow = LinearLayout(a).apply { setPadding(0, a.dp(10), 0, a.dp(6)) }
        presets.forEachIndexed { index, name ->
            val chip = a.label(name, 12f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                setPadding(a.dp(14), a.dp(7), a.dp(14), a.dp(7))
                isClickable = true
                setOnClickListener {
                    selected = index
                    if (name != "Custom") applyPreset(name)
                    styleChips()
                }
            }
            chips.add(chip)
            presetRow.addView(chip, lin(WRAP, WRAP).apply { setMargins(0, 0, a.dp(8), 0) })
        }
        card.addView(HorizontalScrollView(a).apply {
            isHorizontalScrollBarEnabled = false
            addView(presetRow)
        })

        val bandRow = LinearLayout(a).apply { setPadding(0, a.dp(8), 0, 0) }
        for (i in 0 until bands) {
            val column = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            val slider = VerticalSlider(a).apply {
                value = (eq.getBandLevel(i.toShort()).toInt() - min).toFloat() / (max - min)
                onChange = { v ->
                    val level = (min + v * (max - min)).toInt().coerceIn(min, max)
                    runCatching { eq.setBandLevel(i.toShort(), level.toShort()) }
                    selected = presets.lastIndex
                    styleChips()
                }
            }
            sliders.add(slider)
            column.addView(slider, lin(a.dp(36), a.dp(150)))
            column.addView(a.label(PlaybackMath.frequency(eq.getCenterFreq(i.toShort()) / 1000), 11f, Theme.muted))
            bandRow.addView(column, lin(0, WRAP, 1f))
        }
        card.addView(bandRow)
        styleChips()

        val wrap = FrameLayout(a).apply {
            setPadding(a.dp(12), a.dp(12), a.dp(12), a.dp(12))
            addView(ScrollView(a).apply { addView(card) })
        }
        Dialog(a).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(wrap)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            show()
        }
    }
}
