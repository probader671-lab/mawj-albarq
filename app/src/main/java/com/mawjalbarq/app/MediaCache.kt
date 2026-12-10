@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.mawjalbarq.app

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

private val Context.smartPrefetchDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "smart_video_prefetch"
)

private data class PrefetchRecord(
    val videoId: String,
    val resolvedUrl: String,
    val cachedBytes: Long,
    val hlsWarmed: Boolean,
    val tailWarmed: Boolean = false,
    val fullyCached: Boolean = false,
    val updatedAtMs: Long
)

private data class ReadCacheResult(
    val bytes: Long,
    val captured: ByteArray?,
    val hitEof: Boolean,
    val interruptedForPlayback: Boolean = false
)

/**
 * Smart disk + Jetpack DataStore video pre-fetching engine.
 * Works incrementally in small resumable chunks: if any part of a clip is already saved
 * locally in SimpleCache, it resumes from that exact byte offset instead of restarting.
 */
object MediaCache {
    private const val DEFAULT_LOOKAHEAD = 6
    private const val CHUNK_BYTES = 512L * 1024 // 512 KB incremental committed chunks for responsive yielding
    private const val IMMEDIATE_MP4_BYTES = 4L * 1024 * 1024
    private const val LOOKAHEAD_MP4_BYTES = 1_536L * 1024
    private const val IMMEDIATE_HLS_SEGMENTS = 2
    private const val LOOKAHEAD_HLS_SEGMENTS = 1
    private const val HLS_SEGMENT_MAX_BYTES = 6L * 1024 * 1024
    private const val HLS_TOTAL_MAX_BYTES = 10L * 1024 * 1024
    private const val RECORD_TTL_MS = 24L * 60 * 60 * 1000
    private const val MAX_STORED_RECORDS = 220

    private val KEY_RECORDS_JSON = stringPreferencesKey("prefetch_records_json")
    private val KEY_QUEUE_JSON = stringPreferencesKey("lookahead_queue_json")
    private val KEY_LAST_INDEX = intPreferencesKey("last_active_clip_index")
    private val KEY_LAST_VIDEO_ID = stringPreferencesKey("last_active_video_id")
    private val KEY_UPDATED_AT = longPreferencesKey("prefetch_updated_at_ms")

    private var cache: SimpleCache? = null
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var bgJob: Job? = null
    private var lastQueueKey: String? = null
    private val transferMutex = Mutex()

    private val stateMutex = Mutex()
    private val inFlightUrls = ConcurrentHashMap.newKeySet<String>()
    private var loadedFromStore = false
    private val records = LinkedHashMap<String, PrefetchRecord>()

    @Synchronized
    private fun cache(ctx: Context): SimpleCache = cache ?: SimpleCache(
        File(ctx.applicationContext.cacheDir, "media3_mawj").apply { mkdirs() },
        LeastRecentlyUsedCacheEvictor(900L * 1024 * 1024),
        StandaloneDatabaseProvider(ctx.applicationContext)
    ).also { cache = it }

    private data class PlaybackPriority(val url: String?, val mayPrefetch: Boolean)
    @Volatile
    private var priority = PlaybackPriority(null, true)

    fun setActivePlayback(url: String?, ready: Boolean, needsBandwidth: Boolean = !ready) {
        priority = PlaybackPriority(url, ready && !needsBandwidth)
    }

    private suspend fun waitForBandwidth() {
        while (!hasBandwidth()) {
            coroutineContext.ensureActive()
            delay(125)
        }
    }

    private fun hasBandwidth(): Boolean = priority.mayPrefetch

    private fun upstreamHttpFactory(prefetch: Boolean = false): DefaultHttpDataSource.Factory = DefaultHttpDataSource.Factory()
        .setUserAgent("MawjAlbarq/1.0 (Linux; Android)")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(if (prefetch) 4_000 else 10_000)
        .setReadTimeoutMs(if (prefetch) 4_000 else 15_000)

