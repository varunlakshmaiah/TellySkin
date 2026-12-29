package io.github.tellyskin.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.tellyskin.R
import io.github.tellyskin.theme.Box
import io.github.tellyskin.theme.CLEAN
import io.github.tellyskin.theme.Colors
import io.github.tellyskin.theme.StageView
import io.github.tellyskin.theme.oneLine
import io.github.tellyskin.theme.style

/** Every app on the TV, with TV tools at the bottom. The same for all themes, in the theme's colours. */
@SuppressLint("ViewConstructor")
class DrawerView(
    context: Context,
    private val colors: Colors,
    title: String,
    apps: List<HomeItem>,
    private val hidden: Set<String>,
    /** The text and action of a last tile, for showing or leaving out hidden apps. */
    more: Pair<String, () -> Unit>?,
    private val onOpen: (HomeItem) -> Unit,
    private val onHold: ((HomeItem) -> Unit)?,
) : StageView(context) {
    private val font = CLEAN
    private val tiles = linkedMapOf<String, View>()
    private val page = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(76, 54, 76, 54); clipChildren = false; clipToPadding = false }

    init {
        setBackgroundColor(colors.panel or 0xFF000000.toInt())
        if (Build.VERSION.SDK_INT >= 28) accessibilityPaneTitle = title
        val (tools, normal) = apps.partition { it.isTvTool }
        // shortcut: draws every tile at once, use a recycling list if someone has hundreds of apps
        heading(title, 56f)
        grid(normal.map(::tile))
        if (tools.isNotEmpty()) heading(context.getString(R.string.tv_tools), 34f)
        grid(tools.map(::tile) + listOfNotNull(more?.let { (text, run) -> textTile(text, run) }))
        stage.addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            isFocusable = false
            clipChildren = false
            addView(page)
        }, params(Box(0f, 0f, 1920f, 1080f)))
    }

    fun focusOn(id: String?) { (tiles[id] ?: tiles.values.firstOrNull())?.requestFocus() }

    private fun heading(text: String, size: Float) = page.addView(TextView(context).apply {
        this.text = text
        style(size, colors.text, font)
        setPadding(20, 20, 0, 20)
    })

    private fun grid(cells: List<View>) = cells.chunked(COLUMNS).forEach { line ->
        page.addView(LinearLayout(context).apply {
            clipChildren = false
            line.forEach { addView(it, LinearLayout.LayoutParams(W + 2 * GAP, H + 74)) }
        })
    }

    private fun tile(item: HomeItem) = cell(item.label, ImageView(context).apply {
        setImageDrawable(item.banner)
        val wide = item.banner != null && item.banner.intrinsicWidth > item.banner.intrinsicHeight * 1.3f
        scaleType = if (wide) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
        if (item.id in hidden) alpha = .35f
    }, if (item.id in hidden) context.getString(R.string.hidden_app) else null) { onOpen(item) }.also { cell ->
        val tile = (cell as FrameLayout).getChildAt(0)
        tiles[item.id] = tile
        onHold?.let { hold -> tile.setOnLongClickListener { hold(item); true } }
    }

    private fun textTile(text: String, run: () -> Unit) = cell("", TextView(context).apply {
        this.text = text
        gravity = Gravity.CENTER
        setPadding(16, 0, 16, 0)
        style(28f, colors.text, font)
    }, null, run).also { tiles[MORE] = (it as FrameLayout).getChildAt(0).apply { contentDescription = text } }

    private fun cell(label: String, content: View, note: String?, run: () -> Unit): View {
        val name = TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            style(26f, colors.text, font)
            oneLine()
            alpha = .8f
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val tile = FrameLayout(context).apply {
            setBackgroundColor(0xFF23232B.toInt())
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, 18f)
            }
            addView(content)
            isFocusable = true
            defaultFocusHighlightEnabled = false
            contentDescription = listOfNotNull(label, note).joinToString(". ")
            setOnClickListener { run() }
            setOnFocusChangeListener { _, on ->
                val scale = if (on) 1.1f else 1f
                animate().scaleX(scale).scaleY(scale).setDuration(150).start()
                foreground = if (on) GradientDrawable().apply { cornerRadius = 18f; setStroke(4, this@DrawerView.colors.accent) } else null
                name.alpha = if (on) 1f else .8f
            }
        }
        return FrameLayout(context).apply {
            clipChildren = false
            addView(tile, FrameLayout.LayoutParams(W, H).apply { leftMargin = GAP; topMargin = 10 })
            addView(name, FrameLayout.LayoutParams(W + GAP, 36).apply { leftMargin = GAP / 2; topMargin = H + 28 })
        }
    }

    companion object {
        const val MORE = "more"
        private const val COLUMNS = 6
        private const val W = 256
        private const val H = 144
        private const val GAP = 19
    }
}
