package io.github.tellyskin.home

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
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

/** One part of Settings. [note] and [rows] are read again each time it is shown. */
class Section(val title: String, val icon: Int, val note: () -> String? = { null }, val rows: () -> List<Row>)

/** Settings: its parts on the left, their choices on the right, like Android TV's own settings. */
@SuppressLint("ViewConstructor")
class ControlView(context: Context, private val colors: Colors, private val sections: List<Section>, start: Int, row: Int, animate: Boolean) : StageView(context) {
    var section = start
        private set
    /** The chosen row on the right, or -1 while the remote is on the left. */
    var row = row
        private set
    private var building = false
    private val font = CLEAN
    private val title = TextView(context).apply { style(48f, colors.text, font); oneLine(); setPadding(30, 0, 0, 24) }
    private val note = TextView(context).apply { style(28f, colors.text, font); setLineSpacing(8f, 1f); setPadding(30, 0, 30, 30); alpha = .85f }
    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val tabs: List<View>
    private var rows = emptyList<View>()

    init {
        setBackgroundColor(colors.panel or 0xFF000000.toInt())
        if (Build.VERSION.SDK_INT >= 28) accessibilityPaneTitle = context.getString(R.string.settings)
        val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        left.addView(TextView(context).apply { setText(R.string.settings); style(56f, colors.text, font); setPadding(30, 0, 0, 44) })
        tabs = sections.mapIndexed { i, s -> tab(i, s).also { left.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 92).apply { bottomMargin = 8 }) } }
        stage.addView(left, params(Box(96f, 76f, 500f, 950f)))
        stage.addView(View(context).apply { setBackgroundColor(colors.text and 0x00FFFFFF or 0x24000000) }, params(Box(648f, 76f, 2f, 928f)))
        stage.addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(note)
            addView(ScrollView(context).apply { isVerticalScrollBarEnabled = false; isFocusable = false; addView(list) })
        }, params(Box(704f, 84f, 1120f, 942f)))
        build()
        if (animate) { alpha = 0f; animate().alpha(1f).setDuration(200).start() }
    }

    /** Reads the open part again and goes back to the row the remote was on. */
    fun refresh() {
        val before = row
        build()
        row = before
        focusSelected()
    }

    /** From the right side back to the left. False when it already was there. */
    fun back(): Boolean {
        if (row < 0) return false
        row = -1
        return focusSelected()
    }

    private fun focusSelected() = (if (row < 0) tabs[section] else rows.getOrNull(row.coerceAtMost(rows.size - 1)) ?: tabs[section]).requestFocus()

    private fun build() {
        // Android moves the focus itself when the focused row goes away. That must not open another part.
        building = true
        val s = sections[section]
        title.text = s.title
        note.text = s.note()
        note.visibility = if (note.text.isEmpty()) View.GONE else View.VISIBLE
        list.removeAllViews()
        rows = s.rows().mapIndexed { i, line -> rowView(context, line, colors, font) { if (!building) row = i }.also(list::addView) }
        building = false
        paintTabs()
    }

    private fun tab(index: Int, s: Section) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(30, 0, 30, 0)
        isFocusable = true
        defaultFocusHighlightEnabled = false
        contentDescription = s.title
        addView(ImageView(context).apply { setImageResource(s.icon) }, LinearLayout.LayoutParams(44, 44).apply { rightMargin = 26 })
        addView(TextView(context).apply { text = s.title; style(34f, colors.text, font); oneLine() })
        setOnClickListener { enter() }
        setOnFocusChangeListener { _, on ->
            if (on && !building) {
                row = -1
                if (section != index) { section = index; build() }
            }
            paintTabs()
        }
    }

    private fun enter() { rows.firstOrNull()?.requestFocus() }

    private fun paintTabs() = tabs.forEachIndexed { i, tab ->
        val fill = if (tab.isFocused) colors.accent else if (i == section) colors.text and 0x00FFFFFF or 0x24000000 else 0
        tab.background = GradientDrawable().apply { cornerRadius = 22f; setColor(fill) }
        val color = if (tab.isFocused) colors.onAccent else colors.text
        ((tab as LinearLayout).getChildAt(0) as ImageView).imageTintList = ColorStateList.valueOf(color)
        (tab.getChildAt(1) as TextView).setTextColor(color)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        val (line, now) = if (row < 0) tabs to section else rows to row
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) line.getOrNull(now + 1)?.requestFocus()
            KeyEvent.KEYCODE_DPAD_UP -> if (down) line.getOrNull(now - 1)?.requestFocus()
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down && row < 0) enter()
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) back()
            else -> return super.dispatchKeyEvent(event)
        }
        return true
    }
}
