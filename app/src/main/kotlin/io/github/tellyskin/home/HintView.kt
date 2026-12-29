package io.github.tellyskin.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.TextView
import io.github.tellyskin.theme.Box
import io.github.tellyskin.theme.CLEAN
import io.github.tellyskin.theme.Colors
import io.github.tellyskin.theme.StageView
import io.github.tellyskin.theme.style

/** A short instruction near the top of the screen. */
@SuppressLint("ViewConstructor")
class HintView(context: Context, colors: Colors, message: String) : StageView(context) {
    init {
        stage.addView(TextView(context).apply {
            text = message
            gravity = Gravity.CENTER
            style(34f, colors.onAccent, CLEAN)
            background = GradientDrawable().apply { cornerRadius = 42f; setColor(colors.accent) }
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }, params(Box(460f, 360f, 1000f, 84f)))
    }
}
