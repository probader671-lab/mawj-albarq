package com.mawjalbarq.app
import android.content.Intent
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.foundation.clickable
import java.io.File
import kotlin.coroutines.resume

class Meta(val w: Int, val h: Int, val durMs: Long)

private fun readMeta(ctx: Context, uri: Uri): Meta {
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(ctx, uri)
        var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
        var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
        val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
        Meta(w, h, r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L)
    } finally { r.release() }
}

/** True when the source video is already H.264 (plays everywhere): then it is uploaded exactly as it is, no re-encoding, no quality loss. */
private fun isH264(ctx: Context, uri: Uri): Boolean = try {
    val ex = android.media.MediaExtractor()
    try {
        ex.setDataSource(ctx, uri, null)
        var ok = false
        for (i in 0 until ex.trackCount) {
            val m = ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME) ?: continue
            if (m.startsWith("video/")) { ok = m == "video/avc"; break }
        }
        ok
    } finally { ex.release() }
} catch (_: Exception) { false }

/** Prefer original H.264 when possible; otherwise compress on-device. If compression fails, fall back to the original file so upload can continue. */
suspend fun prepareFile(ctx: Context, uri: Uri, out: File, meta: Meta): Boolean {
    val same = withContext(Dispatchers.IO) {
        if (!isH264(ctx, uri)) false else try {
            ctx.contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { o -> i.copyTo(o, 256 * 1024) } } != null && out.length() > 0
        } catch (_: Exception) { runCatching { out.delete() }; false }
    }
    if (same) return true
    val compressed = compress(ctx, uri, out, meta)
    if (compressed) return true
    // Compression failed: continue with original file instead of failing the upload.
    return withContext(Dispatchers.IO) {
        try {
            out.delete()
            ctx.contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { o -> i.copyTo(o, 256 * 1024) } } != null && out.length() > 0
        } catch (_: Exception) { runCatching { out.delete() }; false }
    }
}

suspend fun compress(ctx: Context, uri: Uri, out: File, meta: Meta): Boolean = suspendCancellableCoroutine { cont ->
    Handler(Looper.getMainLooper()).post {
        try {
            val effects = ArrayList<androidx.media3.common.Effect>()
            val portrait = meta.h > meta.w
            // Smaller output for weak phones / slow networks: data-saver switch or a long video (> 10 min) = 480p, else 720p
            val small = Media.dataSaver || meta.durMs > 10 * 60_000L
            val long = if (small) 854 else 1920      // portrait height cap
            val short = if (small) 480 else 1080      // landscape height cap
            val bitrate = if (small) 1_100_000 else 8_000_000
            if (portrait && meta.h > long) effects.add(Presentation.createForHeight(long))
            else if (!portrait && meta.h > short) effects.add(Presentation.createForHeight(short))
            val item = EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(emptyList(), effects)).build()
            val enc = DefaultEncoderFactory.Builder(ctx)
                .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build()).build()
            val t = Transformer.Builder(ctx).setVideoMimeType(MimeTypes.VIDEO_H264).setEncoderFactory(enc)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (cont.isActive) cont.resume(true) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { runCatching { out.delete() }; if (cont.isActive) cont.resume(false) }
                }).build()
            out.delete()
            t.start(item, out.absolutePath)
            cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { runCatching { t.cancel() }; runCatching { out.delete() } } }
        } catch (e: Exception) { runCatching { out.delete() }; if (cont.isActive) cont.resume(false) }
    }
}

private const val IA_MAX_CLOUDINARY = 95L * 1024 * 1024   // Cloudinary free plan caps a video file at about 100 MB
private const val IA_MIN_MS = 20 * 60_000L

private fun srcSize(ctx: Context, uri: Uri): Long = try {
    ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
} catch (_: Exception) { 0L }

/** Public upload to archive.org (S3-like API). Keys come from the ia-keys Edge Function (signed-in users only). Returns the item id, or null. */
suspend fun uploadArchive(f: File, title: String, onProgress: (Float) -> Unit): String? = withContext(Dispatchers.IO) {
    try {
        val (kc, kt) = api("POST", "/functions/v1/ia-keys", "{}")
        if (kc != 200) return@withContext null
        val kj = JSONObject(kt); val ak = kj.getString("access"); val sk = kj.getString("secret")
        val id = "mawj-" + java.util.UUID.randomUUID().toString().replace("-", "").take(16)
        val total = f.length()
        val body = object : okhttp3.RequestBody() {
            override fun contentType() = "video/mp4".toMediaType()
            override fun contentLength() = total
            override fun writeTo(sink: okio.BufferedSink) {
                f.inputStream().use { ins ->
                    val buf = ByteArray(64 * 1024); var sent = 0L; var lastP = -1
                    while (true) { val n = ins.read(buf); if (n < 0) break; sink.write(buf, 0, n); sent += n
                        val p = (sent * 100 / total).toInt(); if (p != lastP) { lastP = p; onProgress(sent.toFloat() / total) } }
                }
            }
        }
        val safeTitle = title.filter { it.code in 32..126 }.ifBlank { "Mawj Al-Barq video" }.take(120)
        val client = http.newBuilder().writeTimeout(10, java.util.concurrent.TimeUnit.MINUTES).readTimeout(10, java.util.concurrent.TimeUnit.MINUTES).build()
        repeat(3) {
            val req = Request.Builder().url("https://s3.us.archive.org/$id/video.mp4").put(body)
                .header("authorization", "LOW $ak:$sk")
                .header("x-amz-auto-make-bucket", "1")
                .header("x-archive-meta-mediatype", "movies")
                .header("x-archive-meta-collection", "opensource_movies")
                .header("x-archive-meta-title", safeTitle)
                .header("x-archive-meta-creator", "Mawj Al-Barq")
                .header("x-archive-interactive-priority", "1").build()
            try { client.newCall(req).execute().use { if (it.code in 200..299) return@withContext id } } catch (_: java.io.IOException) {}
            kotlinx.coroutines.delay(3000)
        }
        null
    } catch (e: Exception) { null }
}

private var lastVcdnErr: String? = null

