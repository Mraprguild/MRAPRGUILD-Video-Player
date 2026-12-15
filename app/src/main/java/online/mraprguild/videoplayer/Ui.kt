package online.mraprguild.videoplayer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

const val MATCH = -1
const val WRAP = -2

/** Colours taken from the showcase design: near-black base, red accent, purple audio tile, gold quality badges. */
object Theme {
    class Style(val name: String, val bg: Int, val glow: Int, val surface: Int, val surfaceHi: Int, val accent: Int)

    val styles = listOf(
        Style("Cinema Red", Color.rgb(10, 10, 15), Color.rgb(38, 6, 12), Color.rgb(22, 23, 32), Color.rgb(36, 37, 50), Color.rgb(255, 45, 63)),
        Style("Midnight Blue", Color.rgb(6, 10, 22), Color.rgb(8, 24, 56), Color.rgb(16, 22, 40), Color.rgb(28, 38, 66), Color.rgb(64, 156, 255)),
        Style("AMOLED Black", Color.rgb(0, 0, 0), Color.rgb(0, 0, 0), Color.rgb(14, 14, 14), Color.rgb(30, 30, 30), Color.rgb(255, 196, 61)),
        Style("Royal Purple", Color.rgb(12, 8, 22), Color.rgb(40, 12, 64), Color.rgb(24, 18, 40), Color.rgb(40, 32, 64), Color.rgb(176, 110, 255)),
        Style("Emerald", Color.rgb(5, 14, 12), Color.rgb(6, 44, 34), Color.rgb(14, 28, 26), Color.rgb(26, 46, 42), Color.rgb(44, 214, 150)),
    )

    var bg = styles[0].bg
    var glow = styles[0].glow
    var surface = styles[0].surface
    var surfaceHi = styles[0].surfaceHi

    fun applyStyle(index: Int) {
        val s = styles[index.coerceIn(0, styles.lastIndex)]
        bg = s.bg
        glow = s.glow
        surface = s.surface
        surfaceHi = s.surfaceHi
    }
    val red = Color.rgb(255, 45, 63)
    val redDark = Color.rgb(160, 12, 32)
    val purple = Color.rgb(150, 80, 245)
    val purpleDark = Color.rgb(88, 40, 178)
    val gold = Color.rgb(255, 196, 61)
    val muted = Color.rgb(154, 160, 174)
    var accent = red
}

fun Context.dp(n: Int): Int = (n * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(n: Float): Float = n * resources.displayMetrics.density

fun lin(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, weight)

fun shape(color: Int, radius: Float, stroke: Int = Color.TRANSPARENT, strokeWidth: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        if (strokeWidth > 0) setStroke(strokeWidth, stroke)
    }

fun gradientShape(from: Int, to: Int, radius: Float): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(from, to)).apply { cornerRadius = radius }

fun screenBackground(): GradientDrawable =
    GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Theme.bg, Theme.bg, Theme.glow))

fun withAlpha(color: Int, alpha: Int): Int = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

/** Clips a view to its rounded background so thumbnails get the same corners as their card. */
fun View.clipRounded() {
    outlineProvider = ViewOutlineProvider.BACKGROUND
    clipToOutline = true
}

fun Context.label(value: CharSequence, size: Float = 14f, color: Int = Color.WHITE, bold: Boolean = false): TextView =
    TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

fun Context.badge(value: String, color: Int = Theme.gold): TextView =
    label(value, 10f, color, true).apply {
        setPadding(dp(6), dp(2), dp(6), dp(2))
        background = shape(withAlpha(color, 40), dpf(4f), color, dp(1))
    }

fun Context.iconButton(glyph: String, size: Float = 20f, onClick: () -> Unit): TextView =
    label(glyph, size).apply {
        gravity = Gravity.CENTER
        minWidth = dp(44)
        minHeight = dp(44)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

fun Context.searchField(hint: String, onText: (String) -> Unit): EditText =
    EditText(this).apply {
        this.hint = hint
        setSingleLine(true)
        setTextColor(Color.WHITE)
        setHintTextColor(Theme.muted)
        textSize = 15f
        setPadding(dp(14), dp(10), dp(14), dp(10))
        background = shape(Theme.surface, dpf(14f))
        addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { onText(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
    }

/** Thin horizontal progress bar (0..100) used for resume progress and the splash loader. */
fun Context.progressBar(percent: Int, height: Int = 3): LinearLayout =
    LinearLayout(this).apply {
        val p = percent.coerceIn(0, 100)
        addView(View(context).apply { setBackgroundColor(Theme.accent) }, lin(0, dp(height), p.toFloat()))
        addView(View(context).apply { setBackgroundColor(Theme.surfaceHi) }, lin(0, dp(height), (100 - p).toFloat()))
    }

/** Vertical slider drawn by hand (value 0..1, bottom = 0). Used for brightness, volume and the equalizer bands. */
class VerticalSlider(context: Context) : View(context) {
    var value = 0.5f
        set(v) {
            field = v.coerceIn(0f, 1f)
            invalidate()
        }
    var onChange: ((Float) -> Unit)? = null
    var fillColor = Theme.accent
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val half = context.dpf(2f)
        val top = context.dpf(10f)
        val bottom = height - context.dpf(10f)
        val y = bottom - (bottom - top) * value
        paint.color = Color.argb(90, 255, 255, 255)
        canvas.drawRoundRect(cx - half, top, cx + half, bottom, half, half, paint)
        paint.color = fillColor
        canvas.drawRoundRect(cx - half, y, cx + half, bottom, half, half, paint)
        canvas.drawCircle(cx, y, context.dpf(7f), paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val top = context.dpf(10f)
                val bottom = height - context.dpf(10f)
                val v = ((bottom - event.y) / (bottom - top)).coerceIn(0f, 1f)
                value = v
                onChange?.invoke(v)
            }
            MotionEvent.ACTION_UP -> performClick()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
