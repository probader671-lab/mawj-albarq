package com.mawjalbarq.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/** True while the app UI is on screen (no phone notification is needed then). */
object Fg { @Volatile var on = false }

/** Holds a video id tapped from an external system notification until Feed loads it. */
object PendingNotifNav {
    var videoId by mutableStateOf<String?>(null)
}

private data class NotifActorMeta(val name: String, val avatarUrl: String?)
private data class NotifVideoMeta(val title: String, val thumbUrl: String?)
private data class NotifStyle(val subText: String, val body: String, val accent: Int, val actionTitle: String)

private suspend fun fetchBitmap(rawUrl: String?, maxDim: Int = 512): Bitmap? = withContext(Dispatchers.IO) {
    val u = rawUrl?.takeIf { it.startsWith("http") } ?: return@withContext null
    runCatching {
        val conn = (URL(u).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 5000
            doInput = true
        }
        try {
            if (conn.responseCode !in 200..299) return@withContext null
            conn.inputStream.use { stream ->
                val bmp = BitmapFactory.decodeStream(stream) ?: return@withContext null
                if (bmp.width <= maxDim && bmp.height <= maxDim) return@withContext bmp
                val ratio = minOf(maxDim.toFloat() / bmp.width, maxDim.toFloat() / bmp.height)
                Bitmap.createScaledBitmap(bmp, (bmp.width * ratio).toInt().coerceAtLeast(1), (bmp.height * ratio).toInt().coerceAtLeast(1), true)
            }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()
}

private fun toCircularBitmap(src: Bitmap): Bitmap {
    val size = minOf(src.width, src.height).coerceAtLeast(1)
    val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val r = size / 2f
    canvas.drawARGB(0, 0, 0, 0)
    canvas.drawCircle(r, r, r, paint)
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    val left = (src.width - size) / 2
    val top = (src.height - size) / 2
    canvas.drawBitmap(src, Rect(left, top, left + size, top + size), Rect(0, 0, size, size), paint)
    return out
}

private fun buildExternalNotification(
    ctx: Context,
    notifId: String,
    reqCode: Int,
    type: String,
    who: String,
    videoId: String?,
    videoTitle: String?,
    actorBitmap: Bitmap?,
    thumbBitmap: Bitmap?,
    fallbackLogo: Bitmap?
): android.app.Notification {
    val style = when (type) {
        "new_video" -> NotifStyle("مقطع جديد", if (!videoTitle.isNullOrBlank()) "$who نشر: $videoTitle" else "$who نزّل مقطع فيديو جديد", 0xFFFF7A1A.toInt(), "مشاهدة الآن")
        "like" -> NotifStyle("إعجاب جديد", if (!videoTitle.isNullOrBlank()) "$who أعجبه مقطعك «$videoTitle»" else "$who أعجبه مقطعك", 0xFFFF2D55.toInt(), "عرض المقطع")
        "comment" -> NotifStyle("تعليق جديد", if (!videoTitle.isNullOrBlank()) "$who علّق على «$videoTitle»" else "$who علّق على مقطعك", 0xFF06B6D4.toInt(), "قراءة التعليق")
        else -> NotifStyle("متابع جديد", "$who بدأ بمتابعتك الآن", 0xFF8B5CF6.toInt(), "عرض الملف")
    }
    val sub = style.subText
    val text = style.body
    val colorInt = style.accent
    val ctaLabel = style.actionTitle

    val launchIntent = Intent(ctx, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        if (!videoId.isNullOrBlank()) putExtra("open_video_id", videoId)
    }
    val open = PendingIntent.getActivity(ctx, reqCode, launchIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val largeAvatar = actorBitmap?.let { toCircularBitmap(it) } ?: fallbackLogo

    val builder = NotificationCompat.Builder(ctx, PushWorker.CH)
        .setSmallIcon(R.drawable.ic_notif_mawj)
        .setLargeIcon(largeAvatar)
        .setColor(colorInt)
        .setContentTitle(who)
        .setContentText(text)
        .setSubText("موج البرق • $sub")
        .setCategory(NotificationCompat.CATEGORY_SOCIAL)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .setGroup("mawj_social_group")
        .setShowWhen(true)
        .setContentIntent(open)
        .setAutoCancel(true)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .addAction(0, ctaLabel, open)

    if (thumbBitmap != null) {
        builder.setStyle(
            NotificationCompat.BigPictureStyle()
                .bigPicture(thumbBitmap)
                .bigLargeIcon(null as Bitmap?)
                .setBigContentTitle(who)
                .setSummaryText(text)
        )
    } else {
        builder.setStyle(
            NotificationCompat.BigTextStyle()
                .setBigContentTitle(who)
                .bigText(text)
        )
    }

    return builder.build()
}

/** Shows one rich phone notification for a notification row. */
suspend fun showPhoneNotification(ctx: Context, id: String, type: String, actorId: String?, videoId: String? = null) {
    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    var who = "مستخدم"
    var avatarUrl: String? = null
    if (!actorId.isNullOrBlank() && actorId != "null") {
        val (c, t) = api("GET", "/rest/v1/profiles?id=eq.$actorId&select=full_name,avatar_url")
        if (c == 200) runCatching {
            val o = JSONArray(t).optJSONObject(0)
            who = o?.optString("full_name").orEmpty().ifBlank { "مستخدم" }
            avatarUrl = o?.let { if (it.isNull("avatar_url")) null else it.optString("avatar_url") }
        }
    }
    var videoTitle: String? = null
    var thumbUrl: String? = null
    if (!videoId.isNullOrBlank() && videoId != "null") {
        val (cv, tv) = api("GET", "/rest/v1/videos?id=eq.$videoId&select=title,thumbnail_url")
        if (cv == 200) runCatching {
            val ov = JSONArray(tv).optJSONObject(0)
            videoTitle = ov?.optString("title")?.takeIf { it.isNotBlank() && it != "فيديو" }
            thumbUrl = ov?.let { if (it.isNull("thumbnail_url")) null else it.optString("thumbnail_url")?.let { u -> Media.thumb(u, 480) } }
        }
    }
    PushWorker.ensureChannel(ctx)
    val actorBmp = fetchBitmap(avatarUrl, 200)
    val thumbBmp = fetchBitmap(thumbUrl, 640)
    val fallbackLogo = runCatching { BitmapFactory.decodeResource(ctx.resources, R.drawable.logo_mark) }.getOrNull()
    val n = buildExternalNotification(
        ctx = ctx,
        notifId = id,
        reqCode = id.hashCode(),
        type = type,
        who = who,
        videoId = videoId,
        videoTitle = videoTitle,
        actorBitmap = actorBmp,
        thumbBitmap = thumbBmp,
        fallbackLogo = fallbackLogo
    )
    try { NotificationManagerCompat.from(ctx).notify(id.hashCode(), n) } catch (_: SecurityException) {}
}

/** Push without Firebase: a periodic background check of the user's notification rows shown as rich phone notifications. */
class PushWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        if (!TermsOfUse.accepted(ctx)) return Result.success()
        App.init(ctx)
        val u = App.userId ?: return Result.success()
        if (Fg.on) return Result.success()
        val sp = ctx.getSharedPreferences("push", Context.MODE_PRIVATE)
        val last = sp.getString("last_$u", null)
        val nowIso = java.time.Instant.now().toString()
        if (last == null) { sp.edit().putString("last_$u", nowIso).apply(); return Result.success() }   // first run: do not replay old rows
        val enc = java.net.URLEncoder.encode(last, "UTF-8")
        val (c, t) = api("GET", "/rest/v1/notifications?user_id=eq.$u&is_read=eq.false&created_at=gt.$enc&type=in.(new_video,like,comment,follow)&select=id,type,actor_id,video_id,created_at&order=created_at.asc&limit=20")
        if (c != 200) return if (c == -1) Result.retry() else Result.success()
        val a = try { JSONArray(t) } catch (_: Exception) { return Result.success() }
        if (a.length() == 0) return Result.success()

        val actorIds = (0 until a.length()).mapNotNull { a.getJSONObject(it).optString("actor_id").takeIf { s -> s.isNotBlank() && s != "null" } }.distinct()
        val videoIds = (0 until a.length()).mapNotNull { a.getJSONObject(it).optString("video_id").takeIf { s -> s.isNotBlank() && s != "null" } }.distinct()

        val actors = HashMap<String, NotifActorMeta>()
        if (actorIds.isNotEmpty()) {
            val (c2, t2) = api("GET", "/rest/v1/profiles?id=in.(${actorIds.joinToString(",")})&select=id,full_name,avatar_url")
            if (c2 == 200) runCatching {
                val b = JSONArray(t2)
                for (i in 0 until b.length()) {
                    val o = b.getJSONObject(i)
                    actors[o.getString("id")] = NotifActorMeta(
                        name = o.optString("full_name").ifBlank { "مستخدم" },
                        avatarUrl = if (o.isNull("avatar_url")) null else o.optString("avatar_url")
                    )
                }
            }
        }

        val videoMetas = HashMap<String, NotifVideoMeta>()
        if (videoIds.isNotEmpty()) {
            val (cv, tv) = api("GET", "/rest/v1/videos?id=in.(${videoIds.joinToString(",")})&select=id,title,thumbnail_url")
            if (cv == 200) runCatching {
                val bv = JSONArray(tv)
                for (i in 0 until bv.length()) {
                    val o = bv.getJSONObject(i)
                    videoMetas[o.getString("id")] = NotifVideoMeta(
                        title = o.optString("title").takeIf { s -> s.isNotBlank() && s != "فيديو" }.orEmpty(),
                        thumbUrl = if (o.isNull("thumbnail_url")) null else o.optString("thumbnail_url")?.let { s -> Media.thumb(s, 480) }
                    )
                }
            }
        }

        ensureChannel(ctx)
        val canPost = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        var newest: String = last
        val fallbackLogo = runCatching { BitmapFactory.decodeResource(ctx.resources, R.drawable.logo_mark) }.getOrNull()
        val avatarCache = HashMap<String, Bitmap?>()
        val thumbCache = HashMap<String, Bitmap?>()

        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val ts = o.optString("created_at"); if (ts > newest) newest = ts
            if (!canPost) continue
            val nid = o.optString("id")
            val aid = o.optString("actor_id")
            val vid = if (o.isNull("video_id")) null else o.optString("video_id").takeIf { it.isNotBlank() && it != "null" }
            val actor = actors[aid]
            val who = actor?.name ?: "مستخدم"
            val vMeta = vid?.let { videoMetas[it] }
            val actorBmp = actor?.avatarUrl?.let { url -> avatarCache.getOrPut(url) { fetchBitmap(url, 200) } }
            val thumbBmp = vMeta?.thumbUrl?.let { url -> thumbCache.getOrPut(url) { fetchBitmap(url, 640) } }

            val n = buildExternalNotification(
                ctx = ctx,
                notifId = nid,
                reqCode = nid.hashCode() + i,
                type = o.optString("type"),
                who = who,
                videoId = vid,
                videoTitle = vMeta?.title,
                actorBitmap = actorBmp,
                thumbBitmap = thumbBmp,
                fallbackLogo = fallbackLogo
            )
            try { NotificationManagerCompat.from(ctx).notify(nid.hashCode(), n) } catch (_: SecurityException) {}
        }
        sp.edit().putString("last_$u", newest).apply()
        return Result.success()
    }

    companion object {
        const val CH = "mawj_updates_rich"
        fun ensureChannel(ctx: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(CH, "تحديثات وتفاعلات موج البرق", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "إشعارات الإعجابات والتعليقات والمتابعين والمقاطع الجديدة"
                    enableLights(true)
                    lightColor = 0xFFFF7A1A.toInt()
                    enableVibration(true)
                    setShowBadge(true)
                }
                mgr.createNotificationChannel(channel)
            }
        }
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<PushWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("mawj_push", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