/** Test mode: upload to vcdn.me through the vcdn-upload Edge Function. The provider key stays in the server function. Returns the video id, or null. */
suspend fun uploadVcdn(f: File, title: String, onProgress: (Float) -> Unit): String? = withContext(Dispatchers.IO) {
    lastVcdnErr = null
    try {
        val total = f.length()
        if (total <= 0 || total > 700L * 1024 * 1024) {
            lastVcdnErr = "حجم الفيديو أكبر من المسموح"
            return@withContext null
        }
        val client = http.newBuilder().writeTimeout(5, java.util.concurrent.TimeUnit.MINUTES).readTimeout(5, java.util.concurrent.TimeUnit.MINUTES).build()
        fun call(action: String, body: okhttp3.RequestBody, uploadId: String? = null): JSONObject? {
            val b = Request.Builder().url(Cfg.URL + "/functions/v1/vcdn-upload?a=" + action).post(body)
                .header("apikey", Cfg.ANON).header("Authorization", "Bearer " + (App.token ?: Cfg.ANON))
            if (uploadId != null) b.header("x-upload-id", uploadId)
            repeat(3) { n ->
                try {
                    client.newCall(b.build()).execute().use { r ->
                        val raw = r.body?.string().orEmpty()
                        if (r.code in 200..299) return JSONObject(raw.ifBlank { "{}" })
                        if (r.code == 404) { lastVcdnErr = "تعذر إتمام الرفع، حاول لاحقاً"; return null }
                        if (r.code == 503 || raw.contains("not_configured")) {
                            lastVcdnErr = "تعذر إتمام الرفع، حاول لاحقاً"
                            return null
                        }
                        if (r.code == 401 || r.code == 403) { lastVcdnErr = "تعذر التحقق من صلاحية نظام التجربة"; return null }
                        if (r.code == 429) { lastVcdnErr = "تم تجاوز حد الرفع المؤقت، حاول بعد قليل"; return null }
                        if (r.code in 400..499 && r.code != 408) return null
                    }
                } catch (_: java.io.IOException) {}
                if (n < 2) Thread.sleep(2000)
            }
            return null
        }
        val init = call("init", JSONObject().put("filename", "video.mp4").put("size", total).put("title", title.filter { it.code in 32..126 }.ifBlank { "Mawj Al-Barq video" }.take(100)).toString().toRequestBody("application/json".toMediaType())) ?: return@withContext null
        val uid = init.optString("uploadId"); val vid = init.optString("videoId")
        if (uid.isBlank() || vid.isBlank()) return@withContext null
        val chunk = 6 * 1024 * 1024
        var sent = 0L
        f.inputStream().use { ins ->
            val buf = ByteArray(chunk)
            while (sent < total) {
                var n = 0
                while (n < chunk) { val k = ins.read(buf, n, chunk - n); if (k < 0) break; n += k }
                if (n <= 0) break
                call("chunk", buf.copyOf(n).toRequestBody("application/octet-stream".toMediaType()), uid) ?: return@withContext null
                sent += n; onProgress(sent.toFloat() / total)
            }
        }
        if (sent != total) return@withContext null
        val done = call("complete", JSONObject().put("uploadId", uid).toString().toRequestBody("application/json".toMediaType())) ?: return@withContext null
        if (done.optString("status") != "ready") {
            // Big files take longer to process on vcdn: wait up to 25 minutes
            var ok = false
            for (i in 0 until 300) {
                Thread.sleep(5000)
                val st = call("status", JSONObject().put("videoId", vid).toString().toRequestBody("application/json".toMediaType())) ?: continue
                val v = st.optString("status")
                if (v == "ready") { ok = true; break }
                if (v == "failed" || v == "error") break
            }
            if (!ok) return@withContext null
        }
        vid
    } catch (e: Exception) { null }
}

/** Small JPEG frame to Cloudinary (image) so archive.org videos have a thumbnail right away. */
private suspend fun uploadThumb(f: File): String? = withContext(Dispatchers.IO) {
    try {
        val r = MediaMetadataRetriever(); r.setDataSource(f.absolutePath)
        val bmp0 = r.getFrameAtTime(1_000_000) ?: r.getFrameAtTime(0); r.release()
        if (bmp0 == null) return@withContext null
        val ls = maxOf(bmp0.width, bmp0.height)
        val bmp = if (ls > 1280) { val s = 1280f / ls; android.graphics.Bitmap.createScaledBitmap(bmp0, (bmp0.width * s).toInt().coerceAtLeast(1), (bmp0.height * s).toInt().coerceAtLeast(1), true) } else bmp0
        val bo = java.io.ByteArrayOutputStream(); bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, bo)
        val sig = cloudSign("image") ?: return@withContext null
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).addSig(sig)
            .addFormDataPart("file", "t.jpg", bo.toByteArray().toRequestBody("image/jpeg".toMediaType())).build()
        http.newCall(Request.Builder().url("https://api.cloudinary.com/v1_1/${Cfg.CLOUD}/image/upload").post(body).build()).execute().use {
            if (it.code == 200) JSONObject(it.body?.string().orEmpty()).optString("secure_url").ifBlank { null } else null
        }
    } catch (_: Exception) { null }
}



/** First ~45 s of speech as a small AAC file, or null. */
private suspend fun extractAudio(ctx: Context, video: File, out: File, startMs: Long = 0, endMs: Long = 45_000): Boolean = suspendCancellableCoroutine { cont ->
    Handler(Looper.getMainLooper()).post {
        try {
            val mi = MediaItem.Builder().setUri(Uri.fromFile(video))
                .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(startMs).setEndPositionMs(endMs).build()).build()
            val item = EditedMediaItem.Builder(mi).setRemoveVideo(true).build()
            val t = Transformer.Builder(ctx).setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (cont.isActive) cont.resume(true) }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { if (cont.isActive) cont.resume(false) }
                }).build()
            out.delete(); t.start(item, out.absolutePath)
            cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { t.cancel() } }
        } catch (e: Exception) { if (cont.isActive) cont.resume(false) }
    }
}

