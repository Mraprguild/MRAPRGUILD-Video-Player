package online.mraprguild.videoplayer

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.media3.common.util.UnstableApi

/** Videos / Audio / Favorites list with filter chips, search, sorting and thumbnails. */
@UnstableApi
class ListScreen(
    private val a: MainActivity,
    private val audio: Boolean,
    private var favoritesOnly: Boolean,
    private val startSearch: Boolean,
) {
    private var category: Category? = null
    private var query = ""
    private var sort = 0
    private val sortNames = listOf("Date added", "Name", "Size", "Duration")

    private lateinit var status: TextView
    private lateinit var empty: TextView
    private lateinit var search: EditText
    private val rowsAdapter = Rows()
    private val chipViews = mutableListOf<TextView>()

    private class Holder(
        val root: LinearLayout,
        val image: ImageView,
        val title: TextView,
        val meta: TextView,
        val badges: LinearLayout,
    )

    fun build(): View {
        val root = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            background = screenBackground()
        }

        val top = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(a.dp(8), a.dp(12), a.dp(8), a.dp(4))
        }
        top.addView(a.iconButton("←") { a.showHome() })
        val heading = when {
            favoritesOnly -> "Favorites"
            audio -> "Audio"
            else -> "Videos"
        }
        top.addView(a.label(heading, 20f, Color.WHITE, true), lin(0, WRAP, 1f))
        top.addView(a.iconButton("🔍") {
            search.visibility = if (search.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            if (search.visibility == View.VISIBLE) search.requestFocus()
        })
        top.addView(a.iconButton("⇅") {
            sort = (sort + 1) % sortNames.size
            Toast.makeText(a, "Sorted by ${sortNames[sort].lowercase()}", Toast.LENGTH_SHORT).show()
            render()
        })
        root.addView(top)

        search = a.searchField("Search media") { query = it.trim(); render() }.apply {
            visibility = if (startSearch) View.VISIBLE else View.GONE
        }
        root.addView(search, lin(MATCH, WRAP).apply { setMargins(a.dp(16), a.dp(4), a.dp(16), a.dp(4)) })

        root.addView(chipRow())

        status = a.label("", 13f, Theme.muted).apply { setPadding(a.dp(16), a.dp(4), a.dp(16), a.dp(4)) }
        root.addView(status)

        val listBox = FrameLayout(a)
        val list = ListView(a).apply {
            divider = null
            dividerHeight = 0
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            setPadding(a.dp(8), 0, a.dp(8), a.dp(8))
            clipToPadding = false
            adapter = rowsAdapter
            setOnItemClickListener { _, _, position, _ ->
                val entry = rowsAdapter.rows[position]
                a.play(entry.uri, entry.name)
            }
            setOnItemLongClickListener { _, _, position, _ ->
                a.toggleFavorite(rowsAdapter.rows[position].uri)
                rowsAdapter.notifyDataSetChanged()
                true
            }
        }
        listBox.addView(list, FrameLayout.LayoutParams(MATCH, MATCH))
        empty = a.label("", 14f, Theme.muted).apply {
            gravity = Gravity.CENTER
            setPadding(a.dp(32), a.dp(32), a.dp(32), a.dp(32))
            visibility = View.GONE
        }
        listBox.addView(empty, FrameLayout.LayoutParams(MATCH, MATCH))
        root.addView(listBox, lin(MATCH, 0, 1f))

        root.addView(bottomNav(a, if (audio) 2 else 1))
        render()
        return root
    }

    /** Called by the activity when a library scan finishes. */
    fun refresh() = render()

    private fun chipRow(): View {
        val labels: List<Pair<String, () -> Unit>> = if (audio || favoritesOnly) {
            listOf("All" to { category = null }, "Favorites" to { favoritesOnly = true; category = null })
        } else {
            listOf(
                "All" to { category = null },
                "Movies" to { category = Category.MOVIES },
                "Series" to { category = Category.SERIES },
                "Clips" to { category = Category.CLIPS },
            )
        }
        val row = LinearLayout(a).apply { setPadding(a.dp(12), a.dp(6), a.dp(12), a.dp(6)) }
        labels.forEachIndexed { index, (name, select) ->
            val chip = a.label(name, 13f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(8))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    if (name == "All") favoritesOnly = false
                    select()
                    styleChips(index)
                    render()
                }
            }
            chipViews.add(chip)
            row.addView(chip, lin(WRAP, WRAP).apply { setMargins(a.dp(4), 0, a.dp(4), 0) })
        }
        styleChips(if (favoritesOnly) labels.indexOfFirst { it.first == "Favorites" }.coerceAtLeast(0) else 0)
        return HorizontalScrollView(a).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun styleChips(selected: Int) {
        chipViews.forEachIndexed { i, chip ->
            chip.background = if (i == selected) shape(Theme.accent, a.dpf(18f)) else shape(Theme.surface, a.dpf(18f))
            chip.setTextColor(if (i == selected) Color.WHITE else Theme.muted)
        }
    }

    private fun render() {
        if (!::status.isInitialized) return
        val canRead = a.canRead(audio)
        val all = if (audio) a.audios else a.videos
        val favs = a.favorites
        var rows = all.filter {
            (!favoritesOnly || it.uri.toString() in favs) &&
                (category == null || it.category == category) &&
                it.title.contains(query, ignoreCase = true)
        }
        rows = when (sort) {
            1 -> rows.sortedBy { it.title.lowercase() }
            2 -> rows.sortedByDescending { it.size }
            3 -> rows.sortedByDescending { it.durationMs }
            else -> rows
        }
        rowsAdapter.rows = rows
        rowsAdapter.notifyDataSetChanged()
        status.text = when {
            !canRead -> "Media access is off"
            a.loading && all.isEmpty() -> "Scanning device media…"
            else -> "${rows.size} " + if (audio) "audio files" else "videos"
        }
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        empty.text = when {
            !canRead -> "Allow access to list the media on this device.\n\nOr use Settings → Library → Browse files to pick a single file."
            a.loading && all.isEmpty() -> ""
            favoritesOnly -> "No favorites yet.\nLong-press any item to add it."
            else -> "Nothing found."
        }
        if (!canRead) {
            empty.isClickable = true
            empty.setOnClickListener { a.requestLibrary() }
        }
    }

    private fun newHolder(): Holder {
        val row = LinearLayout(a).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8))
        }
        val thumbBox = FrameLayout(a).apply {
            background = shape(Theme.surfaceHi, a.dpf(10f))
            clipRounded()
        }
        thumbBox.addView(a.label(if (audio) "♪" else "▶", 20f, Theme.accent).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(MATCH, MATCH))
        val image = ImageView(a).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        thumbBox.addView(image, FrameLayout.LayoutParams(MATCH, MATCH))
        row.addView(thumbBox, lin(a.dp(92), a.dp(56)))

        val info = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dp(12), 0, a.dp(8), 0)
        }
        val title = a.label("", 14f, Color.WHITE, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        val meta = a.label("", 12f, Theme.muted).apply { setPadding(0, a.dp(4), 0, 0) }
        info.addView(title)
        info.addView(meta)
        row.addView(info, lin(0, WRAP, 1f))

        val badges = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(badges, lin(WRAP, WRAP))
        return Holder(row, image, title, meta, badges)
    }

    private inner class Rows : BaseAdapter() {
        var rows: List<MediaEntry> = emptyList()

        override fun getCount() = rows.size
        override fun getItem(position: Int): MediaEntry = rows[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val holder = (convertView?.tag as? Holder) ?: newHolder().also { it.root.tag = it }
            val entry = rows[position]
            holder.title.text = entry.title
            holder.meta.text = PlaybackMath.time(entry.durationMs) + "  •  " + PlaybackMath.size(entry.size)
            holder.badges.removeAllViews()
            if (entry.uri.toString() in a.favorites) holder.badges.addView(a.label("♥", 14f, Theme.accent).apply { setPadding(0, 0, a.dp(6), 0) })
            entry.quality?.let { q ->
                holder.badges.addView(a.badge(q, if (q == "4K") Theme.gold else Theme.muted))
            }
            holder.image.setImageDrawable(null)
            holder.image.tag = entry.uri
            if (!entry.audio) {
                Thumbs.get(a, entry.uri, 240, 150) { bitmap ->
                    if (holder.image.tag == entry.uri && bitmap != null) holder.image.setImageBitmap(bitmap)
                }
            }
            return holder.root
        }
    }
}
