package io.github.tellyskin.shows

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import io.github.tellyskin.theme.Box
import io.github.tellyskin.theme.CLEAN
import io.github.tellyskin.theme.Colors
import io.github.tellyskin.theme.StageView
import io.github.tellyskin.theme.oneLine
import io.github.tellyskin.theme.style
import java.util.concurrent.Executors
import kotlin.math.abs

/** Lines of shows from the user's apps. Up from the first line, or Back, closes it. */
@SuppressLint("ViewConstructor")
class ShowsView(
    context: Context, private val colors: Colors, title: String, private val shelves: List<Shelf>,
    private val picture: (Show, Int) -> Bitmap?, private val onOpen: (Show) -> Unit, private val onClose: () -> Unit,
) : StageView(context) {
    private val loader = Executors.newFixedThreadPool(3)
    private val lines = mutableListOf<View>()
    private val tiles = mutableListOf<List<View>>()
    private val pictures = mutableListOf<List<ImageView>>()
    /** Where the remote was on each line. */
    private val at = IntArray(shelves.size)
    private var line = 0
    private val loaded = BooleanArray(shelves.size)
    private val scroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false; isFocusable = false }

    init {
        setBackgroundColor(colors.panel or 0xFF000000.toInt())
        if (Build.VERSION.SDK_INT >= 28) accessibilityPaneTitle = title
        val page = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 40, 0, 400) }
        shelves.forEachIndexed { i, shelf ->
            page.addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(context).apply { text = shelf.title; style(34f, colors.text, CLEAN); oneLine(); setPadding(96, 20, 96, 18) })
                addView(HorizontalScrollView(context).apply {
                    isHorizontalScrollBarEnabled = false
                    isFocusable = false
                    val row = LinearLayout(context).apply { setPadding(84, 0, 84, 0) }
                    val images = mutableListOf<ImageView>()
                    tiles += shelf.shows.mapIndexed { j, show -> tile(show, i, j, row, images) }
                    pictures += images
                    addView(row)
                })
                lines += this
            })
        }
        scroll.addView(page)
        stage.addView(scroll, params(Box(0f, 0f, 1920f, 1080f)))
    }

    fun focusFirst() { tiles[0][0].requestFocus() }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        loader.shutdownNow()
    }

    private fun tile(show: Show, i: Int, j: Int, row: LinearLayout, images: MutableList<ImageView>): View {
        val width = (HEIGHT * show.shape).toInt()
        val name = TextView(context).apply { text = show.title; style(26f, colors.text, CLEAN); oneLine(); alpha = .75f; setPadding(4, 14, 4, 0) }
        val tile = FrameLayout(context).apply {
            background = GradientDrawable().apply { cornerRadius = 16f; setColor(0xFF23232B.toInt()) }
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, 16f)
            }
            // Seen until the picture is there, or when there is none.
            addView(TextView(context).apply { text = show.title; style(26f, 0xFFF6F3EE.toInt(), CLEAN); gravity = Gravity.CENTER; maxLines = 4; setPadding(14, 0, 14, 0) })
            addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }.also(images::add))
            show.progress?.let { done ->
                addView(View(context).apply { setBackgroundColor(0x99000000.toInt()) }, FrameLayout.LayoutParams(-1, 8, Gravity.BOTTOM))
                addView(View(context).apply { setBackgroundColor(colors.accent) }, FrameLayout.LayoutParams((width * done).toInt(), 8, Gravity.BOTTOM or Gravity.START))
            }
            isFocusable = true
            defaultFocusHighlightEnabled = false
            contentDescription = listOf(show.title, show.note).filter { it.isNotBlank() }.joinToString(". ")
            setOnClickListener { onOpen(show) }
            setOnFocusChangeListener { _, on ->
                foreground = if (on) GradientDrawable().apply { cornerRadius = 16f; setStroke(6, this@ShowsView.colors.accent) } else null
                name.alpha = if (on) 1f else .75f
                if (on) { at[i] = j; line = i; loadAround() }
            }
        }
        row.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(tile, LinearLayout.LayoutParams(width, HEIGHT))
            addView(name, LinearLayout.LayoutParams(width, LinearLayout.LayoutParams.WRAP_CONTENT))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { leftMargin = 12; rightMargin = 12 })
        return tile
    }

    /** Only the lines near the remote keep their pictures, so a long page needs little memory. */
    private fun loadAround() = shelves.indices.forEach { i ->
        val near = abs(i - line) <= 1
        if (near == loaded[i]) return@forEach
        loaded[i] = near
        pictures[i].forEachIndexed { j, view ->
            if (!near) view.setImageDrawable(null)
            else loader.execute { if (loaded[i]) picture(shelves[i].shows[j], HEIGHT)?.let { image -> post { if (loaded[i]) view.setImageBitmap(image) } } }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) tiles[line].getOrNull(at[line] - 1)?.requestFocus()
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) tiles[line].getOrNull(at[line] + 1)?.requestFocus()
            KeyEvent.KEYCODE_DPAD_UP -> if (down) { if (line > 0) go(line - 1) else if (event.repeatCount == 0) onClose() }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down && line < shelves.size - 1) go(line + 1)
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }

    private fun go(to: Int) {
        tiles[to][at[to]].requestFocus()
        // With its title in view, not just the pictures.
        scroll.smoothScrollTo(0, lines[to].top - 40)
    }

    private companion object { const val HEIGHT = 200 }
}
