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
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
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
    val hitEof: Boolean
)

/**
 * Smart disk + Jetpack DataStore video pre-fetching engine.
 * Works incrementally in small resumable chunks: if any part of a clip is already saved
 * locally in SimpleCache, it resumes from that exact byte offset instead of restarting.
 */
object MediaCache {
    private const val DEFAULT_LOOKAHEAD = 6
    private const val FAST_START_COUNT = 2
    private const val FAST_START_BYTES = 768L * 1024 // 768 KB quick-start pass
    private const val CHUNK_BYTES = 512L * 1024 // 512 KB incremental committed chunks for responsive yielding
    private const val IMMEDIATE_TIER_COUNT = 2
    private const val IMMEDIATE_MP4_BYTES = 4L * 1024 * 1024
    private const val LOOKAHEAD_MP4_BYTES = 1_536L * 1024
    private const val IMMEDIATE_HLS_SEGMENTS = 2
    private const val LOOKAHEAD_HLS_SEGMENTS = 1
    private const val MP4_TAIL_BYTES = 256L * 1024
    private const val HLS_SEGMENT_MAX_BYTES = 2L * 1024 * 1024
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

    @Volatile
    private var activePlaybackUrl: String? = null
    @Volatile
    private var activePlaybackReady: Boolean = true
    @Volatile
    private var activeNeedsBandwidth: Boolean = false

    fun setActivePlayback(url: String?, ready: Boolean, needsBandwidth: Boolean = !ready) {
        activePlaybackUrl = url
        activePlaybackReady = ready
        activeNeedsBandwidth = needsBandwidth
    }

    private suspend fun waitForBandwidth() {
        var waited = 0L
        while ((!activePlaybackReady || activeNeedsBandwidth) && waited < 10_000L) {
            coroutineContext.ensureActive()
            delay(180)
            waited += 180
        }
    }

    private fun upstreamHttpFactory(): DefaultHttpDataSource.Factory = DefaultHttpDataSource.Factory()
        .setUserAgent("MawjAlbarq/1.0 (Linux; Android)")
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(10_000)
        .setReadTimeoutMs(15_000)

    fun cacheFactory(ctx: Context): CacheDataSource.Factory = CacheDataSource.Factory()
        .setCache(cache(ctx))
        .setUpstreamDataSourceFactory(DefaultDataSource.Factory(ctx.applicationContext, upstreamHttpFactory()))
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

