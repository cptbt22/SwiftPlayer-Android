package com.swiftplayer.ui.components

import android.media.MediaMetadataRetriever
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.swiftplayer.data.local.BrowseItem
import com.swiftplayer.data.local.FolderItem
import com.swiftplayer.data.model.VideoItem
import com.swiftplayer.databinding.ItemFolderBinding
import com.swiftplayer.databinding.ItemVideoBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File

/**
 * 本地目录浏览适配器（v2.6.0：视频条目显示真实帧预览 + 时长角标）。
 *
 * 抽帧与时长读取都放 IO 线程（[LocalThumbnailLoader]），ViewHolder 绑定只做「命中缓存直接显示」，
 * 未命中时启动协程并在回调里校验条目是否仍绑定同一文件，避免 RecyclerView 复用串图。
 */
class FolderBrowseAdapter(
    private val onFolderClick: (BrowseItem.Folder) -> Unit,
    private val onVideoClick: (VideoItem) -> Unit
) : ListAdapter<BrowseItem, RecyclerView.ViewHolder>(BrowseItemDiffCallback()) {

    companion object {
        private const val TYPE_FOLDER = 0
        private const val TYPE_VIDEO = 1
    }

    /** 用 Application 上下文，Adapter 不持有 Activity，避免泄漏 */
    private val loader = LocalThumbnailLoader(com.swiftplayer.App.instance)

    /** 适配器级作用域：随 Adapter 生命周期取消，避免 Fragment 销毁后仍在解码 */
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun getItemViewType(position: Int): Int {
        return when (getItem(position)) {
            is BrowseItem.Folder -> TYPE_FOLDER
            is BrowseItem.Video -> TYPE_VIDEO
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        return when (viewType) {
            TYPE_FOLDER -> FolderViewHolder(
                ItemFolderBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            )
            else -> VideoViewHolder(
                ItemVideoBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            )
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = getItem(position)) {
            is BrowseItem.Folder -> (holder as FolderViewHolder).bind(item)
            is BrowseItem.Video -> (holder as VideoViewHolder).bind(item)
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        super.onViewRecycled(holder)
        if (holder is VideoViewHolder) holder.cancelPending()
    }

    /** 供 Fragment 在销毁时调用，释放内存缓存与协程 */
    fun release() {
        scope.cancel()
        loader.clear()
    }

    inner class FolderViewHolder(
        private val binding: ItemFolderBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: BrowseItem.Folder) {
            binding.folderName.text = item.file.name
            binding.videoCount.text = if (item.videoCount > 0) {
                "${item.videoCount} 个视频"
            } else {
                "空文件夹"
            }
            binding.root.setOnClickListener { onFolderClick(item) }
        }
    }

    inner class VideoViewHolder(
        private val binding: ItemVideoBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        private var job: Job? = null
        private var boundPath: String? = null

        fun bind(item: BrowseItem.Video) {
            val file = item.file
            boundPath = file.absolutePath
            job?.cancel()

            val videoItem = VideoItem(
                id = file.absolutePath.hashCode().toLong(),
                title = file.nameWithoutExtension,
                path = file.absolutePath,
                uri = android.net.Uri.fromFile(file),
                duration = 0L,
                size = file.length(),
                mimeType = "video/*",
                dateAdded = file.lastModified()
            )

            binding.title.text = videoItem.title
            binding.size.text = videoItem.sizeText
            binding.resolution.text = ""
            binding.path.text = videoItem.path
            binding.duration.text = ""
            binding.durationOverlay.visibility = View.GONE

            // 缓存命中：直接上屏，列表滚动零等待
            val cached = loader.cached(file)
            if (cached != null) {
                binding.thumbnail.setImageBitmap(cached)
                binding.playBadge.visibility = View.GONE
            } else {
                binding.thumbnail.setImageDrawable(null)
                binding.playBadge.visibility = View.VISIBLE
            }

            binding.root.setOnClickListener { onVideoClick(videoItem) }

            job = scope.launch {
                val bitmap = loader.load(file)
                val duration = if (bitmap == null) 0L else readDuration(file)
                // 校验条目未被复用替换
                if (boundPath != file.absolutePath) return@launch
                if (bitmap != null) {
                    binding.thumbnail.setImageBitmap(bitmap)
                    binding.playBadge.visibility = View.GONE
                }
                if (duration > 0) {
                    binding.duration.text = VideoItem.formatDuration(duration)
                    binding.durationOverlay.text = VideoItem.formatDuration(duration)
                    binding.durationOverlay.visibility = View.VISIBLE
                }
            }
        }

        fun cancelPending() {
            job?.cancel()
            job = null
            boundPath = null
        }

        private fun readDuration(file: File): Long {
            return try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(file.absolutePath)
                val d = retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                retriever.release()
                d
            } catch (_: Exception) {
                0L
            }
        }
    }
}

class FolderShortcutAdapter(
    private val onClick: (FolderItem) -> Unit
) : ListAdapter<FolderItem, FolderShortcutAdapter.ViewHolder>(FolderDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemFolderBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(
        private val binding: ItemFolderBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: FolderItem) {
            binding.folderName.text = item.displayName
            binding.videoCount.text = if (item.videoCount > 0) {
                "${item.videoCount} 个视频"
            } else {
                "无视频"
            }
            binding.root.setOnClickListener { onClick(item) }
        }
    }
}

class BrowseItemDiffCallback : DiffUtil.ItemCallback<BrowseItem>() {
    override fun areItemsTheSame(oldItem: BrowseItem, newItem: BrowseItem): Boolean {
        return when {
            oldItem is BrowseItem.Folder && newItem is BrowseItem.Folder ->
                oldItem.file.absolutePath == newItem.file.absolutePath
            oldItem is BrowseItem.Video && newItem is BrowseItem.Video ->
                oldItem.file.absolutePath == newItem.file.absolutePath
            else -> false
        }
    }

    override fun areContentsTheSame(oldItem: BrowseItem, newItem: BrowseItem) = oldItem == newItem
}

class FolderDiffCallback : DiffUtil.ItemCallback<FolderItem>() {
    override fun areItemsTheSame(oldItem: FolderItem, newItem: FolderItem) =
        oldItem.file.absolutePath == newItem.file.absolutePath
    override fun areContentsTheSame(oldItem: FolderItem, newItem: FolderItem) = oldItem == newItem
}
