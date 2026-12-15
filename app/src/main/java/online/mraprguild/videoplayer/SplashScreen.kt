package online.mraprguild.videoplayer

import android.animation.ValueAnimator
import android.graphics.Color
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.media3.common.util.UnstableApi

/** Logo + animated loading bar shown for a moment at launch. */
@UnstableApi
class SplashScreen(private val a: MainActivity) {
    private var animator: ValueAnimator? = null

    fun build(durationMs: Long): View {
        val root = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = screenBackground()
            setPadding(a.dp(40), 0, a.dp(40), 0)
        }
        root.addView(ImageView(a).apply {
            setImageResource(R.drawable.logo)
            background = shape(Theme.bg, a.dpf(28f))
            clipRounded()
        }, lin(a.dp(120), a.dp(120)))

        val name = SpannableString("MRAPRGUILD").apply {
            setSpan(ForegroundColorSpan(Theme.accent), 0, 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        root.addView(a.label(name, 30f, Color.WHITE, true).apply {
            letterSpacing = 0.06f
            setPadding(0, a.dp(20), 0, 0)
        })
        root.addView(a.label("VIDEO PLAYER PRO", 14f, Color.WHITE).apply {
            letterSpacing = 0.15f
            typeface = Typeface.DEFAULT
            setPadding(0, a.dp(4), 0, a.dp(36))
        })

        val track = FrameLayout(a).apply { background = shape(Theme.surfaceHi, a.dpf(3f)) }
        val fill = View(a).apply { background = shape(Theme.accent, a.dpf(3f)) }
        track.addView(fill, FrameLayout.LayoutParams(0, a.dp(4)))
        root.addView(track, lin(a.dp(220), a.dp(4)))
        root.addView(a.label("Loading...", 12f, Theme.muted).apply { setPadding(0, a.dp(10), 0, 0) })

        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = LinearInterpolator()
            addUpdateListener {
                val params = fill.layoutParams
                params.width = (a.dp(220) * (it.animatedValue as Float)).toInt()
                fill.layoutParams = params
            }
            start()
        }
        return root
    }

    fun cancel() {
        animator?.cancel()
        animator = null
    }
}
