package io.github.tellyskin.home

import android.app.AlertDialog
import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.view.WindowManager.LayoutParams
import android.widget.EditText
import io.github.tellyskin.R

/** Asks for one line of text. [keep] gets it once, and [closed] runs in every case. */
fun askText(context: Context, title: Int, text: String?, max: Int, type: Int = InputType.TYPE_CLASS_TEXT, closed: () -> Unit = {}, keep: (String) -> Unit) {
    val field = EditText(context).apply {
        setSingleLine()
        inputType = type
        filters = arrayOf(InputFilter.LengthFilter(max))
        setText(text)
        setSelection(this.text.length)
    }
    var kept = false
    fun keepOnce() { if (!kept) { kept = true; keep(field.text.toString()) } }
    val dialog = AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title).setView(field)
        .setPositiveButton(R.string.keep) { _, _ -> keepOnce() }
        .setNegativeButton(R.string.not_now, null)
        .setOnDismissListener { closed() }
        .show()
    // Some TVs, such as TCL, open the keyboard only when asked. Without it, this looks as if nobody can type.
    dialog.window?.setSoftInputMode(LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    // The keyboard's own Done key saves. Otherwise it would lead to "Not now", and the text would be lost.
    field.setOnEditorActionListener { _, _, _ -> keepOnce(); dialog.dismiss(); true }
}
