package com.swiftplayer.ui.components

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.swiftplayer.data.emby.EmbyPerson
import com.swiftplayer.databinding.ItemEmbyCastBinding

/**
 * 详情页演员横向列表适配器（v2.6.0）。
 * 点击回调把 [EmbyPerson] 交给上层，上层据此拉取该演员的全部影片。
 */
class EmbyCastAdapter(
    private val onClick: (EmbyPerson) -> Unit,
    private val urlBuilder: (EmbyPerson) -> String?
) : ListAdapter<EmbyPerson, EmbyCastAdapter.ViewHolder>(CastDiff()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemEmbyCastBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: ViewHolder) {
        super.onViewRecycled(holder)
        Glide.with(holder.binding.castAvatar).clear(holder.binding.castAvatar)
    }

    inner class ViewHolder(val binding: ItemEmbyCastBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(person: EmbyPerson) {
            binding.castName.text = person.name
            // 角色名：空则隐藏该行，保持条目高度一致
            if (person.role.isBlank()) {
                binding.castRole.visibility = View.GONE
            } else {
                binding.castRole.visibility = View.VISIBLE
                binding.castRole.text = person.role
            }

            val url = urlBuilder(person)
            if (url.isNullOrEmpty()) {
                // 无头像：清空并保留占位底色，避免残留上一条目的图
                Glide.with(binding.castAvatar).clear(binding.castAvatar)
                binding.castAvatar.setImageDrawable(null)
            } else {
                Glide.with(binding.castAvatar)
                    .load(url)
                    .override(160, 160)
                    .centerCrop()
                    .into(binding.castAvatar)
            }

            binding.root.setOnClickListener { onClick(person) }
        }
    }

    class CastDiff : DiffUtil.ItemCallback<EmbyPerson>() {
        override fun areItemsTheSame(oldItem: EmbyPerson, newItem: EmbyPerson) =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: EmbyPerson, newItem: EmbyPerson) =
            oldItem == newItem
    }
}