/** Copies up to 45 s of the first audio track into an .m4a without re-encoding. False if there is no AAC track or anything fails. */
private fun muxAudio(video: File, out: File): Boolean {
    val ex = android.media.MediaExtractor()
    return try {
        ex.setDataSource(video.absolutePath)
        var idx = -1
        for (i in 0 until ex.trackCount) if (ex.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { idx = i; break }
        if (idx < 0) return false
        ex.selectTrack(idx)
        out.delete()
        val mux = android.media.MediaMuxer(out.absolutePath, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val ti = mux.addTrack(ex.getTrackFormat(idx)); mux.start()
        val buf = java.nio.ByteBuffer.allocate(1 shl 18); val info = android.media.MediaCodec.BufferInfo()
        while (true) {
            val n = ex.readSampleData(buf, 0); if (n < 0 || ex.sampleTime > 45_000_000L) break
            info.set(0, n, ex.sampleTime, if (ex.sampleFlags and android.media.MediaExtractor.SAMPLE_FLAG_SYNC != 0) android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
            mux.writeSampleData(ti, buf, info); ex.advance()
        }
        mux.stop(); mux.release(); true
    } catch (_: Throwable) { false } finally { runCatching { ex.release() } }
}

/** Title/description/labels/explicit-flag from the ai-title Edge Function (Groq). */
private data class AiText(val title: String, val desc: String, val labels: List<String>, val explicit: Boolean, val caps: List<Caption>)

/** Speech analysis for the video via the ai-title Edge Function (Groq).
 *  In [full] mode (no user title) it listens to the whole video in 45 s pieces (max 14 pieces = 10 min;
 *  longer videos are sampled: 14 pieces spread evenly). Otherwise only the first 45 s piece, just for labels.
 *  Empty fields when there is no usable speech or anything fails. */
private suspend fun autoText(ctx: Context, video: File, full: Boolean): AiText {
    val empty = AiText("", "", emptyList(), false, emptyList())
    return try {
        val durMs = withContext(Dispatchers.IO) { readMeta(ctx, Uri.fromFile(video)).durMs }.coerceAtLeast(1000L)
        // Full listening also when the video is short enough to be a clip, so auto-captions cover all of it.
        val seg = 45_000L; val maxSeg = if (full || durMs <= 120_000L) 14 else 1
        val n = minOf(maxSeg.toLong(), (durMs + seg - 1) / seg).toInt().coerceAtLeast(1)
        val sb = StringBuilder()
        val caps = ArrayList<Caption>()
        for (i in 0 until n) {
            val start = if (durMs <= seg * maxSeg) i * seg else (i.toLong() * (durMs - seg) / (maxSeg - 1).coerceAtLeast(1))
            val end = minOf(start + seg, durMs)
            if (end - start < 1500L) continue
            val a = File(ctx.cacheDir, "tt_" + System.currentTimeMillis() + "_$i.m4a")
            try {
                var ok = extractAudio(ctx, video, a, start, end) && a.length() >= 2000L
                if (!ok && start == 0L) ok = withContext(Dispatchers.IO) { muxAudio(video, a) } && a.length() >= 2000L
                if (!ok || a.length() > 4_000_000L) continue
                val t = withContext(Dispatchers.IO) {
                    val b64 = android.util.Base64.encodeToString(a.readBytes(), android.util.Base64.NO_WRAP)
                    val (c, tx) = api("POST", "/functions/v1/ai-title", JSONObject().put("audio", b64).put("transcribe_only", true).toString())
                    if (c != 200) "" else JSONObject(tx).let { o ->
                        // Timed caption lines; Whisper times are relative to this piece, so offset by its start.
                        val sa = o.optJSONArray("segments")
                        if (sa != null) for (k in 0 until sa.length()) {
                            val so = sa.optJSONObject(k) ?: continue
                            val st = so.optString("t").trim()
                            if (st.isNotEmpty()) caps += Caption(start + (so.optDouble("s", 0.0) * 1000).toLong(), start + (so.optDouble("e", 0.0) * 1000).toLong(), st)
                        }
                        o.optString("text")
                    }
                }
                if (t.isNotBlank()) sb.append(t.trim()).append(' ')
            } finally { a.delete() }
        }
        val all = sb.toString().trim()
        if (all.length < 4) return empty
        withContext(Dispatchers.IO) {
            val (c, t) = api("POST", "/functions/v1/ai-title", JSONObject().put("text", all.take(12000)).toString())
            if (c != 200) empty else JSONObject(t).let { o ->
                val la = o.optJSONArray("labels")
                val ls = ArrayList<String>()
                if (la != null) for (i in 0 until la.length()) { val s = la.optString(i); if (s.isNotBlank()) ls += s }
                AiText(o.optString("title"), o.optString("description"), ls, o.optBoolean("explicit"), caps)
            }
        }
    } catch (_: Exception) { empty }
}

enum class UploadStage(val label: String, val stepIndex: Int) {
    IDLE("", 0),
    PREPARING("المرحلة ١ من ٥", 1),
    COMPRESSING("المرحلة ١ من ٥", 1),
    ANALYZING("المرحلة ٢ من ٥", 2),
    CHECKING("المرحلة ٣ من ٥", 3),
    UPLOADING("المرحلة ٤ من ٥", 4),
    PUBLISHING("المرحلة ٥ من ٥", 5),
    DONE("تم النشر", 5),
    FAILED("تعذر إتمام النشر", 0)
}

/** Background upload pipeline: compress, check content, upload, publish. The uploader never waits on it. */
object UploadJobs {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)
    var status by mutableStateOf("")
    var stage by mutableStateOf(UploadStage.IDLE)
    var activeTitle by mutableStateOf("")
    var lastError by mutableStateOf<String?>(null)
    var canRetryLast by mutableStateOf(false)
    var pending by mutableIntStateOf(0)
    var pct by mutableIntStateOf(-1)   // 0-100 during the upload phase, -1 = indeterminate (compress/AI/moderation)
    private var ticker: kotlinx.coroutines.Job? = null
    /** Progress is one smooth bar: 5% at once, creeps up in every stage, upload fills 50-95%, never goes back. */
    private fun cap(): Int = when (stage) {
        UploadStage.COMPRESSING, UploadStage.PREPARING -> 30
        UploadStage.ANALYZING -> 40
        UploadStage.CHECKING -> 49
        UploadStage.UPLOADING -> 94
        UploadStage.PUBLISHING -> 99
        else -> 100
    }
    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (pending > 0) {
                kotlinx.coroutines.delay(350)
                if (stage == UploadStage.DONE || stage == UploadStage.FAILED || stage == UploadStage.IDLE) continue
                if (pct in 0 until cap()) pct += 1
            }
        }
    }
    fun setUp(p: Float) { val v = 50 + (p * 44).toInt(); if (v > pct) pct = v.coerceAtMost(94) }
    private val gate = kotlinx.coroutines.sync.Semaphore(1)   // one video at a time (weak phones)
    private fun toast(c: Context, m: String) { android.widget.Toast.makeText(c, m, android.widget.Toast.LENGTH_LONG).show() }

    private class Job(val src: Uri, val title: String, val desc: String, val meta: Meta, val allowPublicArchive: Boolean, val onPub: suspend () -> Unit)
    private var lastJob: Job? = null
    fun retry(ctx: Context) { val j = lastJob ?: return; start(ctx, j.src, j.title, j.desc, j.meta, j.allowPublicArchive, j.onPub) }
    fun clearNotice() {
        if (pending == 0 && (stage == UploadStage.DONE || stage == UploadStage.FAILED)) {
            stage = UploadStage.IDLE
            lastError = null
            status = ""
        }
    }
    /** Failure is shown as a persistent notification (a toast is invisible once the app is in the background), with a retry action. */
    private fun fail(ctx: Context, m: String, canRetry: Boolean = true) {
        lastError = m
        canRetryLast = canRetry && lastJob != null
        stage = UploadStage.FAILED
        toast(ctx, m)
        try {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (android.os.Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel("upload_fail") == null)
                nm.createNotificationChannel(android.app.NotificationChannel("upload_fail", "فشل الرفع", android.app.NotificationManager.IMPORTANCE_HIGH))
            val open = android.app.PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), android.app.PendingIntent.FLAG_IMMUTABLE)
            val b = androidx.core.app.NotificationCompat.Builder(ctx, "upload_fail")
                .setSmallIcon(R.drawable.ic_notif_mawj)
                .setColor(0xFFFF2D55.toInt())
                .setSubText("موج البرق • تنبيه الرفع")
                .setContentTitle("تعذر نشر المقطع")
                .setContentText(m)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(m))
                .setAutoCancel(true)
                .setContentIntent(open)
            if (canRetry && lastJob != null) {
                val ri = android.app.PendingIntent.getService(ctx, 2, Intent(ctx, UploadService::class.java).setAction("RETRY"), android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
                b.addAction(0, "إعادة المحاولة", ri)
            }
            nm.notify(4472, b.build())
        } catch (_: Exception) { }
    }

    fun start(ctx: Context, src: Uri, title: String, desc: String, meta: Meta, allowPublicArchive: Boolean, onPublished: suspend () -> Unit) {
        lastJob = Job(src, title, desc, meta, allowPublicArchive, onPublished)
        lastError = null
        canRetryLast = false
        activeTitle = title.ifBlank { "مقطع جديد" }
        stage = UploadStage.PREPARING
        status = UploadStage.PREPARING.label
        pct = 5
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).cancel(4472)
        pending++
        startTicker()
        UploadService.start(ctx.applicationContext)
        scope.launch {
            gate.acquire()
            try { run(ctx, src, title, desc, meta, allowPublicArchive, onPublished) } catch (e: Exception) { status = ""; fail(ctx, "تعذر نشر الفيديو، حاول مرة ثانية") } finally { gate.release(); pending--; if (stage != UploadStage.DONE) pct = -1 else pct = 100 }
        }
    }

    private suspend fun run(ctx: Context, src: Uri, title0: String, desc0: String, meta: Meta, allowPublicArchive: Boolean, onPublished: suspend () -> Unit) {
        var title = title0; var desc = desc0
        val out = File(ctx.cacheDir, "upload_" + System.currentTimeMillis() + ".mp4")
        stage = UploadStage.COMPRESSING
        status = "المرحلة ١ من ٥"
        if (!prepareFile(ctx, src, out, meta)) { status = ""; fail(ctx, "فشل ضغط الفيديو"); return }
        stage = UploadStage.ANALYZING
        status = "المرحلة ٢ من ٥"
        val ai = autoText(ctx, out, title.isBlank())
        if (title.isBlank()) {
            title = ai.title.ifBlank { "فيديو" }
            if (desc.isBlank()) desc = ai.desc
            activeTitle = title
        }
        stage = UploadStage.CHECKING
        status = "المرحلة ٣ من ٥"
        val cfg = ModConfig.load()
        val mod = Moderation.check(ctx, out, cfg)
        val reasons = ArrayList(mod.reasons)
        var verdict = mod.verdict
        if (ai.explicit) { reasons += "explicit_speech"; if (verdict == Verdict.ALLOW) verdict = Verdict.REVIEW }
        fun qBody(vid: String?) = JSONObject().put("kind", if (verdict == Verdict.BLOCK) "blocked" else "review")
            .put("reasons", org.json.JSONArray(reasons)).put("music_share", mod.musicShare.toDouble()).put("music_max", mod.musicMax.toDouble())
            .put("nsfw_max", mod.nsfwMax.toDouble()).put("faces", mod.faces).apply { if (vid != null) put("video_id", vid) }
        if (verdict == Verdict.BLOCK) {
            api("POST", "/rest/v1/moderation_queue", qBody(null).toString())
            out.delete(); status = ""
            fail(ctx, "هذا المقطع يخالف قواعد المحتوى ولا يمكن نشره", false); return
        }
        var r: JSONObject? = null
        var iaId: String? = null
        stage = UploadStage.UPLOADING
        status = "???? ??? ???????..."
        var vcdnId: String? = null
        if (allowPublicArchive) {
            val om = withContext(Dispatchers.IO) { readMeta(ctx, Uri.fromFile(out)) }
            iaId = uploadArchive(out, title) { p -> setUp(p); status = "???? ????? ??? Internet Archive... $pct%" }
            if (iaId != null) r = JSONObject().put("width", om.w).put("height", om.h).put("duration", om.durMs / 1000.0).put("bytes", out.length())
        } else if (VcdnMode.on) {
            val om = withContext(Dispatchers.IO) { readMeta(ctx, Uri.fromFile(out)) }
            if (om.durMs in 1 until 6_000L) { out.delete(); status = ""; fail(ctx, "????? VCDN ??? ?? ???? 6 ????? ?? ????", false); return }
            if (out.length() > 700L * 1024 * 1024) { out.delete(); status = ""; fail(ctx, "??? ??????? ???? ?? ?? VCDN"); return }
            vcdnId = uploadVcdn(out, title) { p -> setUp(p); status = "???? ????? ??? VCDN... $pct%" }
            if (vcdnId != null) r = JSONObject().put("width", om.w).put("height", om.h).put("duration", om.durMs / 1000.0).put("bytes", out.length())
        } else {
            r = uploadCloudinary(out) { p -> setUp(p); status = "???? ??? ???????... $pct%" }

        }
        val noCloudinary = VcdnMode.on || iaId != null || vcdnId != null
        val iaThumb = if (!noCloudinary) null else null
        val keepForDeep = r != null && verdict == Verdict.ALLOW
        if (!keepForDeep) out.delete()
        if (r == null) { status = ""; fail(ctx, lastVcdnErr ?: "??? ?????? ???? ?? ???????"); return }
        stage = UploadStage.PUBLISHING
        status = "???? ??? ???????..."
        val pid = vcdnId ?: iaId ?: r.getString("public_id")
        val w = r.optInt("width"); val h = r.optInt("height")
        val labels = LinkedHashSet<String>()
        labels += ai.labels
        if (mod.faces > 0) labels += "people"
        if (mod.quranLikely) labels += "quran"
        if (mod.musicMax >= cfg.musicWindowP) labels += "music"
        val body = JSONObject().put("user_id", App.userId).put("title", title.trim().take(120)).put("description", desc.take(300))
            .put("video_url", if (vcdnId != null) "https://embed.vcdn.me/api/bff/playback/$vcdnId" else if (iaId != null) "https://archive.org/download/$iaId/video.mp4" else r.getString("secure_url"))
            .put("thumbnail_url", if (iaId != null) "https://archive.org/services/img/$iaId" else if (vcdnId != null) JSONObject.NULL else "https://res.cloudinary.com/${Cfg.CLOUD}/video/upload/so_0/$pid.jpg")
            .put("storage_type", if (vcdnId != null) "vcdn" else if (iaId != null) "archive" else "cloudinary").put("media_public_id", pid).put("mime_type", "video/mp4")
            .put("size_bytes", r.optLong("bytes")).put("duration", Math.round(r.optDouble("duration", 0.0)).toInt())
            .put("width", w).put("height", h).put("is_vertical", h > w).put("is_short", r.optDouble("duration", 0.0) <= 90.0)
            .put("status", if (verdict == Verdict.REVIEW) "pending_review" else "ready")
            .put("music_score", mod.musicMax.toDouble().coerceIn(0.0, 1.0))
            .put("labels", org.json.JSONArray(labels.toList())).put("explicit_speech", ai.explicit)
            .put("captions", org.json.JSONArray().also { arr -> for (cp in ai.caps) arr.put(JSONObject().put("s", cp.startMs / 1000.0).put("e", cp.endMs / 1000.0).put("t", cp.text)) })
            .put("is_quran", mod.quranLikely || ((Reco.looksQuranic(title + " " + desc) || labels.contains("quran")) && mod.musicMax < cfg.quranMaxMusic && mod.faces == 0))
        val (c, rt) = api("POST", "/rest/v1/videos", body.toString(), prefer = "return=representation")
        // Publish refused: do not leave an unused copy on vcdn
        if (c !in 200..299 && vcdnId != null) {
            withContext(Dispatchers.IO) {
                runCatching {
                    val delReq = Request.Builder()
                        .url(Cfg.URL + "/functions/v1/vcdn-upload?a=delete")
                        .header("apikey", Cfg.ANON)
                        .header("Authorization", "Bearer " + (App.token ?: Cfg.ANON))
                        .post(JSONObject().put("videoId", vcdnId).toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    http.newCall(delReq).execute().close()
                }
            }
        }
        status = ""
        if (c in 200..299) {
            if (verdict == Verdict.REVIEW) {
                val vid = try { JSONArray(rt).getJSONObject(0).getString("id") } catch (_: Exception) { null }
                api("POST", "/rest/v1/moderation_queue", qBody(vid).toString())
                stage = UploadStage.DONE
                status = "المقطع قيد المراجعة وسيُنشر بعد موافقة الإدارة"
                toast(ctx, "المقطع قيد المراجعة وسيُنشر بعد موافقة الإدارة")
            } else {
                stage = UploadStage.DONE
                status = "تم النشر"
                toast(ctx, "تم نشر الفيديو!"); onPublished()
                // Deeper pass after publishing: 24 frames and up to 4 min of audio. A violation restricts the video and notifies the uploader.
                val vid = try { JSONArray(rt).getJSONObject(0).getString("id") } catch (_: Exception) { null }
                if (vid != null) try {
                    val deep = Moderation.check(ctx, out, cfg, deep = true)
                    if (deep.verdict == Verdict.BLOCK) {
                        val why = if (deep.reasons.contains("nsfw")) "محتوى غير لائق ظهر في فحص إضافي" else if (deep.reasons.contains("music")) "موسيقى ظهرت في فحص إضافي" else "مخالفة لقواعد المحتوى"
                        AdminApi.restrictVideo(vid, why)
                    }
                } catch (_: Throwable) { }
            }
        } else { val lim = rt.contains("daily video limit"); fail(ctx, if (lim) "وصلت للحد اليومي: ٥ فيديوهات في اليوم" else "فشل النشر", !lim) }
        out.delete()
    }
}

