package com.dhruvathaide.tiltlock.ui

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.dhruvathaide.tiltlock.security.UnlockSession

/** Marks a lock screen that returns to its caller instead of opening the vault. */
const val EXTRA_GATE: String = "com.dhruvathaide.tiltlock.extra.GATE"

fun gateIntent(context: Context): Intent =
    Intent(context, LockActivity::class.java).putExtra(EXTRA_GATE, true)

/** Asks for an unlock again, so that a phone handed over unlocked cannot be re-keyed. */
fun Context.changeGesture() {
    UnlockSession.lock()
    startActivity(Intent(this, GestureSetupActivity::class.java))
}

/** Keeps the window out of screenshots, screen recordings and the Recents thumbnail. */
fun Window.blockScreenshots() {
    addFlags(WindowManager.LayoutParams.FLAG_SECURE)
}

/** Dialogs have their own window, which does not inherit the flag from the activity. */
fun AlertDialog.Builder.showSecurely(): AlertDialog {
    val dialog = create()
    dialog.window?.blockScreenshots()
    dialog.show()
    return dialog
}

/**
 * Call from onResume of every protected screen. Hides the content and asks to unlock.
 * Returns whether the screen may be used now.
 */
fun AppCompatActivity.enforceUnlocked(): Boolean {
    val content = findViewById<View>(android.R.id.content)
    if (UnlockSession.isUnlocked) {
        content.visibility = View.VISIBLE
        return true
    }
    content.visibility = View.INVISIBLE
    startActivity(gateIntent(this))
    return false
}
