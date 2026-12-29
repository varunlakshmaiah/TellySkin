package io.github.tellyskin.home

import android.content.SharedPreferences
import io.github.tellyskin.R

/** The steps of the first-time setup. */
enum class Step {
    LOOK, HOME, BUTTONS, READY;

    fun next() = entries.getOrNull(ordinal + 1)
    fun back() = entries.getOrNull(ordinal - 1)
}

private const val FINISHED = "FINISHED"

/** The step to show, or null for none. Someone who used TellySkin before there was a setup is not asked. */
fun setupStep(saved: String?, usedBefore: Boolean): Step? =
    if (saved == null) Step.LOOK.takeUnless { usedBefore } else Step.entries.find { it.name == saved }

/** Shows the setup one panel at a time. The step is saved, so it goes on after a visit to the TV's own settings. */
class Setup(private val home: HomeActivity, private val saved: SharedPreferences) {
    private var step = setupStep(saved.getString("setup", null), usedBefore = saved.contains("shortcuts"))
    private var panel: PanelView? = null

    val isOpen get() = panel?.isAttachedToWindow == true

    fun startAgain() = go(Step.LOOK)

    /** Draws the step again with what is true now, unless something is open on top of it. */
    fun show(next: Boolean = false) {
        val step = step ?: return
        if (isOpen && !home.isOnTop(panel)) return
        if (isOpen) home.pop() else if (home.isBusy) return
        val choices = home.setupRows(step)
        val rows = choices + listOfNotNull(
            home.row(if (step == Step.READY) R.string.setup_start else R.string.setup_next) { go(step.next()) },
            home.row(R.string.setup_skip, R.string.setup_skip_hint) { go(null) }.takeIf { step == Step.LOOK },
        )
        val note = home.getString(R.string.setup_step, step.ordinal + 1, Step.entries.size) + "\n" + home.setupNote(step)
        panel = home.panel(home.getString(TITLES.getValue(step)), rows, note, focusAt = if (next) choices.size else 0) { step.back()?.let(::go) }
    }

    private fun go(to: Step?) {
        step = to
        saved.edit().putString("setup", to?.name ?: FINISHED).apply()
        if (home.isOnTop(panel)) home.pop()
        show()
    }

    private companion object {
        val TITLES = mapOf(Step.LOOK to R.string.setup_look, Step.HOME to R.string.setup_home, Step.BUTTONS to R.string.setup_buttons, Step.READY to R.string.setup_ready)
    }
}