private const val CHUNK = 6 * 1024 * 1024  // Cloudinary needs >= 5 MB per chunk except the last

/** Chunked, resumable upload straight to Cloudinary (unsigned preset). Each chunk is retried with backoff,
 *  so a dropped connection costs one chunk, not the whole file. [onProgress] gets 0f..1f. */
private suspend fun uploadCloudinary(f: File, onProgress: (Float) -> Unit = {}): JSONObject? = withContext(Dispatchers.IO) {
    val total = f.length()
    if (total <= 0L) return@withContext null
    val uploadId = java.util.UUID.randomUUID().toString()
    val sig = cloudSign("video") ?: return@withContext null   // one signature covers all chunks of this upload
    val url = "https://api.cloudinary.com/v1_1/${Cfg.CLOUD}/video/upload"
    var start = 0L
    var last: JSONObject? = null
    try {
        java.io.RandomAccessFile(f, "r").use { raf ->
            while (start < total) {
                val len = minOf(CHUNK.toLong(), total - start).toInt()
                val buf = ByteArray(len)
                raf.seek(start); raf.readFully(buf)
                val end = start + len - 1
                var ok = false
                var attempt = 0
                while (!ok && attempt < 6) {
                    try {
                        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                            .addSig(sig)
                            .addFormDataPart("file", "clip.mp4", buf.toRequestBody("application/octet-stream".toMediaType())).build()
                        val req = Request.Builder().url(url).post(body)
                            .header("X-Unique-Upload-Id", uploadId)
                            .header("Content-Range", "bytes $start-$end/$total").build()
                        http.newCall(req).execute().use {
                            val txt = it.body?.string().orEmpty()
                            if (it.code == 200) { last = JSONObject(txt); ok = true }
                            else if (it.code in 400..499 && it.code != 408 && it.code != 429) return@withContext null  // permanent error
                        }
                    } catch (e: java.io.IOException) { /* dropped connection: retry this chunk */ }
                    if (!ok) { attempt++; kotlinx.coroutines.delay(minOf(1000L shl attempt, 15000L)) }
                }
                if (!ok) return@withContext null
                start = end + 1
                onProgress(start.toFloat() / total)
            }
        }
        last?.takeIf { it.has("secure_url") }
    } catch (e: Exception) { null }
}

