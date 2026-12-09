package com.mawjalbarq.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.FileProvider
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.*
import okhttp3.Request
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** Watermark badge (app icon + "موج البرق" on a dark pill) that drifts around the frame, clearly visible but not covering the whole picture. */
private fun buildBadge(ctx: Context, logo: Bitmap, minSide: Int): Bitmap {
    val bh = (minSide * 0.095f).roundToInt().coerceAtLeast(40)
    val pad = (bh * 0.16f)
    val ic = Bitmap.createScaledBitmap(logo, (bh - 2 * pad).roundToInt(), (bh - 2 * pad).roundToInt(), true)
    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE; textSize = bh * 0.46f; isFakeBoldText = true
        typeface = try { androidx.core.content.res.ResourcesCompat.getFont(ctx, R.font.tajawal) } catch (_: Exception) { null }
        setShadowLayer(bh * 0.06f, 0f, 0f, 0xAA000000.toInt())
    }
    val label = "موج البرق"
    val tw = tp.measureText(label)
    val bw = (pad * 3 + ic.width + tw).roundToInt()
    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB0000000.toInt() }
    c.drawRoundRect(0f, 0f, bw.toFloat(), bh.toFloat(), bh / 2f, bh / 2f, bg)
    val ip = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    val clipPath = android.graphics.Path().apply { addCircle(pad + ic.width / 2f, bh / 2f, ic.width / 2f, android.graphics.Path.Direction.CW) }
    c.save(); c.clipPath(clipPath); c.drawBitmap(ic, pad, pad, ip); c.restore()
    val fm = tp.fontMetrics
    c.drawText(label, pad * 2 + ic.width, bh / 2f - (fm.ascent + fm.descent) / 2f, tp)
    return bmp
}

private class MovingLogoOverlay(private val w: Int, private val h: Int, private val badge: Bitmap) : BitmapOverlay() {
    // The badge bitmap is tiny and static. Only its position and opacity change per frame, through overlay
    // settings handled on the GPU. (Before, a full-size frame bitmap was cleared, redrawn and re-uploaded for
    // every video frame on the CPU, which was the main reason sharing took over a minute.)
    private val halfX = (badge.width / 2f) / w
    private val halfY = (badge.height / 2f) / h

    override fun getBitmap(presentationTimeUs: Long): Bitmap = badge

    override fun getOverlaySettings(presentationTimeUs: Long): androidx.media3.effect.OverlaySettings {
        val t = presentationTimeUs / 1_000_000.0
        val fx = halfX + (1f - 2f * halfX) * (0.5 + 0.5 * sin(t * 0.55)).toFloat()
        val fy = halfY + (1f - 2f * halfY) * (0.5 + 0.5 * sin(t * 0.4 + 1.3)).toFloat()
        val alpha = ((205 + 25 * sin(t * 1.6)).coerceIn(150.0, 240.0) / 255.0).toFloat()
        return androidx.media3.effect.OverlaySettings.Builder()
            .setBackgroundFrameAnchor(2f * fx - 1f, 1f - 2f * fy)
            .setOverlayFrameAnchor(0f, 0f)
            .setAlphaScale(alpha)
            .build()
    }
}

object ShareVideo {
    var status by mutableStateOf<String?>(null)
        private set
    /** 0..1 while a step reports real progress, null when the step has no measurable progress. */
    var progress by mutableStateOf<Float?>(null)
        private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var transformer: Transformer? = null

    fun cancel() {
        job?.cancel(); transformer?.cancel(); transformer = null; status = null; progress = null
    }