    /** Fire-and-forget background pre-fetch that avoids restarting if the same queue is already running. */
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
            smartPrefetchNext(appCtx, snapshot, currentIndex, lookahead)
        }
    }

    /**
     * Two-pass resumable pre-save of upcoming clips:
     * - Pass 1 (Fast Start): quickly warms thumbnails + first 1.5 MB (plus moov tail) of +1..+3,
     *   resuming from any already-cached bytes so every near swipe starts instantly.
     * - Pass 2 (Complete): resumes each clip from its cached prefix in 2 MB chunks until complete.
     */
    suspend fun smartPrefetchNext(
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
            .take(lookahead)
        if (upcoming.isEmpty()) return@withContext

        ThumbLoader.preload(appCtx, upcoming)
        videos.getOrNull(currentIndex)?.let { ThumbLoader.preload(appCtx, listOf(it)) }

        saveQueueSnapshot(
            ctx = appCtx,
            currentIndex = currentIndex,
            currentVideoId = videos.getOrNull(currentIndex)?.id.orEmpty(),
            upcoming = upcoming
        )

        val dataSourceFactory = cacheFactory(appCtx)
        val diskCache = cache(appCtx)

        waitForBandwidth()

        // Pass 1: Lightweight fast-start on +1..+2 (resumes from partial bytes if present)
        for (v in upcoming.take(FAST_START_COUNT)) {
            coroutineContext.ensureActive()
            waitForBandwidth()
            warmSingleVideo(
                ctx = appCtx,
                dataSourceFactory = dataSourceFactory,
                diskCache = diskCache,
                video = v,
                mp4TargetBytes = FAST_START_BYTES,
                hlsSegmentsToWarm = 1,
                warmTail = false
            )
        }

        // Pass 2A: Resume +1..+2 up to 4 MB
        for (v in upcoming.take(IMMEDIATE_TIER_COUNT)) {
            coroutineContext.ensureActive()
            waitForBandwidth()
            warmSingleVideo(
                ctx = appCtx,
                dataSourceFactory = dataSourceFactory,
                diskCache = diskCache,
                video = v,
                mp4TargetBytes = IMMEDIATE_MP4_BYTES,
                hlsSegmentsToWarm = IMMEDIATE_HLS_SEGMENTS,
                warmTail = true
            )
        }

        // Pass 2B: Resume remaining clips sequentially up to 1.5 MB each without starving playback
        val secondary = upcoming.drop(IMMEDIATE_TIER_COUNT)
        for (v in secondary) {
            coroutineContext.ensureActive()
            waitForBandwidth()
            warmSingleVideo(
                ctx = appCtx,
                dataSourceFactory = dataSourceFactory,
                diskCache = diskCache,
                video = v,
                mp4TargetBytes = LOOKAHEAD_MP4_BYTES,
                hlsSegmentsToWarm = LOOKAHEAD_HLS_SEGMENTS,
                warmTail = false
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
            smartPrefetchNext(ctx, synthetic, currentIndex = -1, lookahead = DEFAULT_LOOKAHEAD)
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
        hlsSegmentsToWarm: Int,
        warmTail: Boolean
    ) {
        val resolvedUrl = Media.playUrl(video.url, video.duration)
        if (!resolvedUrl.startsWith("http") || resolvedUrl == activePlaybackUrl) return

        val isHls = resolvedUrl.contains(".m3u8", ignoreCase = true) || Media.isVcdn(resolvedUrl)
        if (isAlreadyWarmed(diskCache, video.id, resolvedUrl, isHls, mp4TargetBytes)) {
            if (warmTail && !isHls && !isTailWarmed(video.id, resolvedUrl)) {
                val tail = warmMp4Tail(dataSourceFactory, resolvedUrl)
                if (tail > 0L) {
                    val prevBytes = cachedPrefixBytes(diskCache, resolvedUrl)
                        .coerceAtLeast(stateMutex.withLock { records[video.id]?.cachedBytes ?: mp4TargetBytes })
                    recordWarmup(
                        ctx = ctx,
                        record = PrefetchRecord(
                            videoId = video.id,
                            resolvedUrl = resolvedUrl,
                            cachedBytes = prevBytes,
                            hlsWarmed = false,
                            tailWarmed = true,
                            fullyCached = false,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
            }
            return
        }

        if (!inFlightUrls.add(resolvedUrl)) return
        try {
            if (isHls) {
                val (hlsBytes, ok) = warmHlsStream(
                    dataSourceFactory = dataSourceFactory,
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

            // Resume strictly from the exact contiguous byte already cached on disk
            var currentPos = cachedPrefixBytes(diskCache, resolvedUrl)
            var tailSuccess = isTailWarmed(video.id, resolvedUrl)
            var hitEof = false

            if (currentPos < mp4TargetBytes) {
                while (currentPos < mp4TargetBytes && !hitEof) {
                    coroutineContext.ensureActive()
                    waitForBandwidth()
                    val stepMax = minOf(CHUNK_BYTES, mp4TargetBytes - currentPos)
                    val res = readFromOffsetIntoCache(
                        factory = dataSourceFactory,
                        url = resolvedUrl,
                        offset = currentPos,
                        maxBytes = stepMax,
                        captureBytes = false
                    )
                    hitEof = res.hitEof
                    val updatedPrefix = maxOf(currentPos + res.bytes, cachedPrefixBytes(diskCache, resolvedUrl))
                    if (hitEof && updatedPrefix > 0L) {
                        tailSuccess = true
                    } else if (warmTail && !tailSuccess && updatedPrefix > 0L) {
                        tailSuccess = warmMp4Tail(dataSourceFactory, resolvedUrl) > 0L
                    }
                    if (res.bytes > 0L || hitEof) {
                        currentPos = updatedPrefix
                        recordWarmup(
                            ctx = ctx,
                            record = PrefetchRecord(
                                videoId = video.id,
                                resolvedUrl = resolvedUrl,
                                cachedBytes = currentPos,
                                hlsWarmed = false,
                                tailWarmed = tailSuccess,
                                fullyCached = hitEof,
                                updatedAtMs = System.currentTimeMillis()
                            )
                        )
                    } else {
                        break
                    }
                }
            } else if (warmTail && !tailSuccess) {
                tailSuccess = warmMp4Tail(dataSourceFactory, resolvedUrl) > 0L
                if (tailSuccess) {
                    recordWarmup(
                        ctx = ctx,
                        record = PrefetchRecord(
                            videoId = video.id,
                            resolvedUrl = resolvedUrl,
                            cachedBytes = currentPos,
                            hlsWarmed = false,
                            tailWarmed = true,
                            fullyCached = false,
                            updatedAtMs = System.currentTimeMillis()
                        )
                    )
                }
            }
        } finally {
            inFlightUrls.remove(resolvedUrl)
        }
    }

    /**
     * Cache the last [MP4_TAIL_BYTES] of a large MP4 when the file exceeds the currently cached prefix,
     * so moov-at-end lookup hits SimpleCache instead of the network.
     */
    private suspend fun warmMp4Tail(
        dataSourceFactory: CacheDataSource.Factory,
        url: String
    ): Long {
        val length = headContentLength(url)
        if (length <= 0L || length <= MP4_TAIL_BYTES) return 0L
        val tailPos = length - MP4_TAIL_BYTES
        var src: DataSource? = null
        return try {
            src = dataSourceFactory.createDataSource()
            src.open(
                DataSpec.Builder()
                    .setUri(Uri.parse(url))
                    .setPosition(tailPos)
                    .setLength(MP4_TAIL_BYTES)
                    .build()
            )
            val buf = ByteArray(64 * 1024)
            var total = 0L
            while (total < MP4_TAIL_BYTES) {
                coroutineContext.ensureActive()
                val r = src.read(buf, 0, minOf(buf.size.toLong(), MP4_TAIL_BYTES - total).toInt())
                if (r < 0) break
                total += r
            }
            total
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { src?.close() }
        }
    }

    private suspend fun headContentLength(url: String): Long = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = 3000
                readTimeout = 3000
            }
            try {
                if (conn.responseCode in 200..299) conn.getHeaderFieldLong("Content-Length", -1L) else -1L
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(-1L)
    }

    private suspend fun isTailWarmed(videoId: String, resolvedUrl: String): Boolean {
        val now = System.currentTimeMillis()
        val rec = stateMutex.withLock { records[videoId] }
        return rec != null && rec.resolvedUrl == resolvedUrl && (rec.tailWarmed || rec.fullyCached) && (now - rec.updatedAtMs) < RECORD_TTL_MS
    }

    private suspend fun warmHlsStream(
        dataSourceFactory: CacheDataSource.Factory,
        masterUrl: String,
        segmentsToWarm: Int
    ): Pair<Long, Boolean> {
        val plainFactory = upstreamHttpFactory()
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
        if (initMapUrl != null) {
            coroutineContext.ensureActive()
            waitForBandwidth()
            val mapRes = readFromOffsetIntoCache(
                factory = dataSourceFactory,
                url = initMapUrl,
                offset = 0L,
                maxBytes = HLS_SEGMENT_MAX_BYTES,
                captureBytes = false
            )
            totalBytes += mapRes.bytes
        }

        var warmedSegs = 0
        for (segUrl in segmentUrls) {
            coroutineContext.ensureActive()
            waitForBandwidth()
            val segRes = readFromOffsetIntoCache(
                factory = dataSourceFactory,
                url = segUrl,
                offset = 0L,
                maxBytes = HLS_SEGMENT_MAX_BYTES,
                captureBytes = false
            )
            totalBytes += segRes.bytes
            if (segRes.bytes > 0L) warmedSegs++
        }

        return totalBytes to (warmedSegs > 0)
    }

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
        captureBytes: Boolean
    ): ReadCacheResult {
        var src: DataSource? = null
        return try {
            src = factory.createDataSource()
            src.open(
                DataSpec.Builder()
                    .setUri(Uri.parse(url))
                    .setPosition(offset.coerceAtLeast(0L))
                    .build()
            )
            val buf = ByteArray(64 * 1024)
            val baos = if (captureBytes) ByteArrayOutputStream() else null
            var total = 0L
            var hitEof = false
            while (total < maxBytes) {
                coroutineContext.ensureActive()
                val toRead = minOf(buf.size.toLong(), maxBytes - total).toInt()
                val r = src.read(buf, 0, toRead)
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
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            // HTTP 416 at offset > 0 means the cached prefix already reaches the exact end of the remote file
            if (e.responseCode == 416 && offset > 0L) ReadCacheResult(0L, null, true)
            else ReadCacheResult(0L, null, false)
        } catch (_: Exception) {
            ReadCacheResult(0L, null, false)
        } finally {
            runCatching { src?.close() }
        }
    }

    private suspend fun isAlreadyWarmed(
        diskCache: SimpleCache,
        videoId: String,
        resolvedUrl: String,
        isHls: Boolean,
        minBytes: Long
    ): Boolean {
        val now = System.currentTimeMillis()
        val rec = stateMutex.withLock { records[videoId] }
        if (isHls) {
            if (rec != null && rec.resolvedUrl == resolvedUrl && (now - rec.updatedAtMs) < RECORD_TTL_MS) {
                val diskBytes = runCatching { diskCache.getCachedBytes(resolvedUrl, 0L, Long.MAX_VALUE) }.getOrDefault(0L)
                if (rec.hlsWarmed && diskBytes > 0L) return true
            }
            return false
        }
        val prefix = cachedPrefixBytes(diskCache, resolvedUrl)
        if (rec != null && rec.resolvedUrl == resolvedUrl && (now - rec.updatedAtMs) < RECORD_TTL_MS && rec.fullyCached) {
            if (rec.cachedBytes > 0L && prefix >= rec.cachedBytes) return true
        }
        return prefix >= minBytes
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
