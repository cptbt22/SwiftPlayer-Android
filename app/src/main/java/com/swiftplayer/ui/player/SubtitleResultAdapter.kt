package com.swiftplayer.ui.player

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.swiftplayer.R
import com.swiftplayer.data.subtitle.SubtitleCandidate
import com.swiftplayer.databinding.ItemSubtitleResultBinding

/** 字幕搜索结果列表适配器（v2.6.0） */
class SubtitleResultAdapter(
    private val onClick: (SubtitleCandidate) -> Unit
) : ListAdapter<SubtitleCandidate, SubtitleResultAdapter.ViewHolder>(Diff()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemSubtitleResultBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemSubtitleResultBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(item: SubtitleCandidate) {
            binding.subName.text = item.name

            val meta = buildList {
                if (item.languages.isNotBlank()) add(item.languages)
                add(item.format.uppercase())
            }.joinToString(" · ")
            binding.subMeta.text = meta

            binding.subMatchBadge.visibility =
                if (item.isHashMatch) View.VISIBLE else View.GONE

            binding.root.setOnClickListener { onClick(item) }
        }
    }

    class Diff : DiffUtil.ItemCallback<SubtitleCandidate>() {
        override fun areItemsTheSame(oldItem: SubtitleCandidate, newItem: SubtitleCandidate) =
            oldItem.url == newItem.url

        override fun areContentsTheSame(oldItem: SubtitleCandidate, newItem: SubtitleCandidate) =
            oldItem == newItem
    }
}
