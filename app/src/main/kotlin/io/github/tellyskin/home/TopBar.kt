package io.github.tellyskin.home

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import io.github.tellyskin.R
import io.github.tellyskin.theme.Box
import io.github.tellyskin.theme.CLEAN
import io.github.tellyskin.theme.Colors
import io.github.tellyskin.theme.StageView
import io.github.tellyskin.theme.style

/** Inputs and Settings, always in the same place so a theme cannot hide them. A device without inputs passes no [onInputs]. */
@SuppressLint("ViewConstructor")
class TopBar(context: Context, private val colors: Colors, onInputs: (() -> Unit)?, onSettings: () -> Unit, private val onLeaveDown: () -> Unit) : StageView(context) {
    private val buttons = listOfNotNull(
        onInputs?.let { button(R.drawable.ic_inputs, R.string.inputs, Box(1392f, 62f, 196f, 76f), it) },
        button(R.drawable.ic_settings, R.string.settings, Box(1604f, 62f, 220f, 76f), onSettings),
    )

    fun focusFirst() { buttons.first().requestFocus() }

    private fun button(icon: Int, label: Int, box: Box, run: () -> Unit): View = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        isFocusable = true
        defaultFocusHighlightEnabled = false
        contentDescription = context.getString(label)
        val picture = ImageView(context).apply { setImageResource(icon); imageTintList = ColorStateList.valueOf(colors.text) }
        val text = TextView(context).apply { setText(label); style(32f, colors.text, CLEAN) }
        addView(picture, LinearLayout.LayoutParams(36, 36).apply { rightMargin = 14 })
        addView(text)
        // The panel's colour behind the text, so it can be read on any picture.
        fun pill(on: Boolean) = GradientDrawable().apply { cornerRadius = 38f; setColor(this@TopBar.colors.run { if (on) accent else panel and 0x00FFFFFF or 0xB8000000.toInt() }) }
        background = pill(false)
        setOnFocusChangeListener { _, on ->
            val color = if (on) colors.onAccent else colors.text
            background = pill(on)
            picture.imageTintList = ColorStateList.valueOf(color)
            text.setTextColor(color)
        }
        setOnClickListener { run() }
        stage.addView(this, params(box))
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val at = buttons.indexOfFirst { it.isFocused }
        val to = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> at - 1
            KeyEvent.KEYCODE_DPAD_RIGHT -> at + 1
            KeyEvent.KEYCODE_DPAD_UP -> at
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (event.action == KeyEvent.ACTION_DOWN) onLeaveDown()
                return true
            }
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action == KeyEvent.ACTION_DOWN) buttons.getOrNull(to)?.requestFocus()
        return true
    }
}
