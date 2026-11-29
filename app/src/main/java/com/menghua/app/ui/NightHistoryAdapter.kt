package com.menghua.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.menghua.app.R
import com.menghua.app.data.NightSession
import com.menghua.app.util.Fmt
import com.google.android.material.card.MaterialCardView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NightHistoryAdapter(
    private val eventCounts: Map<Long, Int>,
    private val onOpenClips: (NightSession) -> Unit,
    private val onOpenReport: (NightSession) -> Unit
) : RecyclerView.Adapter<NightHistoryAdapter.VH>() {

    private var items: List<NightSession> = emptyList()
    private val dayFormat = SimpleDateFormat("d", Locale.getDefault())
    private val monthFormat = SimpleDateFormat("M月", Locale.getDefault())

    fun submit(list: List<NightSession>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_history_night, parent, false)
        return VH(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val night = items[position]
        val count = eventCounts[night.id] ?: 0
        holder.day.text = dayFormat.format(Date(night.startedAt))
        holder.month.text = "${monthFormat.format(Date(night.startedAt))} · ${Fmt.week(night.startedAt)}"
        holder.summary.text = holder.itemView.context.getString(
            R.string.history_summary, night.dreamCount, count
        )
        holder.span.text = holder.itemView.context.getString(
            R.string.history_span,
            Fmt.time(night.startedAt),
            Fmt.time(night.endedAt),
            Fmt.duration(night.effectiveRecordedMs())
        )
        holder.score.text = night.score.toString()
        holder.card.setOnClickListener { onOpenClips(night) }
        holder.report.setOnClickListener { onOpenReport(night) }
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val card: MaterialCardView = view as MaterialCardView
        val day: TextView = view.findViewById(R.id.tvDay)
        val month: TextView = view.findViewById(R.id.tvMonth)
        val summary: TextView = view.findViewById(R.id.tvSummary)
        val span: TextView = view.findViewById(R.id.tvSpan)
        val score: TextView = view.findViewById(R.id.tvScore)
        val report: TextView = view.findViewById(R.id.tvReport)
    }
}