@Composable
fun UploadScreen(onNeedLogin: () -> Unit, onDone: () -> Unit) {
    if (!App.loggedIn) {
        UploadLoginGate(onNeedLogin = onNeedLogin)
        return
    }
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(-1f) }
    var askArchive by remember { mutableStateOf(false) }
    var askTestHost by remember(uri) { mutableStateOf(false) }
    var archiveApprovedUri by remember { mutableStateOf<Uri?>(null) }
    var forceArchive by remember(uri) { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) {
        if (it != null) {
            uri = it
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }
    var camUri by remember { mutableStateOf<Uri?>(null) }
    val cam = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { ok ->
        if (ok) {
            uri = camUri
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val isDark = Pal.isDark
    val panelBg = if (isDark) Color(0xFF121721) else Color(0xFFFFFFFF)
    val panelBorder = if (isDark) Color(0x24FFFFFF) else Color(0x180F172A)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .padding(bottom = 112.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    "استوديو النشر",
                    color = Ink,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = Cairo
                )
                Text(
                    "جهّز مقطعك للنشر بأعلى وضوح",
                    color = muted,
                    fontSize = 12.5.sp,
                    fontFamily = Tajawal
                )
            }
            if (UploadJobs.pending > 0) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = primary.copy(alpha = 0.14f),
                    border = androidx.compose.foundation.BorderStroke(1.dp, primary.copy(alpha = 0.35f))
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(Modifier.size(12.dp), color = primary, strokeWidth = 2.dp)
                        Text("يُرفع الآن", color = primary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                    }
                }
            }
        }

        var frame by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
        var previewMeta by remember { mutableStateOf<Meta?>(null) }
        LaunchedEffect(uri) {
            val u = uri
            if (u == null) {
                frame = null
                previewMeta = null
            } else {
                val res = withContext(Dispatchers.IO) {
                    val m = runCatching { readMeta(ctx, u) }.getOrNull()
                    val f = try {
                        val r = MediaMetadataRetriever()
                        r.setDataSource(ctx, u)
                        val bmp = runCatching { r.getFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) }.getOrNull()
                        r.release()
                        bmp
                    } catch (_: Exception) { null }
                    m to f
                }
                previewMeta = res.first
                frame = res.second
            }
        }

        if (uri == null) {
            // Viewfinder dropzone when no clip is selected yet
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(188.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(panelBg)
                    .clickable(enabled = !busy) {
                        PermissionHub.requestMediaLibrary(ctx) { pick.launch("video/*") }
                    }
                    .drawBehind {
                        val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 12f), 0f)
                        drawRoundRect(
                            color = primary.copy(alpha = 0.38f),
                            topLeft = Offset(2.dp.toPx(), 2.dp.toPx()),
                            size = Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()),
                            cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx()),
                            style = Stroke(width = 1.4.dp.toPx(), pathEffect = dash)
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(primary.copy(alpha = 0.12f))
                            .border(1.dp, primary.copy(alpha = 0.30f), RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.VideoLibrary, null, tint = primary, modifier = Modifier.size(26.dp))
                    }
                    Text("اختر مقطعاً لبدء النشر", color = Ink, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                    Text("يدعم المقاطع العمودية والأفقية والمعالجة في الخلفية", color = muted, fontSize = 12.sp, fontFamily = Tajawal)
                }
            }
        } else {
            val m = previewMeta
            val f = frame
            val isPortrait = remember(m, f) {
                when {
                    m != null && m.w > 0 && m.h > 0 -> m.h >= m.w
                    f != null && f.width > 0 && f.height > 0 -> f.height >= f.width
                    else -> true
                }
            }
            val boxMod = if (isPortrait) {
                Modifier.width(182.dp).aspectRatio(9f / 16f)
            } else {
                Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            }
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(
                    boxMod
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, primary.copy(alpha = 0.55f), RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (f != null) {
                        androidx.compose.foundation.Image(
                            f.asImageBitmap(),
                            contentDescription = "معاينة الفيديو",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                        )
                    } else {
                        CircularProgressIndicator(
                            color = primary,
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp
                        )
                    }
                    val infoParts = buildList {
                        add(if (isPortrait) "عمودي" else "أفقي")
                        if (m != null && m.durMs > 0L) add(formatDurationMs(m.durMs))
                        if (m != null && m.w > 0 && m.h > 0) add("${m.w}×${m.h}")
                    }
                    Text(
                        infoParts.joinToString(" • "),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontFamily = Cairo,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xB3000000))
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                    if (!busy) {
                        IconButton(
                            onClick = { uri = null },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("upload_clear_video")
                        ) {
                            Box(
                                Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xB3000000)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Close, "إزالة الفيديو", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Source tiles: Gallery & Camera
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioSourceTile(
                icon = Icons.Filled.PhotoLibrary,
                title = "من المعرض",
                subtitle = "اختيار ملف فيديو",
                accent = MaterialTheme.colorScheme.secondary,
                panelBg = panelBg,
                borderCol = panelBorder,
                enabled = !busy,
                modifier = Modifier.weight(1f).testTag("upload_pick_gallery")
            ) {
                PermissionHub.requestMediaLibrary(ctx) {
                    pick.launch("video/*")
                }
            }
            StudioSourceTile(
                icon = Icons.Filled.Videocam,
                title = "الكاميرا",
                subtitle = "تصوير مقطع مباشر",
                accent = primary,
                panelBg = panelBg,
                borderCol = panelBorder,
                enabled = !busy,
                modifier = Modifier.weight(1f).testTag("upload_pick_camera")
            ) {
                PermissionHub.requestCamera(ctx) {
                    val f = File(ctx.cacheDir, "cam").apply { mkdirs() }.let { File(it, "rec_" + System.currentTimeMillis() + ".mp4") }
                    val u = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
                    camUri = u; cam.launch(u)
                }
            }
        }

        if (VcdnMode.on) {
            OutlinedButton(
                onClick = {
                    try {
                        val f = File(ctx.cacheDir, "sample_test_" + System.currentTimeMillis() + ".mp4")
                        ctx.assets.open("sample_test.mp4").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                        uri = Uri.fromFile(f)
                        if (title.isBlank()) title = "مقطع تجريبي"
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(ctx, "تعذر تجهيز المقطع التجريبي", android.widget.Toast.LENGTH_LONG).show()
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("upload_sample_clip")
            ) { Text("مقطع تجريبي جاهز (٢٥ ثانية) - وضع التجربة") }
        }

        // Metadata fields container
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = panelBg,
            border = androidx.compose.foundation.BorderStroke(1.dp, panelBorder)
        ) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("تفاصيل المقطع", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("العنوان (اختياري)", fontFamily = Cairo) },
                    singleLine = true,
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp)
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("الوصف أو الوسوم", fontFamily = Cairo) },
                    minLines = 3,
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp)
                )
            }
        }

        if (UploadJobs.pending > 0 || UploadJobs.stage == UploadStage.FAILED || UploadJobs.stage == UploadStage.DONE) {
            LiveUploadStatusCard(
                panelBg = panelBg,
                borderCol = panelBorder,
                primary = primary,
                onRetry = { UploadJobs.retry(ctx) },
                onDismiss = { UploadJobs.clearNotice() }
            )
        }
        if (status.isNotEmpty() && UploadJobs.pending == 0 && UploadJobs.stage == UploadStage.IDLE) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(status, color = Ink, fontSize = 13.5.sp, fontFamily = Tajawal, modifier = Modifier.padding(12.dp))
            }
        }
        if (busy) androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
            Column(
                Modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surface).padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                CircularProgressIndicator(color = primary)
                Text(status.ifBlank { "جارٍ المعالجة..." }, color = Ink, fontSize = 15.sp, fontFamily = Cairo)
                if (progress >= 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.width(200.dp)) else LinearProgressIndicator(Modifier.width(200.dp))
            }
        }
        if (askArchive && uri != null) AlertDialog(
            onDismissRequest = { askArchive = false },
            title = { Text("نشر على موقع خارجي", fontFamily = Cairo) },
            text = { Text("سيكون هذا الفيديو علنياً على موقع خارجي. يمكن لأي شخص مشاهدته هناك، وقد لا يمكنك جعله خاصاً أو حذفه لاحقاً. هل توافق على رفع هذا الفيديو هناك؟", fontFamily = Tajawal) },
            confirmButton = { TextButton(onClick = { askArchive = false; archiveApprovedUri = uri }) { Text("أوافق على النشر العلني", fontFamily = Cairo) } },
            dismissButton = { TextButton(onClick = { askArchive = false }) { Text("إلغاء", fontFamily = Cairo) } }
        )
        val go: () -> Unit = {
            if (App.isDemo && !forceArchive) {
                status = "??? ???????: ????? ????? ??? Internet Archive ?? ???? ?????????."
                android.widget.Toast.makeText(ctx, "?? ??? ??????? ???? Internet Archive ?????", android.widget.Toast.LENGTH_LONG).show()
            } else {
                val src = checkNotNull(uri); val tTitle = title.trim(); val tDesc = desc.trim(); busy = true
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                scope.launch {
                    try {
                        status = "???? ????? ???????..."
                        val meta = withContext(Dispatchers.IO) { readMeta(ctx, src) }
                        val needsArchive = !forceArchive && !VcdnMode.on && (meta.durMs > IA_MIN_MS || withContext(Dispatchers.IO) { srcSize(ctx, src) } > IA_MAX_CLOUDINARY)
                        if (needsArchive && archiveApprovedUri != src) { busy = false; status = ""; askArchive = true; return@launch }
                        val allowPublicArchive = forceArchive || (needsArchive && archiveApprovedUri == src)
                        archiveApprovedUri = null
                        UploadJobs.start(ctx.applicationContext, src, tTitle, tDesc, meta, allowPublicArchive) { Feed.load(); onDone() }
                        title = ""; desc = ""; uri = null; forceArchive = false
                        status = "??? ????? ?? ???????..."
                        android.widget.Toast.makeText(ctx, "??? ??? ???????", android.widget.Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) { status = "????? ??? ?????" }
                    busy = false
                }
            }
        }
        LaunchedEffect(archiveApprovedUri) { if (archiveApprovedUri != null && archiveApprovedUri == uri && !busy) go() }
        if ((VcdnMode.on || App.isDemo) && askTestHost && uri != null) TestUploadHostPicker(
            onDismiss = { askTestHost = false },
            onVcdn = {
                askTestHost = false
                forceArchive = false
                if (!busy && uri != null) go()
            },
            onArchive = {
                askTestHost = false
                forceArchive = true
                if (!busy && uri != null) go()
            }
        )

        Button(
            enabled = uri != null && !busy,
            modifier = Modifier.fillMaxWidth().height(54.dp).testTag("upload_publish_button"),
            shape = RoundedCornerShape(16.dp),
            onClick = {
                archiveApprovedUri = null
                if (VcdnMode.on || App.isDemo) askTestHost = true else go()
            }
        ) {
            Icon(Icons.Filled.CloudUpload, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("نشر المقطع", fontSize = 15.5.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
        }
    }
}

private enum class TestUploadHost(val label: String, val detail: String, val selectable: Boolean = false) {
    VCDN("VCDN", "?????? ????????? ???? ??????? (vcdn.me)", true),
    ARCHIVE("Internet Archive", "??? ??? ??? archive.org (????? ??????? ???????/???????)", true),
    IMGBASKET("ImgBasket", "??? ???? ?????? (?? ???? ??? ????? ?????)"),
    REELM("Reelm", "??? ???? ?????? (?? ???? ????? ??? ?????)")
}

@Composable
private fun TestUploadHostPicker(onDismiss: () -> Unit, onVcdn: () -> Unit, onArchive: () -> Unit) {
    var selected by remember { mutableStateOf<TestUploadHost?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("???? ??? ?????", fontFamily = Cairo) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("?? ??? ??????? ????? ?????? Internet Archive ????? ????? ????? (???????? ?????? ?? Supabase).", fontFamily = Tajawal, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                for (host in TestUploadHost.entries) {
                    val checked = selected == host
                    Row(
                        Modifier.fillMaxWidth()
                            .testTag("test_upload_host_${host.name.lowercase()}")
                            .selectable(selected = checked, enabled = host.selectable, role = Role.RadioButton, onClick = { selected = host })
                            .padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = checked, onClick = null, enabled = host.selectable)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(host.label, fontFamily = Cairo, fontWeight = FontWeight.Bold)
                            Text(host.detail, fontFamily = Tajawal, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected == TestUploadHost.VCDN || selected == TestUploadHost.ARCHIVE, onClick = {
                when (selected) {
                    TestUploadHost.VCDN -> onVcdn()
                    TestUploadHost.ARCHIVE -> onArchive()
                    else -> {}
                }
            }) {
                Text(if (selected == TestUploadHost.ARCHIVE) "??? ??? Internet Archive" else "??? ??? VCDN", fontFamily = Cairo)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("?????", fontFamily = Cairo) } }
    )
}

@Composable
private fun LiveUploadStatusCard(
    panelBg: Color,
    borderCol: Color,
    primary: Color,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val st = UploadJobs.stage
    val pct = UploadJobs.pct
    val err = UploadJobs.lastError
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val stages = remember {
        listOf(
            1 to "المرحلة ١",
            2 to "المرحلة ٢",
            3 to "المرحلة ٣",
            4 to "المرحلة ٤",
            5 to "المرحلة ٥"
        )
    }
    val accent = when (st) {
        UploadStage.FAILED -> Color(0xFFFF3B5C)
        UploadStage.DONE -> Color(0xFF10B981)
        else -> primary
    }

    Surface(
        modifier = Modifier.fillMaxWidth().testTag("upload_pipeline_card"),
        shape = RoundedCornerShape(20.dp),
        color = panelBg,
        border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.42f))
    ) {
        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        when (st) {
                            UploadStage.FAILED -> Icons.Filled.ErrorOutline
                            UploadStage.DONE -> Icons.Filled.CheckCircle
                            else -> Icons.Filled.CloudUpload
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = UploadJobs.activeTitle.ifBlank { "مقطع فيديو" },
                        color = Ink,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = Cairo,
                        maxLines = 1
                    )
                    Text(
                        text = err ?: UploadJobs.status.ifBlank { st.label },
                        color = if (st == UploadStage.FAILED) accent else muted,
                        fontSize = 12.5.sp,
                        fontFamily = Tajawal
                    )
                }
                if (st != UploadStage.DONE && st != UploadStage.FAILED && pct in 0..100) {
                    Text(
                        text = "$pct%",
                        color = accent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = Cairo
                    )
                } else if (st == UploadStage.DONE || st == UploadStage.FAILED) {
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Filled.Close, "إغلاق", tint = muted, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (st != UploadStage.FAILED && st != UploadStage.DONE) {
                if (st != UploadStage.DONE && st != UploadStage.FAILED && pct in 0..100) {
                    LinearProgressIndicator(
                        progress = { (pct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = accent,
                        trackColor = borderCol
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = accent,
                        trackColor = borderCol
                    )
                }

                // Clear step timeline showing compression -> analysis -> check -> upload -> publish
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    stages.forEach { (stepNum, stepName) ->
                        val active = st.stepIndex == stepNum
                        val passed = st.stepIndex > stepNum
                        val pillCol = when {
                            active -> accent
                            passed -> accent.copy(alpha = 0.65f)
                            else -> muted.copy(alpha = 0.45f)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(if (active) 8.dp else 6.dp)
                                    .clip(CircleShape)
                                    .background(pillCol)
                            )
                            Text(
                                text = stepName,
                                color = if (active || passed) Ink else muted,
                                fontSize = 10.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                fontFamily = Cairo
                            )
                        }
                    }
                }
            } else if (st == UploadStage.FAILED && UploadJobs.canRetryLast) {
                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                    modifier = Modifier.fillMaxWidth().height(44.dp).testTag("upload_retry_button")
                ) {
                    Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("إعادة المحاولة", fontFamily = Cairo, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun StudioSourceTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    panelBg: Color,
    borderCol: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(68.dp),
        shape = RoundedCornerShape(18.dp),
        color = panelBg,
        border = androidx.compose.foundation.BorderStroke(1.dp, borderCol)
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Ink, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo, maxLines = 1)
                Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontFamily = Tajawal, maxLines = 1)
            }
        }
    }
}

