package online.mraprguild.videoplayer

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.media3.common.util.UnstableApi

/** Bottom navigation bar shared by Home, the media lists and Settings. */
@UnstableApi
fun bottomNav(a: MainActivity, selected: Int): View {
    val bar = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(a.dp(6), a.dp(6), a.dp(6), a.dp(10))
        setBackgroundColor(Color.rgb(14, 14, 20))
    }
    val items: List<Triple<String, String, () -> Unit>> = listOf(
        Triple("⌂", "Home", { a.showHome() }),
        Triple("▶", "Videos", { a.showList(audio = false, favoritesOnly = false) }),
        Triple("♪", "Audio", { a.showList(audio = true, favoritesOnly = false) }),
        Triple("◎", "Online", { a.askStream() }),
        Triple("⚙", "Settings", { a.showSettings() }),
    )
    items.forEachIndexed { index, (glyph, name, action) ->
        val color = if (index == selected) Theme.accent else Theme.muted
        val item = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = a.dp(52)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
        item.addView(a.label(glyph, 20f, color))
        item.addView(a.label(name, 11f, color, index == selected))
        bar.addView(item, lin(0, WRAP, 1f))
    }
    return bar
}

@UnstableApi
class HomeScreen(private val a: MainActivity) {
    fun build(): View {
        val root = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = screenBackground()
        }
        val body = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(16))
        }
        body.addView(header())

        val videoCount = if (a.canRead(false)) "${a.videos.size} Files" else "Tap to import"
        val audioCount = if (a.canRead(true)) "${a.audios.size} Files" else "Tap to import"
        body.addView(
            tileRow(
                bigTile("▶", "Videos", videoCount, Theme.red, Theme.redDark) { a.showList(audio = false, favoritesOnly = false) },
                bigTile("♪", "Audio", audioCount, Theme.purple, Theme.purpleDark) { a.showList(audio = true, favoritesOnly = false) },
            )
        )
        body.addView(
            tileRow(
                smallTile("◎", "Online Streaming", "HTTPS • RTSP") { a.askStream() },
                smallTile("♥", "Favorites", "${a.favorites.size} Items") { a.menu("Favorites", listOf("Videos" to { a.showList(audio = false, favoritesOnly = true) }, "Audio" to { a.showList(audio = true, favoritesOnly = true) })) },
            )
        )

        body.addView(sectionHeader("Recently Played", "See All") { a.showHistory() })
        val recents = a.recent()
        if (recents.isEmpty()) {
            body.addView(a.label("Nothing played yet. Open Videos or tap Settings → Library → Browse files.", 13f, Theme.muted).apply {
                setPadding(0, a.dp(8), 0, a.dp(8))
            })
        } else {
            val strip = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
            recents.forEach { strip.addView(recentCard(it), lin(a.dp(150), WRAP).apply { setMargins(0, 0, a.dp(10), 0) }) }
            body.addView(HorizontalScrollView(a).apply {
                isHorizontalScrollBarEnabled = false
                addView(strip)
            })
        }

        root.addView(ScrollView(a).apply { addView(body) }, lin(MATCH, 0, 1f))
        root.addView(bottomNav(a, 0))
        return root
    }

    private fun header(): View {
        val row = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, a.dp(12))
        }
        row.addView(ImageView(a).apply {
            setImageResource(R.drawable.logo)
            background = shape(Theme.bg, a.dpf(10f))
            clipRounded()
        }, lin(a.dp(40), a.dp(40)))
        val titles = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(10), 0, 0, 0)
        }
        titles.addView(a.label("MRAPRGUILD", 18f, Theme.accent, true))
        titles.addView(a.label("Video Player Pro", 12f, Theme.muted))
        row.addView(titles, lin(0, WRAP, 1f))
        row.addView(a.iconButton("🔍") { a.showList(audio = false, favoritesOnly = false, search = true) })
        return row
    }

    private fun tileRow(left: View, right: View): View = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(left, lin(0, WRAP, 1f).apply { setMargins(0, a.dp(6), a.dp(6), a.dp(6)) })
        addView(right, lin(0, WRAP, 1f).apply { setMargins(a.dp(6), a.dp(6), 0, a.dp(6)) })
    }

    private fun bigTile(icon: String, title: String, sub: String, from: Int, to: Int, onClick: () -> Unit): View =
        LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = a.dp(120)
            setPadding(a.dp(8), a.dp(16), a.dp(8), a.dp(16))
            background = gradientShape(from, to, a.dpf(18f))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            addView(a.label(icon, 30f))
            addView(a.label(title, 17f, Color.WHITE, true))
            addView(a.label(sub, 12f, withAlpha(Color.WHITE, 210)))
        }

    private fun smallTile(icon: String, title: String, sub: String, onClick: () -> Unit): View =
        LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            minimumHeight = a.dp(100)
            setPadding(a.dp(8), a.dp(14), a.dp(8), a.dp(14))
            background = shape(Theme.surface, a.dpf(18f), withAlpha(Theme.accent, 90), a.dp(1))
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
            addView(a.label(icon, 24f, Theme.accent))
            addView(a.label(title, 15f, Color.WHITE, true))
            addView(a.label(sub, 12f, Theme.muted))
        }

    private fun sectionHeader(title: String, action: String, onAction: () -> Unit): View =
        LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, a.dp(14), 0, a.dp(8))
            addView(a.label(title, 16f, Color.WHITE, true), lin(0, WRAP, 1f))
            addView(a.label(action, 13f, Theme.accent).apply {
                isClickable = true
                setOnClickListener { onAction() }
                setPadding(a.dp(8), a.dp(4), 0, a.dp(4))
            })
        }

    private fun recentCard(r: Recent): View {
        val card = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            setOnClickListener { a.play(r.uri, r.name) }
        }
        val thumb = ImageView(a).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = shape(Theme.surfaceHi, a.dpf(12f))
            clipRounded()
            tag = r.uri
        }
        card.addView(thumb, lin(MATCH, a.dp(86)))
        Thumbs.get(a, r.uri, 320, 180) { bitmap -> if (thumb.tag == r.uri && bitmap != null) thumb.setImageBitmap(bitmap) }
        card.addView(a.label(r.name.substringBeforeLast('.'), 13f, Color.WHITE, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, a.dp(6), 0, 0)
        })
        card.addView(a.label("Continue • ${r.percent}%", 11f, Theme.muted).apply { setPadding(0, a.dp(2), 0, a.dp(4)) })
        card.addView(a.progressBar(r.percent))
        return card
    }
}
