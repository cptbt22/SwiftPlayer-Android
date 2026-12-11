package com.swiftplayer.data.subtitle

import android.content.Context
import android.net.Uri
import com.swiftplayer.data.net.DnsProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** 一条可下载的候选字幕 */
data class SubtitleCandidate(
    val name: String,
    val url: String,
    val format: String,
    /** 语言描述，如「简体」；接口未返回时为空 */
    val languages: String = "",
    /** 迅雷 CID（用于标记「文件精确匹配」）；为空表示仅片名匹配 */
    val cid: String = "",
    /** 下载量 / 评分，接口未提供时为 0 */
    val score: Int = 0
) {
    /** 是否与当前播放文件的 CID 精确匹配 */
    val isHashMatch: Boolean get() = cid.isNotEmpty()
}

/**
 * 迅雷影音字幕库（v2.6.0）。
 *
 * 两个接口（实测 2026-12 均可用）：
 * 1. **CID 精确匹配**：`http://subtitle.kankan.xunlei.com:8000/subxl/{cid}.json`
 *    cid 为迅雷文件特征码（取文件头/中/尾三段共 0xf000 字节做 SHA1）。
 *    需要能读到文件字节：本地文件直接读，Emby 流走 HTTP Range。
 * 2. **片名搜索**：`https://api-shoulei-ssl.xunlei.com/oracle/subtitle?name={片名}`
 *    无需文件，适用于流媒体；返回条目里带 cid，可用于标记是否精确匹配。
 *
 * 两条路都走 [DnsProvider.smart]，与 Emby / 视频流 / 图片同源解析，避免「接口通、下载挂」。
 */
class ThunderSubtitleRepository(private val context: Context) {

    companion object {
        private const val CID_API = "http://subtitle.kankan.xunlei.com:8000/subxl/%s.json"
        private const val NAME_API = "https://api-shoulei-ssl.xunlei.com/oracle/subtitle?name=%s"

        /** 迅雷 CID 采样：三段各 0x5000 字节，合计 0xf000 */
        private const val SEGMENT = 0x5000
        private const val TOTAL = 0xf000

        private val SUPPORTED_FORMATS = setOf("srt", "ass", "ssa")

        /** 文件名里的常见噪声（分辨率/编码/发布组），去掉后更容易命中片名搜索 */
        private val NOISE_REGEX = Regex(
            """\b(1080p|720p|2160p|4k|x264|x265|h264|h265|hevc|bluray|bdrip|webrip|web-dl|hdrip|dvdrip|hdtv|aac|ac3|dts|remux|repack|proper|internal|limited|multi|chs|cht|gb|big5)\b""",
            RegexOption.IGNORE_CASE
        )
    }

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(DnsProvider.smart)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    // ---- 搜索 ----

