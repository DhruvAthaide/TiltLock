package com.dhruvathaide.tiltlock.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.dhruvathaide.tiltlock.data.GestureRepository
import com.dhruvathaide.tiltlock.security.UnlockSession

/** Asks the vault to import the file its data points to. */
const val ACTION_IMPORT: String = "com.dhruvathaide.tiltlock.action.IMPORT"

private const val GRANT_FLAGS: Int =
    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

private fun importIntent(context: Context, file: Uri, grants: Int): Intent =
    Intent(context, SecureFolderActivity::class.java)
        .setAction(ACTION_IMPORT)
        .setData(file)
        .addFlags(grants and GRANT_FLAGS)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

/**
 * Lets a file be picked from outside the vault, then opens the vault to import it. Picking
 * comes first so that one unlock is enough. Nothing of the vault is shown here.
 */
class AddFileActivity : ComponentActivity() {

    private val picker = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(), ::importPicked
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A recreated activity already has the picker above it.
        if (savedInstanceState != null) return
        UnlockSession.lock()
        // Reopening the app from Recents can lead here, where nobody asked to add a file.
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        // And there is no vault to add to until a gesture has been set.
        if (fromRecents || !GestureRepository(this).hasGesture()) {
            startActivity(Intent(this, LockActivity::class.java))
            finish()
            return
        }
        picker.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
        )
    }

    private fun importPicked(result: ActivityResult) {
        val picked = result.data
        val file = picked?.data
        if (result.resultCode == Activity.RESULT_OK && file != null) {
            startActivity(importIntent(this, file, picked.flags))
        }
        finish()
    }
}
