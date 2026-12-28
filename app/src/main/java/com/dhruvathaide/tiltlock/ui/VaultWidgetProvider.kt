package com.dhruvathaide.tiltlock.ui

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.dhruvathaide.tiltlock.R

private const val PENDING_FLAGS: Int =
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

/** The same intent as the app icon, so that an open vault is returned to rather than copied. */
private fun openVaultIntent(context: Context): PendingIntent = PendingIntent.getActivity(
    context,
    0,
    Intent(context, LockActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
    PENDING_FLAGS
)

private fun addFileIntent(context: Context): PendingIntent = PendingIntent.getActivity(
    context,
    0,
    Intent(context, AddFileActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    PENDING_FLAGS
)

/**
 * A home screen shortcut for opening the vault and adding to it. It deliberately shows nothing
 * about what is stored.
 */
class VaultWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_vault)
        views.setOnClickPendingIntent(android.R.id.background, openVaultIntent(context))
        views.setOnClickPendingIntent(R.id.widgetAdd, addFileIntent(context))
        manager.updateAppWidget(appWidgetIds, views)
    }
}
