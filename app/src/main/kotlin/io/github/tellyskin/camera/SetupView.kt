package io.github.tellyskin.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.text.method.PasswordTransformationMethod
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import io.github.tellyskin.R
import io.github.tellyskin.home.Row
import io.github.tellyskin.home.rowView
import io.github.tellyskin.theme.Box
import io.github.tellyskin.theme.CLEAN
import io.github.tellyskin.theme.StageView
import io.github.tellyskin.theme.ThemeSpec
import io.github.tellyskin.theme.oneLine
import io.github.tellyskin.theme.style

/** One line to type in. [set] gets every change, so nothing is lost when the keyboard or the page is closed. */
class Field(val name: String, val value: String, val max: Int, val type: Int, val hidden: Boolean = false, val set: (String) -> Unit)

/**
 * One page of the camera setup: what it is about on the left, what to fill in and choose on the right.
 * The fields are in the upper half, because a TV's keyboard covers the lower one. After the last field, Done goes to the row [done].
 */
@SuppressLint("ViewConstructor")
class SetupView(context: Context, title: String, note: String, problem: String?, busy: Boolean, fields: List<Field>, rows: List<Row>, private val done: Int, private val onClose: () -> Unit) : StageView(context) {
    private val colors = ThemeSpec.PLAIN.colors
    private val keyboard = context.getSystemService(InputMethodManager::class.java)
    private val inputs: List<EditText>
    private val stops: List<View>

    init {
        setBackgroundColor(colors.panel or 0xFF000000.toInt())
        if (Build.VERSION.SDK_INT >= 28) accessibilityPaneTitle = title
        val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        left.addView(text(title, 60f).apply { maxLines = 3 })
        left.addView(text(note, 30f).apply { alpha = .85f }, below(28))
        problem?.let { left.addView(text(it, 32f).apply { setTextColor(PROBLEM); accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE }, below(36)) }
        if (busy) left.addView(ProgressBar(context), LinearLayout.LayoutParams(72, 72).apply { topMargin = 40 })
        val right = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        inputs = fields.mapIndexed { i, field ->
            right.addView(text(field.name, 25f).apply { alpha = .85f; setLineSpacing(0f, 1f); setPadding(30, 0, 0, 8) })
            input(field, i == fields.lastIndex).also { right.addView(it, LinearLayout.LayoutParams(-1, 80).apply { bottomMargin = 16 }) }
        }
        stops = inputs + rows.map { rowView(context, it, colors, CLEAN).also(right::addView) }
        stage.addView(left, params(Box(96f, 80f, 720f, 920f)))
        stage.addView(ScrollView(context).apply { isVerticalScrollBarEnabled = false; isFocusable = false; addView(right) }, params(Box(912f, 70f, 912f, 956f)))
    }

    private fun text(value: String, size: Float) = TextView(context).apply { text = value; style(size, colors.text, CLEAN); setLineSpacing(8f, 1f) }

    private fun below(space: Int) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = space }

    private fun input(field: Field, last: Boolean) = EditText(context).apply {
        contentDescription = field.name
        inputType = field.type
        setSingleLine()
        // After setSingleLine, which would show the text again.
        transformationMethod = if (field.hidden) PasswordTransformationMethod.getInstance() else null
        style(36f, colors.text, CLEAN)
        oneLine()
        setHint(R.string.press_ok_to_type)
        setHintTextColor(colors.text and 0x00FFFFFF or 0x80000000.toInt())
        setPadding(30, 0, 30, 0)
        filters = arrayOf(InputFilter.LengthFilter(field.max))
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        imeOptions = (if (last) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT) or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        setText(field.value)
        setSelection(text.length)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(text: Editable) = field.set(text.toString())
        })
        val ring = colors.accent
        fun paint(on: Boolean) {
            background = GradientDrawable().apply { cornerRadius = 18f; setColor(if (on) 0x33FFFFFF else 0x1AFFFFFF); if (on) setStroke(4, ring) }
        }
        paint(false)
        setOnFocusChangeListener { _, on -> paint(on) }
        setOnEditorActionListener { _, _, event ->
            // A keyboard that sends the Enter key: on its release, or the release would move on once more.
            if (event == null || event.action == KeyEvent.ACTION_UP) {
                if (last) { closeKeyboard(); focusRow(done) } else inputs[inputs.indexOf(this) + 1].requestFocus()
            }
            true
        }
    }

    fun close() = onClose()

    fun focusRow(index: Int) { stops.getOrNull(inputs.size + index)?.requestFocus() }

    /** Goes to a field. [type] also opens the keyboard: on many TVs it does not come by itself. */
    fun focusField(index: Int, type: Boolean) {
        val input = inputs[index]
        input.requestFocus()
        // The keyboard only comes to a field that is on the screen already.
        if (type) input.post { if (input.isFocused) keyboard?.showSoftInput(input, 0) }
    }

    fun closeKeyboard() { keyboard?.hideSoftInputFromWindow(windowToken, 0) }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val by = when (event.keyCode) { KeyEvent.KEYCODE_DPAD_DOWN -> 1; KeyEvent.KEYCODE_DPAD_UP -> -1; else -> return super.dispatchKeyEvent(event) }
        if (event.action == KeyEvent.ACTION_DOWN) stops.getOrNull(stops.indexOfFirst { it.isFocused } + by)?.requestFocus()
        return true
    }

    private companion object { const val PROBLEM = 0xFFFFB4A9.toInt() }
}
