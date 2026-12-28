package com.dhruvathaide.tiltlock.ui

import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import androidx.activity.result.contract.ActivityResultContracts

private const val UNKNOWN_TYPE: String = "application/octet-stream"

/** The type that goes with the extension of [name], or null if it is not a known one. */
fun mimeTypeOf(name: String): String? = MimeTypeMap.getSingleton()
    .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())

/**
 * Asks where to create a file, stating its type. The picker numbers a name that is taken
 * before the extension only when the two agree.
 */
class CreateTypedDocument : ActivityResultContracts.CreateDocument(UNKNOWN_TYPE) {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).setType(mimeTypeOf(input) ?: UNKNOWN_TYPE)
}
