package com.swiftplayer.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 本地视频帧缩略图提取（v2.6.0）。
 *
 * - 列表滚动必须流畅：抽帧放 IO 线程，结果按「路径+尺寸」进内存 LRU；
 * - 同一文件并发请求只跑一次（[inFlight] 去重），避免 RecyclerView 复用时重复解码；
 * - 抽帧失败（损坏/不支持的编码）返回 null，调用方退回占位图，绝不抛异常打断列表。
 */
class LocalThumbnailLoader(context: Context) {

    companion object {
        private const val CACHE_ENTRIES = 96
        /** 列表缩略图目标尺寸（px），与 item_video 的 148×84dp 匹配 */
        const val THUMB_WIDTH = 296
        const val THUMB_HEIGHT = 168
    }

    private val appContext = context.applicationContext

    private val memoryCache = object : LruCache<String, Bitmap>(CACHE_ENTRIES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    private val inFlight = ConcurrentHashMap<String, Boolean>()

    /** 内存缓存命中（主线程可直接读，不触发解码） */
    fun cached(file: File): Bitmap? = memoryCache.get(cacheKey(file))

    private fun cacheKey(file: File): String = "${file.absolutePath}#${file.lastModified()}"

    /**
     * 提取一帧（默认取片长 20% 处，避开纯黑片头）。
     * 必须在协程中调用；已有缓存直接返回。
     */
    suspend fun load(file: File): Bitmap? {
        val key = cacheKey(file)
        memoryCache.get(key)?.let { return it }

        // 同一文件正在解码：让出，避免并发重复抽帧
        if (inFlight.putIfAbsent(key, true) != null) return null
        try {
            val bitmap = withContext(Dispatchers.IO) { extract(file) }
            if (bitmap != null) memoryCache.put(key, bitmap)
            return bitmap
        } finally {
            inFlight.remove(key)
        }
    }

    private fun extract(file: File): Bitmap? {
        if (!file.exists() || !file.canRead() || file.length() <= 0) return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, Uri.fromFile(file))
            val durationMs = retriever
                .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            // 片长可用就取 20% 处，否则取第 1 秒
            val timeUs = if (durationMs > 4_000L) {
                durationMs * 200L
            } else {
                1_000_000L
            }
            retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                THUMB_WIDTH,
                THUMB_HEIGHT
            )
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun clear() {
        memoryCache.evictAll()
        inFlight.clear()
    }
}