    private fun linkShare(ctx: Context, v: Video) {
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "${v.title} - موج البرق\n${v.url}"), "مشاركة"))
    }

    fun share(ctx: Context, v: Video) {
        if (status != null) return
        status = "جاري تجهيز الفيديو للمشاركة..."
        progress = null
        job = scope.launch {
            val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            val src = File(dir, "src.mp4"); val out = File(dir, "mawj_${v.id.take(8)}.mp4")
            try {
                val ok = withContext(Dispatchers.IO) { download(v.url, src) { p -> progress = p; status = "جاري تنزيل الفيديو... " + (p * 100).toInt() + "%" } }
                if (!ok) throw IllegalStateException("download")
                status = "جاري إضافة العلامة المائية..."
                progress = 0f
                val ph = androidx.media3.transformer.ProgressHolder()
                val poll = launch {
                    while (true) {
                        val tr = transformer
                        if (tr != null && tr.getProgress(ph) == Transformer.PROGRESS_STATE_AVAILABLE) { status = "جاري إضافة العلامة المائية... " + ph.progress + "%"; progress = ph.progress / 100f }
                        kotlinx.coroutines.delay(500)
                    }
                }
                val done = exportWithLogo(ctx, src, out)
                poll.cancel()
                if (!done) throw IllegalStateException("export")
                status = null; progress = null
                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", out)
                val i = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_TEXT, "${v.title} - موج البرق")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ctx.startActivity(Intent.createChooser(i, "مشاركة"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = null; progress = null
                Toast.makeText(ctx, "تعذر تجهيز الفيديو، تتم مشاركة الرابط", Toast.LENGTH_SHORT).show()
                linkShare(ctx, v)
            } finally {
                src.delete(); status = null; progress = null
            }
        }
    }

    private fun download(url: String, f: File, onProgress: (Float) -> Unit): Boolean = try {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) return false
            val total = r.body!!.contentLength()
            r.body!!.byteStream().use { i -> f.outputStream().use { o ->
                val buf = ByteArray(64 * 1024); var done = 0L; var lastPct = -1
                while (true) {
                    val n = i.read(buf); if (n < 0) break
                    o.write(buf, 0, n); done += n
                    if (total > 0) { val pct = (done * 100 / total).toInt(); if (pct != lastPct) { lastPct = pct; onProgress(pct / 100f) } }
                }
            } }
            true
        }
    } catch (e: Exception) { false }

    private suspend fun exportWithLogo(ctx: Context, src: File, out: File): Boolean = suspendCancellableCoroutine { cont ->
        Handler(Looper.getMainLooper()).post {
            try {
                val r = MediaMetadataRetriever()
                var w: Int; var h: Int
                try {
                    r.setDataSource(src.absolutePath)
                    w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
                } finally { r.release() }
                if (w <= 0 || h <= 0) { if (cont.isActive) cont.resume(false); return@post }
                // same size cap as uploads, then draw the overlay at the final size
                val limit = if (h > w) 960 else 540
                if (h > limit) { val s = limit.toFloat() / h; w = (w * s).roundToInt(); h = limit }
                w = w and 1.inv(); h = h and 1.inv()
                val logo = BitmapFactory.decodeResource(ctx.resources, R.drawable.logo_mark)
                val effects = ArrayList<Effect>()
                effects.add(Presentation.createForHeight(h))
                effects.add(OverlayEffect(ImmutableList.of(MovingLogoOverlay(w, h, buildBadge(ctx, logo, minOf(w, h))))))
                val item = EditedMediaItem.Builder(MediaItem.fromUri(android.net.Uri.fromFile(src))).setEffects(Effects(emptyList(), effects)).build()
                val enc = DefaultEncoderFactory.Builder(ctx)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(3_000_000).build()).build()
                val t = Transformer.Builder(ctx).setVideoMimeType(MimeTypes.VIDEO_H264).setEncoderFactory(enc)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) { if (cont.isActive) cont.resume(true) }
                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) { if (cont.isActive) cont.resume(false) }
                    }).build()
                transformer = t
                out.delete()
                t.start(item, out.absolutePath)
                cont.invokeOnCancellation { Handler(Looper.getMainLooper()).post { t.cancel() } }
            } catch (e: Exception) { if (cont.isActive) cont.resume(false) }
        }
    }
}

@Composable
fun ShareProgressHost() {
    val s = ShareVideo.status ?: return
    // A small card at the bottom instead of a blocking dialog, so videos keep playing and can be browsed while the export runs.
    androidx.compose.ui.window.Popup(
        alignment = Alignment.BottomCenter,
        offset = androidx.compose.ui.unit.IntOffset(0, -(180 * androidx.compose.ui.platform.LocalDensity.current.density).toInt()),
        properties = androidx.compose.ui.window.PopupProperties(focusable = false, clippingEnabled = false)
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp).fillMaxWidth()
                .background(androidx.compose.ui.graphics.Color(0xF2141A24), androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s, color = androidx.compose.ui.graphics.Color.White, fontSize = 13.sp, fontFamily = Cairo, modifier = Modifier.weight(1f))
                TextButton(onClick = { ShareVideo.cancel() }) { Text("إلغاء", fontFamily = Cairo) }
            }
            Spacer(Modifier.height(6.dp))
            val pr = ShareVideo.progress
            if (pr != null) LinearProgressIndicator(progress = { pr }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}