@Composable
private fun UploadLoginGate(onNeedLogin: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val isDark = Pal.isDark
    val bgTop = if (isDark) Color(0xFF0A0D14) else Color(0xFFF3F6FB)
    val cardBg = if (isDark) Color(0xFF131822) else Color(0xFFFFFFFF)
    val borderCol = if (isDark) Color(0x26FFFFFF) else Color(0x180F172A)
    val muted = if (isDark) Color(0xFF9EA9BC) else Color(0xFF475569)

    Box(
        Modifier
            .fillMaxSize()
            .background(bgTop)
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        colors = listOf(primary.copy(alpha = if (isDark) 0.14f else 0.10f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.28f),
                        radius = size.maxDimension * 0.55f
                    )
                )
            }
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
            .navigationBarsPadding()
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .widthIn(max = 520.dp)
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .padding(bottom = 94.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Precision viewfinder studio stage sketch
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(196.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(cardBg)
                    .border(1.dp, borderCol, RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.fillMaxSize().padding(18.dp)) {
                    val w = size.width
                    val h = size.height
                    val corner = 20.dp.toPx()
                    val stroke = 2.dp.toPx()
                    val frameCol = Ink.copy(alpha = 0.28f)

                    // Viewfinder corner crop-marks
                    drawLine(frameCol, Offset(0f, 0f), Offset(corner, 0f), stroke, StrokeCap.Round)
                    drawLine(frameCol, Offset(0f, 0f), Offset(0f, corner), stroke, StrokeCap.Round)
                    drawLine(frameCol, Offset(w, 0f), Offset(w - corner, 0f), stroke, StrokeCap.Round)
                    drawLine(frameCol, Offset(w, 0f), Offset(w, corner), stroke, StrokeCap.Round)
                    drawLine(frameCol, Offset(0f, h), Offset(corner, h), stroke, StrokeCap.Round)
                    drawLine(frameCol, Offset(0f, h), Offset(0f, h - corner), stroke, StrokeCap.Round)
                    drawLine(frameCol, Offset(w, h), Offset(w - corner, h), stroke, StrokeCap.Round)
                    drawLine(frameCol, Offset(w, h), Offset(w, h - corner), stroke, StrokeCap.Round)

                    // Portrait 9:16 + Landscape 16:9 layered frames
                    val wideW = w * 0.58f
                    val wideH = h * 0.54f
                    val wideX = w * 0.14f
                    val wideY = h * 0.26f
                    drawRoundRect(
                        color = Ink.copy(alpha = 0.06f),
                        topLeft = Offset(wideX, wideY),
                        size = Size(wideW, wideH),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                    )
                    drawRoundRect(
                        color = Ink.copy(alpha = 0.22f),
                        topLeft = Offset(wideX, wideY),
                        size = Size(wideW, wideH),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                        style = Stroke(width = 1.4.dp.toPx())
                    )

                    val tallW = w * 0.27f
                    val tallH = h * 0.72f
                    val tallX = w * 0.60f
                    val tallY = h * 0.14f
                    drawRoundRect(
                        color = primary.copy(alpha = 0.14f),
                        topLeft = Offset(tallX, tallY),
                        size = Size(tallW, tallH),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                    )
                    drawRoundRect(
                        color = primary,
                        topLeft = Offset(tallX, tallY),
                        size = Size(tallW, tallH),
                        cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx()),
                        style = Stroke(width = 2.dp.toPx())
                    )

                    // Timeline bar at bottom
                    val barY = h * 0.88f
                    drawLine(Ink.copy(alpha = 0.12f), Offset(w * 0.18f, barY), Offset(w * 0.82f, barY), 3.dp.toPx(), StrokeCap.Round)
                    drawLine(primary, Offset(w * 0.18f, barY), Offset(w * 0.52f, barY), 3.dp.toPx(), StrokeCap.Round)
                }
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Videocam, contentDescription = null, tint = onPrimary, modifier = Modifier.size(24.dp))
                }
            }

            Spacer(Modifier.height(22.dp))

            Text(
                text = "استوديو النشر",
                color = primary,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Cairo
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "شارك مقاطعك مع الجمهور",
                color = Ink,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Cairo,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "سجّل دخولك لرفع المقاطع من معرضك أو تصويرها مباشرة ومتابعة التفاعل عليها.",
                color = muted,
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
                fontFamily = Tajawal,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(18.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StudioFeatureTile(
                    icon = Icons.Filled.CloudUpload,
                    label = "رفع بالخلفية",
                    cardBg = cardBg,
                    borderCol = borderCol,
                    primary = primary,
                    modifier = Modifier.weight(1f)
                )
                StudioFeatureTile(
                    icon = Icons.Filled.Hd,
                    label = "جودة واضحة",
                    cardBg = cardBg,
                    borderCol = borderCol,
                    primary = primary,
                    modifier = Modifier.weight(1f)
                )
                StudioFeatureTile(
                    icon = Icons.Filled.CameraAlt,
                    label = "تصوير مباشر",
                    cardBg = cardBg,
                    borderCol = borderCol,
                    primary = primary,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(22.dp))

            Button(
                onClick = onNeedLogin,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = onPrimary),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("upload_login_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Login, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "تسجيل الدخول للنشر",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = Cairo
                )
            }
        }
    }
}

@Composable
private fun StudioFeatureTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    cardBg: Color,
    borderCol: Color,
    primary: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = androidx.compose.foundation.BorderStroke(1.dp, borderCol)
    ) {
        Column(
            Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = primary, modifier = Modifier.size(20.dp))
            Text(label, color = Ink, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Cairo, maxLines = 1)
        }
    }
}
