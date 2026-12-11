package com.swiftplayer.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.swiftplayer.data.net.DnsProvider
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 播放引擎封装（v2.6.0：移除 SMB 分支）
 * - 本地：file:// / content://
 * - Emby 网络流：http(s)://，经 OkHttp 数据源（统一超时/连接池）
 */
class PlayerEngine(private val context: Context) {

    private var player: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var listener: Player.Listener? = null

    /**
     * 视频流与 API 共用同一套 DNS 解析（系统 DNS 优先、失败回退 DoH）。
     * 不配 dns 的话，Emby 域名在部分网络上解析不出地址，播放会直接失败——
     * 封面空白只是看不了图，这里会直接黑屏。
     * 超时比 API 放宽：视频是大块连续读，弱网下 10s 建连不够。
     */
    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(DnsProvider.smart)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /**
     * 网络缓冲策略：
     * - 15s 起播 / 60s 上限，降低 seek 后等待与内存压力；
     * - 45s 回看缓冲，快进过头往回拖时尽量命中已缓冲区间。
     */
    private val loadControl: LoadControl by lazy {
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 60_000, 800, 1_500)
            .setBackBuffer(45_000, true)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
    }

    /** 默认数据源：file/content 本地，http(s) 经 OkHttp */
    private val defaultDataSourceFactory: DataSource.Factory by lazy {
        DefaultDataSource.Factory(context, OkHttpDataSource.Factory(okHttpClient))
    }

    val currentPosition: Long
        get() = player?.currentPosition ?: 0

    val duration: Long
        get() = player?.duration ?: 0

    val isPlaying: Boolean
        get() = player?.isPlaying == true

    val playbackSpeed: Float
        get() = player?.playbackParameters?.speed ?: 1f

    fun create(): ExoPlayer {
        // 不再限制最大视频分辨率（移除历史 SD 上限）：交给设备能力自动选择最佳轨道
        trackSelector = DefaultTrackSelector(context)

        return ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector!!)
            .setMediaSourceFactory(DefaultMediaSourceFactory(defaultDataSourceFactory))
            .setLoadControl(loadControl)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { player = it }
    }

    fun getPlayer(): ExoPlayer? = player

    fun setListener(listener: Player.Listener) {
        this.listener = listener
        player?.addListener(listener)
    }

    /**
     * 播放指定 URI。
     * @param headers 可选请求头（非空时使用独立的 OkHttp 数据源注入）
     * @param subtitleConfigs 可选外挂字幕配置（side-load，如 Emby 字幕流）
     */
    fun play(
        uri: Uri,
        title: String = "",
        headers: Map<String, String> = emptyMap(),
        subtitleConfigs: List<MediaItem.SubtitleConfiguration> = emptyList()
    ) {
        val builder = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .build()
            )
        if (subtitleConfigs.isNotEmpty()) {
            builder.setSubtitleConfigurations(subtitleConfigs)
        }
        val mediaItem = builder.build()

        val factory: DataSource.Factory = if (headers.isEmpty()) {
            defaultDataSourceFactory
        } else {
            DefaultDataSource.Factory(
                context,
                OkHttpDataSource.Factory(okHttpClient).setDefaultRequestProperties(headers)
            )
        }
        val mediaSource = DefaultMediaSourceFactory(factory).createMediaSource(mediaItem)

        // 网络流用 CLOSEST_SYNC：seek 直接落到最近关键帧，明显降低拖动后的等待；本地保持精确 seek。
        val seekParams = when (uri.scheme) {
            "http", "https" -> SeekParameters.CLOSEST_SYNC
            else -> SeekParameters.EXACT
        }

        player?.apply {
            setSeekParameters(seekParams)
            setMediaSource(mediaSource)
            prepare()
            play()
        }
    }

    /**
     * v2.6.0：为当前播放中的媒体追加外挂字幕（字幕搜索下载后调用）。
     * 不重置播放位置：重建 MediaItem 时保留原 URI 与已有字幕轨，再叠加新字幕。
     */
    fun addSubtitle(config: MediaItem.SubtitleConfiguration) {
        val p = player ?: return
        val current = p.currentMediaItem ?: return
        val existing = current.localConfiguration?.subtitleConfigurations.orEmpty()
        if (existing.any { it.uri == config.uri }) return

        val merged = existing + config
        val builder = MediaItem.Builder()
            .setUri(current.localConfiguration?.uri ?: return)
            .setMediaMetadata(current.mediaMetadata)
        if (merged.isNotEmpty()) builder.setSubtitleConfigurations(merged)

        val position = p.currentPosition
        val playWhenReady = p.playWhenReady
        p.setMediaItem(builder.build())
        p.prepare()
        p.seekTo(position)
        p.playWhenReady = playWhenReady
    }

    fun playPause() {
        player?.let {
            if (it.isPlaying) it.pause() else it.play()
        }
    }

    fun seekTo(position: Long) {
        player?.seekTo(position)
    }

    fun seekRelative(deltaMs: Long) {
        player?.let {
            val dur = it.duration
            val target = if (dur > 0) {
                (it.currentPosition + deltaMs).coerceIn(0, dur)
            } else {
                (it.currentPosition + deltaMs).coerceAtLeast(0)
            }
            it.seekTo(target)
        }
    }

    fun setSpeed(speed: Float) {
        player?.playbackParameters = PlaybackParameters(speed)
    }

    fun release() {
        listener?.let { player?.removeListener(it) }
        player?.release()
        player = null
        trackSelector = null
    }
}