    fun cacheFactory(ctx: Context, prefetch: Boolean = false): CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cache(ctx))
        .setUpstreamDataSourceFactory(DefaultDataSource.Factory(ctx.applicationContext, upstreamHttpFactory(prefetch)))
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** Cache MP4 and HLS media segments; only bypass dynamic playlist manifests so tokens stay fresh without breaking caching. */
    fun factory(ctx: Context): DataSource.Factory {
        val cached = cacheFactory(ctx)
        val plain = DefaultDataSource.Factory(ctx.applicationContext, upstreamHttpFactory())
        return DataSource.Factory { RoutingDataSource(cached.createDataSource(), plain.createDataSource()) }
    }

    private class RoutingDataSource(private val cached: DataSource, private val plain: DataSource) : DataSource {
        private var cur: DataSource = cached
        private var opened = false
        override fun addTransferListener(l: androidx.media3.datasource.TransferListener) { cached.addTransferListener(l); plain.addTransferListener(l) }
        override fun open(dataSpec: DataSpec): Long {
            val uriStr = dataSpec.uri.toString()
            val host = dataSpec.uri.host?.lowercase().orEmpty()
            val isDynamicManifest = uriStr.contains(".m3u8", ignoreCase = true) ||
                (host.endsWith("vcdn.me") && uriStr.contains("/playback/", ignoreCase = true))
            cur = if (isDynamicManifest) plain else cached
            opened = true
            return cur.open(dataSpec)
        }
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = cur.read(buffer, offset, length)
        override fun getUri(): Uri? = cur.uri
        override fun getResponseHeaders(): Map<String, List<String>> = cur.responseHeaders
        override fun close() {
            if (opened) {
                opened = false
                cur.close()
            }
        }
    }

    @Synchronized
    fun cancelPrefetch() {
        bgJob?.cancel()
        bgJob = null
        lastQueueKey = null
    }

    /** Fire-and-forget background pre-fetch that avoids restarting if the same queue is already running. */
    @Synchronized
    fun launchSmartPrefetch(
        ctx: Context,
        videos: List<Video>,
        currentIndex: Int,
        lookahead: Int = DEFAULT_LOOKAHEAD
    ) {
        val appCtx = ctx.applicationContext
        val snapshot = videos.toList()
        val key = "$currentIndex|${snapshot.getOrNull(currentIndex + 1)?.id.orEmpty()}|${snapshot.size}|$lookahead"
        if (bgJob?.isActive == true && lastQueueKey == key) return
        lastQueueKey = key
        bgJob?.cancel()
        bgJob = bgScope.launch {
            transferMutex.withLock { smartPrefetchNext(appCtx, snapshot, currentIndex, lookahead) }
        }
    }

    /** Warm up to two upcoming clips, nearest first, while playback has room. */
    private suspend fun smartPrefetchNext(
        ctx: Context,
        videos: List<Video>,
        currentIndex: Int,
        lookahead: Int = DEFAULT_LOOKAHEAD
    ) = withContext(Dispatchers.IO) {
        if (videos.isEmpty()) return@withContext
        val appCtx = ctx.applicationContext
        ensureLoaded(appCtx)

        val upcoming = videos.drop((currentIndex + 1).coerceAtLeast(0))
            .filter { it.url.startsWith("http") && (!Media.isVcdn(it.url) || VcdnMode.on) }
            .take(lookahead.coerceIn(1, 2))
        if (upcoming.isEmpty()) return@withContext

        saveQueueSnapshot(
            ctx = appCtx,
            currentIndex = currentIndex,
            currentVideoId = videos.getOrNull(currentIndex)?.id.orEmpty(),
            upcoming = upcoming
        )

        val dataSourceFactory = cacheFactory(appCtx, prefetch = true)
        val diskCache = cache(appCtx)

        // Warm the next clip first; give the second clip a smaller budget.
        for ((index, video) in upcoming.withIndex()) {
            waitForBandwidth()
            warmSingleVideo(
                ctx = appCtx,
                dataSourceFactory = dataSourceFactory,
                diskCache = diskCache,
                video = video,
                mp4TargetBytes = if (index == 0) IMMEDIATE_MP4_BYTES else LOOKAHEAD_MP4_BYTES,
                hlsSegmentsToWarm = if (index == 0) IMMEDIATE_HLS_SEGMENTS else LOOKAHEAD_HLS_SEGMENTS
            )
        }
    }

    /** Legacy URL-list pre-fetch preserved for compatibility; routes through SimpleCache + DataStore. */
    suspend fun prefetch(ctx: Context, urls: List<String>) = withContext(Dispatchers.IO) {
        val synthetic = urls.filter { it.startsWith("http") }.take(DEFAULT_LOOKAHEAD).map { raw ->
            Video(
                id = raw.hashCode().toString(),
                title = "",
                desc = "",
                url = raw,
                thumb = null,
                author = "",
                likes = 0,
                comments = 0
            )
        }
        if (synthetic.isNotEmpty()) {
            transferMutex.withLock { smartPrefetchNext(ctx, synthetic, currentIndex = -1, lookahead = DEFAULT_LOOKAHEAD) }
        }
    }

    private fun cachedPrefixBytes(diskCache: SimpleCache, cacheKey: String): Long {
        val spans = runCatching { diskCache.getCachedSpans(cacheKey) }.getOrNull() ?: return 0L
        var contiguous = 0L
        for (span in spans.sortedBy { it.position }) {
            if (span.position <= contiguous) {
                contiguous = maxOf(contiguous, span.position + span.length)
            } else {
                break
            }
        }
        return contiguous
    }

    private suspend fun warmSingleVideo(
        ctx: Context,
        dataSourceFactory: CacheDataSource.Factory,
        diskCache: SimpleCache,
        video: Video,
        mp4TargetBytes: Long,
        hlsSegmentsToWarm: Int
    ) {
        val resolvedUrl = Media.playUrl(video.url, video.duration)
        if (!resolvedUrl.startsWith("http") || resolvedUrl == priority.url) return

        val isHls = resolvedUrl.contains(".m3u8", ignoreCase = true) || Media.isVcdn(resolvedUrl)
        if (!isHls && cachedPrefixBytes(diskCache, resolvedUrl) >= mp4TargetBytes) return

        if (!inFlightUrls.add(resolvedUrl)) return
        try {
            if (isHls) {
                val (hlsBytes, ok) = warmHlsStream(
                    diskCache = diskCache,
                    masterUrl = resolvedUrl,
                    segmentsToWarm = hlsSegmentsToWarm
                )
                if (hlsBytes > 0L) {
                    recordWarmup(
                        ctx = ctx,
                        record = PrefetchRecord(
                            videoId = video.id,
                            resolvedUrl = resolvedUrl,
                            cachedBytes = hlsBytes,
                            hlsWarmed = ok,
                            tailWarmed = false,
                            fullyCached = false,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
                return
            }

            // Only use bounded ranges when the origin confirms their support and exact total size.
            waitForBandwidth()
            val length = rangeLength(resolvedUrl) ?: return
            val target = minOf(length, mp4TargetBytes)
            var position = cachedPrefixBytes(diskCache, resolvedUrl)
            while (position < target) {
                waitForBandwidth()
                val step = minOf(CHUNK_BYTES, target - position)
                val result = readFromOffsetIntoCache(
                    factory = dataSourceFactory, url = resolvedUrl, offset = position,
                    maxBytes = step, captureBytes = false, boundedRange = true
                )
                // CacheDataSource can read upstream without writing; advance only over actual spans.
                val updated = cachedPrefixBytes(diskCache, resolvedUrl)
                if (updated <= position && !result.interruptedForPlayback) break
                position = updated
            }
            if (position > 0L) recordWarmup(
                ctx = ctx,
                record = PrefetchRecord(video.id, resolvedUrl, position, false,
                    fullyCached = position >= length, updatedAtMs = System.currentTimeMillis())
            )
        } finally {
            inFlightUrls.remove(resolvedUrl)
        }
    }

    private suspend fun warmHlsStream(
        diskCache: SimpleCache,
        masterUrl: String,
        segmentsToWarm: Int
    ): Pair<Long, Boolean> {
        val plainFactory = upstreamHttpFactory(prefetch = true)
        var totalBytes = 0L
        val masterRes = readFromOffsetIntoCache(
            factory = plainFactory,
            url = masterUrl,
            offset = 0L,
            maxBytes = 512L * 1024,
            captureBytes = true
        )
        totalBytes += masterRes.bytes
        val masterRaw = masterRes.captured
        if (masterRaw == null || masterRaw.isEmpty()) return totalBytes to false

        val masterText = masterRaw.toString(Charsets.UTF_8)
        val variantUrl = pickHighestBandwidthVariant(masterUrl, masterText)
        val playlistUrl: String
        val playlistText: String

        if (variantUrl != null) {
            coroutineContext.ensureActive()
            waitForBandwidth()
            val varRes = readFromOffsetIntoCache(
                factory = plainFactory,
                url = variantUrl,
                offset = 0L,
                maxBytes = 1024L * 1024,
                captureBytes = true
            )
            totalBytes += varRes.bytes
            val varRaw = varRes.captured
            if (varRaw == null || varRaw.isEmpty()) return totalBytes to false
            playlistUrl = variantUrl
            playlistText = varRaw.toString(Charsets.UTF_8)
        } else {
            playlistUrl = masterUrl
            playlistText = masterText
        }

        val (initMapUrl, segmentUrls) = extractSegments(playlistUrl, playlistText, segmentsToWarm)
        // Leave fMP4 maps, encrypted playlists and byte-range HLS to Media3's active player.
        if (initMapUrl != null || "#EXT-X-KEY:" in playlistText || "#EXT-X-BYTERANGE:" in playlistText) {
            return totalBytes to false
        }
        var warmedSegs = 0
        var mediaBytes = 0L
        for (segUrl in segmentUrls) {
            if (!Uri.parse(segUrl).path.orEmpty().endsWith(".ts", ignoreCase = true)) break
            val left = HLS_TOTAL_MAX_BYTES - mediaBytes
            if (left <= 0) break
            waitForBandwidth()
            val known = ContentMetadata.getContentLength(diskCache.getContentMetadata(segUrl))
            if (known > 0 && diskCache.isCached(segUrl, 0, known)) {
                // The player may have cached this on its own; only trust segments marked by us.
                if (diskCache.getContentMetadata(segUrl).get("mawj.validTs", 0L) == 1L) warmedSegs++
                continue
            }
            var downloaded = readFromOffsetIntoCache(
                factory = plainFactory, url = segUrl, offset = 0L,
                maxBytes = minOf(HLS_SEGMENT_MAX_BYTES, left) + 1, captureBytes = true
            )
            mediaBytes += downloaded.bytes
            // Retry a preempted segment once after playback recovers; never cache a partial TS.
            if (downloaded.interruptedForPlayback && mediaBytes < HLS_TOTAL_MAX_BYTES) {
                waitForBandwidth()
                downloaded = readFromOffsetIntoCache(
                    factory = plainFactory, url = segUrl, offset = 0L,
                    maxBytes = minOf(HLS_SEGMENT_MAX_BYTES, HLS_TOTAL_MAX_BYTES - mediaBytes) + 1,
                    captureBytes = true
                )
                mediaBytes += downloaded.bytes
            }
            val bytes = downloaded.captured ?: break
            if (!downloaded.hitEof || !isTs(bytes)) break
            if (storeValidatedSegment(diskCache, segUrl, bytes)) warmedSegs++
        }
        return (totalBytes + mediaBytes) to (segmentUrls.isNotEmpty() && warmedSegs == segmentUrls.size)
    }

    private fun isTs(bytes: ByteArray): Boolean = bytes.size >= 564 && bytes.size % 188 == 0 &&
        (bytes.indices step 188).all { bytes[it] == 0x47.toByte() }

    private fun storeValidatedSegment(diskCache: SimpleCache, url: String, bytes: ByteArray): Boolean {
        if (!hasBandwidth()) return false
        val keySpace = runCatching { diskCache.startReadWriteNonBlocking(url, 0, bytes.size.toLong()) }
            .getOrNull() ?: return false
        if (!keySpace.isHoleSpan) return false
        return try {
            // Do not overwrite a partial span left by active playback.
            if (keySpace.length < bytes.size && !keySpace.isOpenEnded) return false
            val sink = CacheDataSink(diskCache, CacheDataSink.DEFAULT_FRAGMENT_SIZE)
            try {
                sink.open(DataSpec.Builder().setUri(Uri.parse(url)).setKey(url).setLength(bytes.size.toLong()).build())
                sink.write(bytes, 0, bytes.size)
            } finally {
                sink.close()
            }
            val metadata = ContentMetadataMutations().set("mawj.validTs", 1L)
            ContentMetadataMutations.setContentLength(metadata, bytes.size.toLong())
            diskCache.applyContentMetadataMutations(url, metadata)
            true
        } catch (_: IOException) {
            false
        } finally {
            diskCache.releaseHoleSpan(keySpace)
        }
    }

    private fun rangeLength(url: String): Long? = runCatching {
        val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
            setRequestProperty("Range", "bytes=0-0")
            connectTimeout = 4000
            readTimeout = 4000
        }
        try {
            val range = conn.getHeaderField("Content-Range").orEmpty()
            if (conn.responseCode == 206 && range.startsWith("bytes 0-0/")) {
                range.substringAfter('/').toLongOrNull()?.takeIf { it > 0L }
            } else null
        } finally { conn.disconnect() }
    }.getOrNull()

    private fun pickHighestBandwidthVariant(baseUrl: String, m3u8: String): String? {
        val lines = m3u8.lineSequence().map { it.trim() }.toList()
        var bestBandwidth = -1L
        var bestUrl: String? = null
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-STREAM-INF")) {
                val bwMatch = Regex("BANDWIDTH=(\\d+)").find(line)
                val bw = bwMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                var j = i + 1
                while (j < lines.size && (lines[j].isEmpty() || lines[j].startsWith("#"))) j++
                if (j < lines.size) {
                    val resolved = resolveUrl(baseUrl, lines[j])
                    if (resolved != null && bw >= bestBandwidth) {
                        bestBandwidth = bw
                        bestUrl = resolved
                    }
                }
                i = j
            }
            i++
        }
        return bestUrl
    }

    private fun extractSegments(baseUrl: String, m3u8: String, limit: Int): Pair<String?, List<String>> {
        var initMap: String? = null
        val segments = ArrayList<String>(limit)
        val lines = m3u8.lineSequence().map { it.trim() }.toList()
        var expectSegment = false
        for (line in lines) {
            if (line.isEmpty()) continue
            if (line.startsWith("#EXT-X-MAP:") && initMap == null) {
                val uri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.getOrNull(1)
                if (uri != null) initMap = resolveUrl(baseUrl, uri)
            } else if (line.startsWith("#EXTINF")) {
                expectSegment = true
            } else if (!line.startsWith("#") && expectSegment) {
                expectSegment = false
                resolveUrl(baseUrl, line)?.let { segments.add(it) }
                if (segments.size >= limit) break
            }
        }
        return initMap to segments
    }

    private fun resolveUrl(baseUrl: String, ref: String): String? = try {
        URI(baseUrl).resolve(ref).toString()
    } catch (_: Exception) {
        null
    }

    private suspend fun readFromOffsetIntoCache(
        factory: DataSource.Factory,
        url: String,
        offset: Long,
        maxBytes: Long,
        captureBytes: Boolean,
        boundedRange: Boolean = false
    ): ReadCacheResult {
        var src: DataSource? = null
        return try {
            coroutineContext.ensureActive()
            if (!hasBandwidth()) return ReadCacheResult(0, null, false, true)
            src = factory.createDataSource()
            src.open(
                DataSpec.Builder()
                    .setUri(Uri.parse(url))
                    .setPosition(offset.coerceAtLeast(0L))
                    .apply { if (boundedRange) setLength(maxBytes) }
                    .build()
            )
            val buf = ByteArray(64 * 1024)
            val baos = if (captureBytes) ByteArrayOutputStream() else null
            var total = 0L
            var hitEof = false
            while (total < maxBytes) {
                coroutineContext.ensureActive()
                if (!hasBandwidth()) return ReadCacheResult(total, null, false, true)
                val toRead = minOf(buf.size.toLong(), maxBytes - total).toInt()
                val r = src.read(buf, 0, toRead)
                coroutineContext.ensureActive()
                if (!hasBandwidth()) return ReadCacheResult(total + r.coerceAtLeast(0), null, false, true)
                if (r < 0) {
                    hitEof = true
                    break
                }
                total += r
                baos?.write(buf, 0, r)
            }
            ReadCacheResult(total, baos?.toByteArray(), hitEof)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            ReadCacheResult(0L, null, false)
        } finally {
            runCatching { src?.close() }
        }
    }

    private suspend fun ensureLoaded(ctx: Context) {
        if (loadedFromStore) return
        val raw = ctx.smartPrefetchDataStore.data
            .catch { ex -> if (ex is IOException) emit(emptyPreferences()) else throw ex }
            .first()[KEY_RECORDS_JSON]
        stateMutex.withLock {
            if (loadedFromStore) return
            records.clear()
            if (!raw.isNullOrBlank()) {
                val now = System.currentTimeMillis()
                runCatching {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val vid = o.optString("id")
                        val url = o.optString("url")
                        val ts = o.optLong("ts", 0L)
                        if (vid.isNotBlank() && url.isNotBlank() && (now - ts) < RECORD_TTL_MS) {
                            records[vid] = PrefetchRecord(
                                videoId = vid,
                                resolvedUrl = url,
                                cachedBytes = o.optLong("bytes", 0L),
                                hlsWarmed = o.optBoolean("hls", false),
                                tailWarmed = o.optBoolean("tail", false),
                                fullyCached = o.optBoolean("full", false),
                                updatedAtMs = ts
                            )
                        }
                    }
                }
            }
            loadedFromStore = true
        }
    }

    private suspend fun recordWarmup(ctx: Context, record: PrefetchRecord) {
        val serialized = stateMutex.withLock {
            records.remove(record.videoId)
            records[record.videoId] = record
            while (records.size > MAX_STORED_RECORDS) {
                val oldestKey = records.keys.firstOrNull() ?: break
                records.remove(oldestKey)
            }
            val arr = JSONArray()
            for (r in records.values) {
                arr.put(
                    JSONObject().apply {
                        put("id", r.videoId)
                        put("url", r.resolvedUrl)
                        put("bytes", r.cachedBytes)
                        put("hls", r.hlsWarmed)
                        put("tail", r.tailWarmed)
                        put("full", r.fullyCached)
                        put("ts", r.updatedAtMs)
                    }
                )
            }
            arr.toString()
        }
        runCatching {
            ctx.smartPrefetchDataStore.edit { prefs ->
                prefs[KEY_RECORDS_JSON] = serialized
                prefs[KEY_UPDATED_AT] = System.currentTimeMillis()
            }
        }
    }

    private suspend fun saveQueueSnapshot(
        ctx: Context,
        currentIndex: Int,
        currentVideoId: String,
        upcoming: List<Video>
    ) {
        val queueArr = JSONArray()
        for (v in upcoming) {
            queueArr.put(
                JSONObject().apply {
                    put("id", v.id)
                    put("url", Media.playUrl(v.url, v.duration))
                    put("dur", v.duration)
                }
            )
        }
        val queueJson = queueArr.toString()
        runCatching {
            ctx.smartPrefetchDataStore.edit { prefs ->
                prefs[KEY_LAST_INDEX] = currentIndex
                prefs[KEY_LAST_VIDEO_ID] = currentVideoId
                prefs[KEY_QUEUE_JSON] = queueJson
                prefs[KEY_UPDATED_AT] = System.currentTimeMillis()
            }
        }
    }
}
