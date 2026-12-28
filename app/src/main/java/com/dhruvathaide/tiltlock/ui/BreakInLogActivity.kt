package com.dhruvathaide.tiltlock.ui

import android.graphics.Color
import android.os.Bundle
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dhruvathaide.tiltlock.R
import com.dhruvathaide.tiltlock.data.AccessLogRepository
import com.dhruvathaide.tiltlock.data.LogRow
import com.dhruvathaide.tiltlock.data.LogType
import com.dhruvathaide.tiltlock.data.toLogRows
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

private const val VIEW_TYPE_DAY: Int = 0
private const val VIEW_TYPE_ATTEMPT: Int = 1

class BreakInLogActivity : AppCompatActivity() {

    private lateinit var repository: AccessLogRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.blockScreenshots()
        setContentView(R.layout.activity_break_in_log)

        repository = AccessLogRepository(this)

        val toolbar = findViewById<androidx.appcompat.widget.Toolbar>(R.id.toolbar)
        setSupportActionBar(toolbar)
        toolbar.setNavigationOnClickListener { finish() }

        val recyclerView = findViewById<RecyclerView>(R.id.recyclerViewLogs)
        val emptyState = findViewById<TextView>(R.id.emptyLogState)

        val logs = repository.getLogs()
        if (logs.isEmpty()) {
            emptyState.visibility = View.VISIBLE
            recyclerView.visibility = View.GONE
        } else {
            emptyState.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
            recyclerView.layoutManager = LinearLayoutManager(this)
            recyclerView.adapter = LogAdapter(toLogRows(logs, ZoneId.systemDefault()))
        }
    }

    override fun onResume() {
        super.onResume()
        enforceUnlocked()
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

            if (row.entry.type == LogType.SUCCESS) {
                holder.tvType.setText(R.string.log_granted)
                holder.tvType.setTextColor(Color.parseColor("#00FFEA")) // neon_cyan
                holder.iconType.setColorFilter(Color.parseColor("#00FFEA"))
            } else {
                holder.tvType.setText(R.string.log_denied)
                holder.tvType.setTextColor(Color.parseColor("#FF0033")) // error_red
                holder.iconType.setColorFilter(Color.parseColor("#FF0033"))
            }
        }

        override fun getItemCount(): Int = rows.size
    }
}
