package com.dhruvathaide.tiltlock.ui

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.annotation.LayoutRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding

/**
 * Shows [layout] behind transparent system bars, with its root padded so that nothing on it
 * sits under a bar or a display cutout. The root's background still fills the window.
 */
fun ComponentActivity.setContentViewEdgeToEdge(@LayoutRes layout: Int) {
    // The app is dark whatever the system theme is, so the bar icons are always light.
    enableEdgeToEdge(
        statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
    )
    setContentView(layout)
    findViewById<ViewGroup>(android.R.id.content).getChildAt(0).padForSystemBars()
}

private fun View.padForSystemBars() {
    val left = paddingLeft
    val top = paddingTop
    val right = paddingRight
    val bottom = paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        view.updatePadding(
            left = left + bars.left,
            top = top + bars.top,
            right = right + bars.right,
            bottom = bottom + bars.bottom
        )
        insets
    }
}