    /**
     * 按片名搜索（不依赖文件）。
     * @param rawTitle 播放标题或文件名，函数内部会清洗噪声
     * @param knownCid 若已知当前文件 CID，用于把精确匹配的条目排到前面
     */
    suspend fun searchByName(rawTitle: String, knownCid: String = ""): Result<List<SubtitleCandidate>> =
        withContext(Dispatchers.IO) {
            val keyword = cleanTitle(rawTitle)
            if (keyword.isBlank()) {
                return@withContext Result.success(emptyList())
            }
            val url = NAME_API.format(encode(keyword))
            try {
                client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(Exception("HTTP ${resp.code}"))
                    }
                    val text = resp.body?.string().orEmpty()
                    Result.success(parseNameResponse(text, knownCid))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /** 按文件 CID 精确匹配（本地文件） */
    suspend fun searchByLocalFile(file: File): Result<List<SubtitleCandidate>> =
        withContext(Dispatchers.IO) {
            val cid = computeCidLocal(file)
                ?: return@withContext Result.success(emptyList())
            searchByCid(cid)
        }

    /**
     * 按文件 CID 精确匹配（HTTP 流，Emby）。
     * 通过 Range 请求只取三段字节，不下载整个文件。
     */
    suspend fun searchByHttpStream(url: String, headers: Map<String, String> = emptyMap()): Result<List<SubtitleCandidate>> =
        withContext(Dispatchers.IO) {
            val cid = computeCidHttp(url, headers)
                ?: return@withContext Result.success(emptyList())
            searchByCid(cid)
        }

    private suspend fun searchByCid(cid: String): Result<List<SubtitleCandidate>> =
        withContext(Dispatchers.IO) {
            try {
                client.newCall(Request.Builder().url(CID_API.format(cid)).build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(Exception("HTTP ${resp.code}"))
                    }
                    val text = resp.body?.string().orEmpty()
                    Result.success(parseCidResponse(text, cid))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // ---- 下载 ----

    /**
     * 下载字幕到应用缓存目录，返回本地文件。
     * 下载内容若不是合法字幕（返回了错误页/空包）视为失败，不写脏文件。
     */
    suspend fun download(candidate: SubtitleCandidate): Result<File> = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(candidate.url).build()).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Result.failure(Exception("HTTP ${resp.code}"))
                val bytes = resp.body?.bytes() ?: return@withContext Result.failure(Exception("空响应"))
                if (bytes.size < 16) return@withContext Result.failure(Exception("字幕内容为空"))

                val dir = File(context.cacheDir, "subtitles").apply { mkdirs() }
                val ext = candidate.format.lowercase().ifEmpty { "srt" }
                val safeName = candidate.name
                    .substringAfterLast('/')
                    .replace(Regex("""[\\/:*?"<>|]"""), "_")
                    .let { if (it.endsWith(".$ext", true)) it else "$it.$ext" }
                val out = File(dir, safeName)
                out.writeBytes(bytes)
                Result.success(out)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // ---- CID 计算 ----

    /** 本地文件 CID：文件 < 0xf000 时整文件哈希，否则取头/三分之一处/尾三段 */
    private fun computeCidLocal(file: File): String? {
        if (!file.exists() || !file.canRead() || file.length() <= 0) return null
        return try {
            val size = file.length()
            val buffer = ByteArray(TOTAL)
            java.io.RandomAccessFile(file, "r").use { raf ->
                if (size < TOTAL) {
                    val n = readFully(raf, buffer, 0, size.toInt())
                    sha1Hex(buffer, 0, n.coerceAtLeast(0))
                } else {
                    raf.seek(0)
                    readFully(raf, buffer, 0, SEGMENT)
                    raf.seek(size / 3)
                    readFully(raf, buffer, SEGMENT, SEGMENT)
                    raf.seek(size - SEGMENT)
                    readFully(raf, buffer, SEGMENT * 2, SEGMENT)
                    sha1Hex(buffer, 0, TOTAL)
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    /** 读满指定长度（单次 read 可能短读，CID 必须按满字节算） */
    private fun readFully(raf: java.io.RandomAccessFile, buffer: ByteArray, offset: Int, length: Int): Int {
        var total = 0
        while (total < length) {
            val n = raf.read(buffer, offset + total, length - total)
            if (n <= 0) break
            total += n
        }
        return total
    }

    /** HTTP 流 CID：Range 取三段；服务端不支持 Range 或取不到长度时返回 null */
    private fun computeCidHttp(url: String, headers: Map<String, String>): String? {
        return try {
            // 先用 bytes=0-0 探测总长度（Content-Range: bytes 0-0/总长）
            val probe = Request.Builder().url(url).apply {
                headers.forEach { (k, v) -> header(k, v) }
                header("Range", "bytes=0-0")
            }.build()

            val total = client.newCall(probe).execute().use { resp ->
                val cr = resp.header("Content-Range") ?: return null
                cr.substringAfter('/', "").toLongOrNull() ?: return null
            }
            if (total <= 0) return null

            val buffer = ByteArray(TOTAL)
            if (total < TOTAL) {
                val bytes = fetchRange(url, headers, 0, total - 1) ?: return null
                val n = bytes.size.coerceAtMost(TOTAL)
                System.arraycopy(bytes, 0, buffer, 0, n)
                return sha1Hex(buffer, 0, n)
            }

            val head = fetchRange(url, headers, 0, SEGMENT - 1L) ?: return null
            val mid = fetchRange(url, headers, total / 3, total / 3 + SEGMENT - 1) ?: return null
            val tail = fetchRange(url, headers, total - SEGMENT, total - 1) ?: return null

            copyInto(buffer, 0, head)
            copyInto(buffer, SEGMENT, mid)
            copyInto(buffer, SEGMENT * 2, tail)
            sha1Hex(buffer, 0, TOTAL)
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchRange(url: String, headers: Map<String, String>, from: Long, to: Long): ByteArray? {
        return try {
            val req = Request.Builder().url(url).apply {
                headers.forEach { (k, v) -> header(k, v) }
                header("Range", "bytes=$from-$to")
            }.build()
            client.newCall(req).execute().use { resp ->
                if (resp.code != 206 && !resp.isSuccessful) return null
                resp.body?.bytes()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun copyInto(target: ByteArray, offset: Int, source: ByteArray) {
        val n = source.size.coerceAtMost(target.size - offset)
        if (n > 0) System.arraycopy(source, 0, target, offset, n)
    }

    private fun sha1Hex(data: ByteArray, offset: Int, length: Int): String {
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update(data, offset, length)
        return digest.digest().joinToString("") { "%02X".format(it) }
    }

    // ---- 解析 ----

    /** CID 接口：{"sublist":[{"sname":..,"surl":..,"language":..,"rate":..}]} */
    private fun parseCidResponse(text: String, cid: String): List<SubtitleCandidate> {
        if (text.isBlank()) return emptyList()
        return try {
            val arr = JSONObject(text).optJSONArray("sublist") ?: return emptyList()
            val list = mutableListOf<SubtitleCandidate>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("sname")
                val url = o.optString("surl")
                if (name.isBlank() || url.isBlank()) continue
                val format = extractFormat(name) ?: continue
                list.add(
                    SubtitleCandidate(
                        name = name,
                        url = url,
                        format = format,
                        languages = o.optString("language"),
                        cid = cid,
                        score = o.optString("rate").toDoubleOrNull()?.toInt() ?: 0
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** 片名接口：{"code":0,"data":[{"name","url","ext","languages":[..],"cid","score"}]} */
    private fun parseNameResponse(text: String, knownCid: String): List<SubtitleCandidate> {
        if (text.isBlank()) return emptyList()
        return try {
            val data: JSONArray = JSONObject(text).optJSONArray("data") ?: return emptyList()
            val seen = mutableSetOf<String>()
            val list = mutableListOf<SubtitleCandidate>()
            for (i in 0 until data.length()) {
                val o = data.optJSONObject(i) ?: continue
                val name = o.optString("name")
                val url = o.optString("url")
                if (name.isBlank() || url.isBlank()) continue
                if (!seen.add(url)) continue // 按下载链接去重
                val format = extractFormat(o.optString("ext")) ?: extractFormat(name) ?: continue
                val langs = o.optJSONArray("languages")?.let { arr ->
                    (0 until arr.length()).joinToString("/") { arr.optString(it) }
                }.orEmpty()
                list.add(
                    SubtitleCandidate(
                        name = name,
                        url = url,
                        format = format,
                        languages = langs,
                        cid = o.optString("cid"),
                        score = o.optInt("score", 0)
                    )
                )
            }
            // 排序：CID 精确匹配 > 简体优先 > 原始顺序
            list.sortedWith(
                compareByDescending<SubtitleCandidate> {
                    knownCid.isNotEmpty() && it.cid.equals(knownCid, ignoreCase = true)
                }.thenByDescending { it.languages.contains("简体") }
            )
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun extractFormat(text: String?): String? {
        if (text.isNullOrBlank()) return null
        val lower = text.lowercase()
        return when {
            lower.contains("ass") -> "ass"
            lower.contains("ssa") -> "ssa"
            lower.contains("srt") -> "srt"
            else -> null
        }
    }

    /** 清洗片名：去扩展名、去发布组/分辨率噪声、去括号内容，压缩空白 */
    fun cleanTitle(raw: String): String {
        var t = raw.trim()
        if (t.isEmpty()) return ""
        // 去扩展名
        t = t.substringBeforeLast('.', t)
        // 去掉 [...] (...) {...} 里的内容（发布组/年份/编码）
        t = t.replace(Regex("""[\[\(\{][^\]\)\}]*[\]\)\}]"""), " ")
        // 去掉常见噪声词
        t = NOISE_REGEX.replace(t, " ")
        // 去掉分隔符
        t = t.replace(Regex("""[_\-.]+"""), " ")
        t = t.replace(Regex("""\s+"""), " ").trim()
        return t
    }

    private fun encode(s: String): String = try {
        java.net.URLEncoder.encode(s, "UTF-8")
    } catch (_: Exception) {
        s
    }

    /** 供调用方判断某 URI 是否为本地文件（可算 CID） */
    fun localFileOf(uri: Uri): File? {
        if (uri.scheme != null && uri.scheme != "file") return null
        val path = uri.path ?: return null
        val f = File(path)
        return if (f.exists() && f.canRead()) f else null
    }
}
