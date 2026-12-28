package com.dhruvathaide.tiltlock.ui

import android.os.Bundle
import android.text.format.DateFormat
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.AccessLogRepository
import com.dhruvathaide.tiltlock.data.LogRow
import com.dhruvathaide.tiltlock.data.LogType
import com.dhruvathaide.tiltlock.data.toLogRows
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

private const val LOG_TAG: String = "AccessLogScreen"
private const val VIEW_TYPE_DAY: Int = 0
private const val VIEW_TYPE_ATTEMPT: Int = 1

class BreakInLogActivity : AppCompatActivity() {

    private lateinit var repository: AccessLogRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.blockScreenshots()
        setContentViewEdgeToEdge(R.layout.activity_break_in_log)

        repository = AccessLogRepository(this)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        toolbar.setNavigationOnClickListener { finish() }
        toolbar.inflateMenu(R.menu.menu_access_log)
        toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_clear_log -> {
                    confirmClear()
                    true
                }
                else -> false
            }
        }
    }

    private fun showLogs() {
        val emptyState = findViewById<TextView>(R.id.emptyLogState)
        val rows = try {
            emptyState.setText(R.string.empty_log)
            toLogRows(repository.getLogs(), ZoneId.systemDefault())
        } catch (e: IOException) {
            Log.e(LOG_TAG, "Cannot read the access log", e)
            emptyState.setText(R.string.msg_log_unavailable)
            emptyList()
        }
        val recyclerView = findViewById<RecyclerView>(R.id.recyclerViewLogs)
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = LogAdapter(rows)
        recyclerView.isVisible = rows.isNotEmpty()
        emptyState.isVisible = rows.isEmpty()
        findViewById<Toolbar>(R.id.toolbar).menu.findItem(R.id.action_clear_log).isVisible =
            rows.isNotEmpty()
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.dialog_clear_log_title)
            .setMessage(R.string.dialog_clear_log_message)
            .setPositiveButton(R.string.action_clear_log) { _, _ ->
                if (enforceUnlocked()) {
                    repository.clear()
                    showLogs()
                }
            }
            .setNegativeButton(R.string.action_cancel, null)
            .showSecurely()
    }

    // Read on every visit: attempts may have been made since this screen was created.
    override fun onResume() {
        super.onResume()
        if (enforceUnlocked()) showLogs()
    }

    private class LogAdapter(private val rows: List<LogRow>) :
        RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        class DayViewHolder(val tvDay: TextView) : RecyclerView.ViewHolder(tvDay)

        class AttemptViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val iconType: ImageView = view.findViewById(R.id.iconType)
            val tvType: TextView = view.findViewById(R.id.tvType)
            val tvTimestamp: TextView = view.findViewById(R.id.tvTimestamp)
        }

        override fun getItemViewType(position: Int): Int = when (rows[position]) {
            is LogRow.Day -> VIEW_TYPE_DAY
            is LogRow.Attempt -> VIEW_TYPE_ATTEMPT
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                VIEW_TYPE_DAY -> DayViewHolder(
                    inflater.inflate(R.layout.item_log_day, parent, false) as TextView
                )
                VIEW_TYPE_ATTEMPT -> AttemptViewHolder(
                    inflater.inflate(R.layout.item_log_entry, parent, false)
                )
                else -> error("Unknown access log view type $viewType")
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is LogRow.Day -> bindDay(holder as DayViewHolder, row)
                is LogRow.Attempt -> bindAttempt(holder as AttemptViewHolder, row)
            }
        }

        private fun bindDay(holder: DayViewHolder, row: LogRow.Day) {
            val today = LocalDate.now()
            when (row.date) {
                today -> holder.tvDay.setText(R.string.day_today)
                today.minusDays(1) -> holder.tvDay.setText(R.string.day_yesterday)
                else -> holder.tvDay.text =
                    row.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
            }
        }

        private fun bindAttempt(holder: AttemptViewHolder, row: LogRow.Attempt) {
            // The platform formatter follows the 12 or 24 hour setting.
            val timeFormat = DateFormat.getTimeFormat(holder.itemView.context)
            holder.tvTimestamp.text = timeFormat.format(Date(row.entry.timestamp))

            when (row.entry.type) {
                LogType.SUCCESS -> bindOutcome(
                    holder, R.string.log_granted, R.drawable.ic_lock_open, R.color.success_green
                )
                LogType.FAILURE -> bindOutcome(
                    holder, R.string.log_denied, R.drawable.ic_warning, R.color.error_red
                )
            }
        }

        private fun bindOutcome(
            holder: AttemptViewHolder,
            @StringRes label: Int,
            @DrawableRes icon: Int,
            @ColorRes color: Int
        ) {
            val resolved = ContextCompat.getColor(holder.itemView.context, color)
            holder.tvType.setText(label)
            holder.tvType.setTextColor(resolved)
            holder.iconType.setImageResource(icon)
            holder.iconType.setColorFilter(resolved)
        }

        override fun getItemCount(): Int = rows.size
    }
}
