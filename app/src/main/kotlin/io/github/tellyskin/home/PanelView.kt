package io.github.tellyskin.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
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
import io.github.tellyskin.theme.typeface

/** One line in a panel. [hold] runs when OK is held down. Without a [run] it cannot be chosen, and [hint] says why. [on] shows whether it is the one in use. [font] is for its label. [heading] is shown above it, where a new part of the list starts. [focus] runs when the remote comes to it, in panels only. */
class Row(val label: String, val hint: String? = null, val hold: (() -> Unit)? = null, val on: Boolean? = null, val font: String? = null, val heading: String? = null, val focus: (() -> Unit)? = null, val run: (() -> Unit)?)

/** Draws one line, the same in panels and in Settings. */
fun rowView(context: Context, row: Row, colors: Colors, font: Typeface, onFocus: () -> Unit = {}): View = LinearLayout(context).apply {
    gravity = Gravity.CENTER_VERTICAL
    setPadding(30, 0, 30, 0)
    isFocusable = true
    defaultFocusHighlightEnabled = false
    contentDescription = listOfNotNull(row.label, row.hint).joinToString(". ")
    val label = TextView(context).apply { text = row.label; style(34f, colors.text, row.font?.let(context::typeface) ?: font); oneLine() }
    val hint = row.hint?.let { TextView(context).apply { text = it; style(26f, colors.text, font); oneLine(); alpha = .78f; setPadding(0, 8, 0, 0) } }
    val mark = row.on?.let { View(context) }
    fun paint(color: Int) {
        label.setTextColor(color)
        hint?.setTextColor(color)
        mark?.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(if (row.on == true) 12 else 3, color) }
    }
    paint(colors.text)
    mark?.let { addView(it, LinearLayout.LayoutParams(38, 38).apply { rightMargin = 28 }) }
    addView(LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; addView(label); hint?.let(::addView) }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
    if (row.run == null) label.alpha = .45f
    setOnFocusChangeListener { _, on ->
        background = if (on) GradientDrawable().apply { cornerRadius = 22f; setColor(colors.accent) } else null
        paint(if (on) colors.onAccent else colors.text)
        if (on) onFocus()
    }
    row.run?.let { run -> setOnClickListener { run() } }
    row.hold?.let { hold -> setOnLongClickListener { hold(); true } }
    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 104).apply { bottomMargin = 8 }
}

/** A list on the right side of the screen, in the theme's colours. Left or Back closes it. With [fades] it goes out of the way after a few seconds, to show what is behind it. */
@SuppressLint("ViewConstructor")
class PanelView(context: Context, colors: Colors, title: String, rows: List<Row>, note: String?, picture: Bitmap?, animate: Boolean, dim: Boolean, private val fades: Boolean = false, private val onClose: () -> Unit) : StageView(context) {
    private val lines: List<View>
    private val noteView: TextView
    private val side: View
    private val fade = Runnable { side.animate().alpha(0f).setDuration(400).start(); hidden = true }
    private var hidden = false

    init {
        val font = CLEAN
        if (dim) setBackgroundColor(0x94000000.toInt())
        if (Build.VERSION.SDK_INT >= 28) accessibilityPaneTitle = title
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        lines = rows.map { row ->
            row.heading?.let { list.addView(TextView(context).apply { text = it; style(26f, colors.accent, font); setPadding(30, 26, 0, 14) }) }
            rowView(context, row, colors, font) { row.focus?.invoke() }.also(list::addView)
        }
        noteView = TextView(context).apply {
            text = note
            style(28f, colors.text, font)
            setLineSpacing(8f, 1f)
            setPadding(30, 0, 30, 30)
            alpha = .85f
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            if (note == null) visibility = View.GONE
        }
        side = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // Solid, so the text of another screen does not show through.
            setBackgroundColor(colors.panel or 0xFF000000.toInt())
            setPadding(44, 62, 96, 54)
            addView(TextView(context).apply { text = title; style(56f, colors.text, font); oneLine(); setPadding(30, 0, 0, 30) })
            addView(noteView)
            addView(ScrollView(context).apply { isVerticalScrollBarEnabled = false; isFocusable = false; addView(list) })
        }
        // Beside the panel, in the middle of the space that is left.
        if (picture != null) stage.addView(ImageView(context).apply { setImageBitmap(picture) }, params(Box(100f, 190f, 1040f, 700f)))
        stage.addView(side, params(Box(1240f, 0f, 680f, 1080f)))
        if (animate) {
            side.translationX = 120f
            alpha = 0f
            animate().alpha(1f).setDuration(200).start()
            side.animate().translationX(0f).setDuration(260).setInterpolator(DecelerateInterpolator(2f)).start()
        }
    }

    fun close() = onClose()

    fun focusFirst() = focusAt(0)

    fun focusAt(index: Int) { (lines.getOrNull(index) ?: lines.firstOrNull())?.requestFocus() }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (fades) postDelayed(fade, FADE_MS) }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(fade) }

    /** Shows the list again. */
    private fun appear() {
        hidden = false
        removeCallbacks(fade)
        side.animate().alpha(1f).setDuration(150).start()
        postDelayed(fade, FADE_MS)
    }

    fun note(text: String) { noteView.text = text }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (fades && event.keyCode != KeyEvent.KEYCODE_BACK) {
            // OK on a list nobody can see only shows it, so that nothing is chosen by accident.
            if (hidden && event.keyCode != KeyEvent.KEYCODE_DPAD_DOWN && event.keyCode != KeyEvent.KEYCODE_DPAD_UP) revealing = true
            if (event.action == KeyEvent.ACTION_DOWN) appear()
            if (revealing) { if (event.action == KeyEvent.ACTION_UP) revealing = false; return true }
        }
        val at = lines.indexOfFirst { it.isFocused }
        val to = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> at + 1
            KeyEvent.KEYCODE_DPAD_UP -> at - 1
            KeyEvent.KEYCODE_DPAD_RIGHT -> at
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (event.action == KeyEvent.ACTION_DOWN) onClose()
                return true
            }
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN) lines.getOrNull(to)?.requestFocus()
        return true
    }

    /** From the press that shows the list until it is let go. */
    private var revealing = false

    private companion object { const val FADE_MS = 4_000L }
}
