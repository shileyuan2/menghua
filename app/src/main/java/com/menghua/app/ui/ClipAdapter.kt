package com.menghua.app.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.menghua.app.R
import com.menghua.app.data.SoundEvent
import com.menghua.app.data.SoundType
import com.menghua.app.util.Fmt
import com.menghua.app.view.WaveformView

class ClipAdapter(
    private val nightStart: Long,
    private val onPlay: (SoundEvent) -> Unit,
    private val onShare: (SoundEvent) -> Unit
) : RecyclerView.Adapter<ClipAdapter.VH>() {

    private var items: List<SoundEvent> = emptyList()
    private var playingId: Long = -1

    fun submit(list: List<SoundEvent>) {
        items = list
        notifyDataSetChanged()
    }

    fun setPlaying(id: Long) {
        playingId = id
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_clip, parent, false)
        return VH(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val event = items[position]
        holder.time.text = Fmt.time(nightStart + event.startMs)
        holder.type.text = SoundType.label(event.type)
        holder.type.setTextColor(typeColor(event.type))
        holder.duration.text = "时长 ${Fmt.clock(event.durationMs)}"
        holder.waveform.setPeaks(event.peakValues())
        holder.play.alpha = if (event.id == playingId) 0.45f else 1f
        holder.play.setOnClickListener { onPlay(event) }
        holder.share.setOnClickListener { onShare(event) }
    }

    private fun typeColor(type: String): Int = when (type) {
        SoundType.DREAM -> 0xFFFF9F5A.toInt()
        SoundType.SNORE -> 0xFF6E8BFF.toInt()
        SoundType.COUGH -> 0xFFFF6B6B.toInt()
        SoundType.BRUXISM -> 0xFF8B6EFF.toInt()
        else -> 0xFF8A96AB.toInt()
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val time: TextView = view.findViewById(R.id.tvTime)
        val type: TextView = view.findViewById(R.id.tvType)
        val duration: TextView = view.findViewById(R.id.tvDuration)
        val waveform: WaveformView = view.findViewById(R.id.waveform)
        val play: ImageButton = view.findViewById(R.id.btnPlay)
        val share: ImageButton = view.findViewById(R.id.btnShare)
    }
}
