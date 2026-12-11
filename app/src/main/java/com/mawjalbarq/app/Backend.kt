package com.mawjalbarq.app
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import okhttp3.MultipartBody
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object Cfg {
    const val URL = "https://oratzvhdqlicmusmkqsv.supabase.co"
    const val ANON = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Im9yYXR6dmhkcWxpY211c21rcXN2Iiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTU2NDg2OTMsImV4cCI6MjExMTIyNDY5M30.0WvbsSka86I7wWwxVsjTfvd64cAV5U9XwAoOCSQ3NiI"
    const val CLOUD = "wuuhfgal"
    const val PRESET = "mawj_unsigned"
}

val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(120, TimeUnit.SECONDS).writeTimeout(300, TimeUnit.SECONDS).build()

object App {
    const val DEMO_USER_ID = "00000000-0000-4000-8000-00000000de00"
    private lateinit var sp: SharedPreferences
    var token by mutableStateOf<String?>(null)
    var refresh by mutableStateOf<String?>(null)
    var userId by mutableStateOf<String?>(null)
    var email by mutableStateOf("")
    var name by mutableStateOf("")
    var bio by mutableStateOf("")
    var avatar by mutableStateOf<String?>(null)
    var banner by mutableStateOf<String?>(null)
    var publicId by mutableStateOf("")
    var isDemo by mutableStateOf(false)
    val loggedIn get() = token != null && userId != null
    /** SHA-256 of (app salt + ANDROID_ID). No raw identifier is stored or sent. */
    var deviceHash = ""
    fun init(ctx: Context) {
        try {
            val aid = android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: ""
            if (aid.isNotBlank()) deviceHash = java.security.MessageDigest.getInstance("SHA-256").digest(("mawj-v1:" + aid).toByteArray()).joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {}
        sp = ctx.getSharedPreferences("session", Context.MODE_PRIVATE)
        // Retire only sessions created by the old guest-login button. Real sessions stay signed in.
        if (sp.getBoolean("demo", false) || sp.getString("u", null) == DEMO_USER_ID) {
            sp.edit().remove("t").remove("r").remove("u").remove("e").remove("n")
                .remove("bio").remove("av").remove("ban").remove("pid").remove("demo").apply()
        }
        token = sp.getString("t", null); refresh = sp.getString("r", null); userId = sp.getString("u", null)
        email = sp.getString("e", "") ?: ""; name = sp.getString("n", "") ?: ""; bio = sp.getString("bio", "") ?: ""
        avatar = sp.getString("av", null); banner = sp.getString("ban", null); publicId = sp.getString("pid", "") ?: ""
        isDemo = sp.getBoolean("demo", false)
    }
    fun save() { sp.edit().putString("t", token).putString("r", refresh).putString("u", userId).putString("e", email).putString("n", name).putString("bio", bio).putString("av", avatar).putString("ban", banner).putString("pid", publicId).putBoolean("demo", isDemo).apply() }
    fun logout() { token = null; refresh = null; userId = null; email = ""; name = ""; bio = ""; avatar = null; banner = null; publicId = ""; isDemo = false; save(); Feed.liked.clear(); Feed.saved.clear(); Feed.following.clear(); Feed.demoComments.clear(); DemoPosts.clear(); DemoStories.clear(); Notifs.unread = 0; Notifs.isAdmin = false; ProfileCache.clear() }
    fun fromAuth(j: JSONObject) {
        isDemo = false
        token = j.optString("access_token"); refresh = j.optString("refresh_token")
        val u = j.optJSONObject("user")
        if (u != null) {
            userId = u.optString("id"); email = u.optString("email")
            val md = u.optJSONObject("user_metadata")
            // keep the name already known from the profile when the login metadata has none (token refresh must not reset it)
            name = md?.optString("full_name").orEmpty().ifBlank { name.ifBlank { "مستخدم" } }
        }
        save()
    }
}

suspend fun api(method: String, path: String, body: String? = null, prefer: String? = null, retry: Boolean = true): Pair<Int, String> =
    withContext(Dispatchers.IO) {
        val b = Request.Builder().url(Cfg.URL + path).header("apikey", Cfg.ANON)
            .header("Authorization", "Bearer " + (if (App.isDemo) Cfg.ANON else (App.token ?: Cfg.ANON)))
        if (prefer != null) b.header("Prefer", prefer)
        val rb = (body ?: "").toRequestBody("application/json".toMediaType())
        when (method) {
            "GET" -> b.get(); "DELETE" -> b.delete(); "POST" -> b.post(rb); else -> b.patch(rb)
        }
        val (code, text) = try {
            http.newCall(b.build()).execute().use { it.code to (it.body?.string() ?: "") }
        } catch (e: Exception) { -1 to "" }
        if (code == 401 && retry && !App.isDemo && App.refresh != null && refreshSession()) api(method, path, body, prefer, false) else code to text
    }

suspend fun refreshSession(): Boolean = withContext(Dispatchers.IO) {
    try {
        val rb = JSONObject().put("refresh_token", App.refresh).toString().toRequestBody("application/json".toMediaType())
        val r = Request.Builder().url(Cfg.URL + "/auth/v1/token?grant_type=refresh_token").header("apikey", Cfg.ANON).post(rb).build()
        http.newCall(r).execute().use {
            if (it.code == 200) { App.fromAuth(JSONObject(it.body!!.string())); true } else { App.logout(); false }
        }
    } catch (e: Exception) { false }
}

fun authError(code: Int, text: String): String {
    val t = text.lowercase()
    return when {
        code == -1 -> "تعذر الاتصال بالإنترنت"
        "invalid login" in t -> "البريد أو كلمة المرور غير صحيحة"
        "already" in t -> "هذا البريد مسجل مسبقاً"
        "password" in t -> "كلمة المرور ضعيفة (8 أحرف على الأقل)"
        "valid email" in t || "email" in t -> "البريد الإلكتروني غير صالح"
        "rate" in t -> "محاولات كثيرة، انتظر قليلاً"
        else -> "حدث خطأ، حاول مرة أخرى"
    }
}

/** Why and for how long the signed-in account is banned (read before logging out). */
suspend fun banMessage(): String {
    val (c, t) = api("GET", "/rest/v1/profiles?id=eq.${App.userId}&select=ban_expires_at,ban_reason")
    var exp: java.time.Instant? = null; var reason = ""
    if (c == 200) try {
        val o = JSONArray(t).optJSONObject(0)
        if (o != null && !o.isNull("ban_expires_at")) exp = java.time.Instant.parse(o.optString("ban_expires_at").replace(" ", "T").let { if (it.endsWith("Z") || it.contains("+")) it else it + "Z" })
        reason = o?.optString("ban_reason").orEmpty()
    } catch (_: Exception) {}
    val dur = if (exp == null) "الحظر دائم" else {
        val mins = java.time.Duration.between(java.time.Instant.now(), exp).toMinutes().coerceAtLeast(1)
        val left = when { mins >= 2880 -> "${(mins + 1439) / 1440} يوم"; mins >= 120 -> "${(mins + 59) / 60} ساعة"; else -> "$mins دقيقة" }
        "مدة الحظر المتبقية: $left"
    }
    val why = if (reason.isBlank() || reason.startsWith("admin") || reason == "banned device") "" else "\nالسبب: $reason"
    return "تم حظر حسابك.\n$dur$why"
}

object BanInfo { var msg by mutableStateOf<String?>(null) }

const val DEVICE_BANNED_MSG = "هذا الجهاز محظور من استخدام التطبيق"

/** Anonymous pre-check (signup). true = banned. */
suspend fun deviceBannedPre(): Boolean {
    if (App.deviceHash.isBlank()) return false
    val (c, t) = api("POST", "/rest/v1/rpc/is_device_banned", JSONObject().put("p_fingerprint", App.deviceHash).toString())
    return c == 200 && t.trim() == "true"
}

/** After login / app start: record the device for this account. true = banned (caller must log out). */
suspend fun registerDevice(): Boolean {
    if (App.isDemo || App.deviceHash.isBlank() || App.token == null) return false
    val (c, t) = api("POST", "/rest/v1/rpc/register_device",
        JSONObject().put("p_hash", App.deviceHash).put("p_model", android.os.Build.MODEL ?: "").put("p_os", "Android " + android.os.Build.VERSION.RELEASE).toString())
    return c == 200 && t.trim() == "true"
}

suspend fun signIn(email: String, pass: String): String? {
    val (c, t) = api("POST", "/auth/v1/token?grant_type=password", JSONObject().put("email", email).put("password", pass).toString())
    if (c != 200) return authError(c, t)
    val j = JSONObject(t)
    App.fromAuth(j)
    if (registerDevice()) { val m = banMessage(); App.logout(); return m }
    afterLogin(); return null
}

/** The avatar is uploaded AFTER the account exists: uploads are signed per logged-in user, and nobody is logged in during signup. */
suspend fun signUp(ctx: Context, name: String, email: String, pass: String, pic: android.net.Uri): String? {
    if (deviceBannedPre()) return DEVICE_BANNED_MSG
    val data = JSONObject().put("full_name", name)
    val (c, t) = api("POST", "/auth/v1/signup", JSONObject().put("email", email).put("password", pass).put("data", data).toString())
    if (c !in 200..299) return authError(c, t)
    val j = JSONObject(t)
    if (!j.has("access_token")) return "تحقق من بريدك لتأكيد الحساب"
    App.fromAuth(j); App.name = name.ifBlank { App.name }; App.save()
    val avatarUrl = uploadImageToCloud(ctx, pic, 512) ?: uploadImageToCloud(ctx, pic, 512)
    if (avatarUrl != null) App.avatar = avatarUrl
    App.save()
    api("PATCH", "/rest/v1/profiles?id=eq.${App.userId}", JSONObject().put("full_name", App.name).apply { if (avatarUrl != null) put("avatar_url", avatarUrl) }.toString())
    if (registerDevice()) { val m = banMessage(); App.logout(); return m }
    afterLogin(); return null
}

suspend fun afterLogin() {
    Feed.loadUserState()
    syncProfile()
    // a fresh login must not keep the previous account's follows, unread count or admin flag
    Feed.loadFollows(); Notifs.refreshCount(); Notifs.checkAdmin()
}

/** Reads the signed-in user's own name, photo and public id from the profile row (also on every app start). */
suspend fun syncProfile() {
    if (App.userId == null || App.isDemo) return
    val (c, t) = api("GET", "/rest/v1/profiles?id=eq.${App.userId}&select=full_name,avatar_url,public_id")
    if (c == 200) try {
        val o = JSONArray(t).optJSONObject(0) ?: return
        if (!o.isNull("full_name")) { App.name = o.getString("full_name") }
        if (!o.isNull("avatar_url")) { App.avatar = o.getString("avatar_url") }
        App.save()
        if (!o.isNull("public_id")) { App.publicId = o.getString("public_id") }
        App.save()
    } catch (_: Exception) {}
}

/** Signed-upload ticket from the cloudinary-sign edge function (logged-in users only, daily per-user limits). */
class CloudSig(val apiKey: String, val timestamp: String, val signature: String, val folder: String, val preset: String)
suspend fun cloudSign(kind: String): CloudSig? = withContext(Dispatchers.IO) {
    try {
        val (c, t) = api("POST", "/functions/v1/cloudinary-sign", JSONObject().put("kind", kind).toString())
        if (c != 200) return@withContext null
        val o = JSONObject(t)
        CloudSig(o.getString("api_key"), o.getString("timestamp").toString(), o.getString("signature"), o.getString("folder"), o.getString("upload_preset"))
    } catch (e: Exception) { null }
}
fun MultipartBody.Builder.addSig(s: CloudSig): MultipartBody.Builder = this
    .addFormDataPart("api_key", s.apiKey).addFormDataPart("timestamp", s.timestamp)
    .addFormDataPart("signature", s.signature).addFormDataPart("folder", s.folder).addFormDataPart("upload_preset", s.preset)

/** Decode a picked image, apply EXIF rotation, downscale so the LONG side is at most maxSide, re-encode JPEG. Null on any failure (decode error, empty output); callers fall back to the original bytes so a compression failure never blocks the upload. Camera photos are 4000px+ and must never go up raw. */
fun scaledJpeg(ctx: Context, uri: android.net.Uri, maxSide: Int, quality: Int): ByteArray? {
    return try {
        val cr = ctx.contentResolver
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, bounds) } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val opts = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = cr.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val ori = cr.openInputStream(uri)?.use { androidx.exifinterface.media.ExifInterface(it).getAttributeInt(androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION, androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL) } ?: androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL
        val deg = when (ori) {
            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (deg != 0f) {
            val m = android.graphics.Matrix(); m.postRotate(deg)
            val r = android.graphics.Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (r != bmp) bmp.recycle(); bmp = r
        }
        val longSide = maxOf(bmp.width, bmp.height)
        if (longSide > maxSide) {
            val s = maxSide.toFloat() / longSide
            val scaled = android.graphics.Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
            if (scaled != bmp) bmp.recycle(); bmp = scaled
        }
        val out = java.io.ByteArrayOutputStream()
        if (!bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality, out)) return null
        val bytes = out.toByteArray()
        bmp.recycle()
        return if (bytes.isEmpty()) null else bytes
    } catch (e: Exception) { null }
}

suspend fun uploadImageToCloud(ctx: Context, uri: android.net.Uri, maxSide: Int = 1600): String? = withContext(Dispatchers.IO) {
    try {
        val bytes = scaledJpeg(ctx, uri, maxSide, 85) ?: ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
        val sig = cloudSign("image") ?: return@withContext null
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).addSig(sig)
            .addFormDataPart("file", "a.jpg", bytes.toRequestBody("image/jpeg".toMediaType())).build()
        http.newCall(Request.Builder().url("https://api.cloudinary.com/v1_1/${Cfg.CLOUD}/image/upload").post(body).build()).execute().use {
            if (it.code == 200) JSONObject(it.body!!.string()).getString("secure_url") else null
        }
    } catch (e: Exception) { null }
}

object Theme { var prefs: ThemePrefs? = null }

/** One timed caption line from the AI transcript (Arabic auto-captions). Times are ms from video start. */
data class Caption(val startMs: Long, val endMs: Long, val text: String)

fun parseCaptions(o: JSONObject): List<Caption> {
    val a = o.optJSONArray("captions") ?: return emptyList()
    val out = ArrayList<Caption>(a.length())
    for (i in 0 until a.length()) {
        val c = a.optJSONObject(i) ?: continue
        val t = c.optString("t").trim()
        if (t.isEmpty()) continue
        out += Caption((c.optDouble("s", 0.0) * 1000).toLong(), (c.optDouble("e", 0.0) * 1000).toLong(), t)
    }
    return out
}

data class Video(
    val id: String,
    val title: String,
    val desc: String,
    val url: String,
    val thumb: String?,
    val author: String,
    val likes: Int,
    val comments: Int,
    val userId: String = "",
    val w: Int = 0,
    val h: Int = 0,
    val avatar: String? = null,
    val duration: Int = 0,
    val views: Long = 0L,
    val createdAt: String = "",
    val verified: Boolean = false,
    val followers: Long = 0L,
    val isQuran: Boolean = false,
    val musicScore: Float = 0f,
    val captions: List<Caption> = emptyList()
) {
    val portrait get() = h == 0 || h >= w
}
data class Comment(
    val id: String,
    val text: String,
    val author: String,
    val avatar: String? = null,
    val at: String = "",
    val likes: Int = 0,
    val verified: Boolean = false,
    val userId: String = "",
    val ts: String = ""
)

fun formatDuration(seconds: Int): String {
    if (seconds <= 0) return ""
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(java.util.Locale.US, h, m, s)
    else "%02d:%02d".format(java.util.Locale.US, m, s)
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(java.util.Locale.US, h, m, s)
    else "%02d:%02d".format(java.util.Locale.US, m, s)
}

fun formatCount(n: Long): String = when {
    n >= 1_000_000L -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1_000L -> String.format(java.util.Locale.US, "%.1fK", n / 1_000.0)
    else -> n.toString()
}

fun formatVideoDate(iso: String): String {
    if (iso.isBlank()) return ""
    return try {
        val diff = java.time.Duration.between(java.time.Instant.parse(iso), java.time.Instant.now())
        val mins = diff.toMinutes().coerceAtLeast(0)
        val hours = diff.toHours()
        val days = diff.toDays()
        when {
            mins < 1 -> "الآن"
            mins < 60 -> "منذ $mins د"
            hours < 24 -> "منذ $hours س"
            days < 7 -> "منذ $days ي"
            else -> iso.take(10)
        }
    } catch (_: Throwable) {
        iso.take(10)
    }
}

object Feed {
    val videos = mutableStateListOf<Video>()
    val clips: List<Video> get() = videos.filter { it.portrait }
    val wideVideos: List<Video> get() = videos.filter { !it.portrait }
    var loading by mutableStateOf(false)
    var loadingMore by mutableStateOf(false)
    var hasMore by mutableStateOf(true)
    var error by mutableStateOf(false)
    var isOffline by mutableStateOf(false)
    var cacheUpdatedAt by mutableStateOf(0L)
    val liked = mutableStateMapOf<String, Boolean>()
    val saved = mutableStateMapOf<String, Boolean>()
    var jumpTo by mutableStateOf<Int?>(null)
    var activeVideo by mutableStateOf<Video?>(null)
    var minimizedVideo by mutableStateOf<Video?>(null)
    private const val PAGE_SIZE = 30
    private var nextCursor: Video? = null  // keyset cursor: last video of the last page

    fun open(v: Video, onGoClips: () -> Unit) {
        if (!v.portrait) {
            minimizedVideo = null
            activeVideo = v
        } else {
            val idx = videos.indexOfFirst { it.id == v.id }
            if (idx >= 0) {
                jumpTo = idx
                onGoClips()
            } else {
                minimizedVideo = null
                activeVideo = v   // not in the feed list: single-video player (portrait player for vertical videos)
            }
        }
    }

    private fun parse(t: String): Pair<Int, List<Video>> {
        val a = JSONArray(t); val list = ArrayList<Video>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val pr = o.optJSONObject("profiles")
            list.add(
                Video(
                    id = o.getString("id"),
                    title = o.optString("title"),
                    desc = if (o.isNull("description")) "" else o.optString("description"),
                    url = o.getString("video_url"),
                    thumb = if (o.isNull("thumbnail_url")) null else o.optString("thumbnail_url"),
                    author = pr?.optString("full_name").orEmpty().ifBlank { "موج البرق" },
                    likes = o.optInt("likes"),
                    comments = o.optInt("comments_count"),
                    userId = o.optString("user_id"),
                    w = o.optInt("width"),
                    h = o.optInt("height"),
                    avatar = pr?.let { p -> if (p.isNull("avatar_url")) null else p.optString("avatar_url") },
                    duration = o.optDouble("duration", 0.0).toInt().coerceAtLeast(0),
                    views = o.optLong("views", 0L).coerceAtLeast(0L),
                    createdAt = o.optString("created_at"),
                    verified = pr?.optBoolean("verified", false) == true,
                    followers = pr?.optLong("followers_count", 0L)?.coerceAtLeast(0L) ?: 0L,
                    isQuran = o.optBoolean("is_quran", false),
                    musicScore = o.optDouble("music_score", 0.0).toFloat(),
                    captions = parseCaptions(o)
                )
            )
        }
        return a.length() to list.distinctBy { it.id }.distinctBy { it.url }
    }

    private var appCtx: Context? = null

    suspend fun restoreFromCache() {
        val ctx = appCtx ?: return
        val cached = VideoMetadataCache.load(ctx) ?: return
        withContext(Dispatchers.Main) {
            if (videos.isEmpty()) {
                videos.addAll(cached.videos)
            }
            cacheUpdatedAt = cached.updatedAtMs
        }
        if (!Ui.inClips) {
            val targets = cached.videos.filter { it.portrait }.ifEmpty { cached.videos }
            MediaCache.launchSmartPrefetch(ctx, targets, currentIndex = -1, lookahead = 3)
        }
    }

    private fun persistCacheAsync() {
        val ctx = appCtx ?: return
        val snapshot = videos.toList()
        if (snapshot.isEmpty()) return
        CoroutineScope(Dispatchers.IO).launch {
            VideoMetadataCache.save(ctx, snapshot)
        }
    }

    private fun cursorFilter(ts: String, id: String): String {
        val t = java.net.URLEncoder.encode(ts, "UTF-8")
        return "&or=(created_at.lt.$t,and(created_at.eq.$t,id.lt.$id))"
    }

    private fun videosQuery(limit: Int, after: Video?): String =
        "/rest/v1/videos?select=id,user_id,width,height,duration,views,created_at,title,description,video_url,thumbnail_url,likes,comments_count,is_quran,music_score,captions,profiles!videos_user_id_fkey(full_name,avatar_url,verified,followers_count)&status=eq.ready&deleted=eq.false" + VcdnMode.filter() + (if (after != null && after.createdAt.isNotBlank()) cursorFilter(after.createdAt, after.id) else "") + "&order=created_at.desc,id.desc&limit=$limit"

    suspend fun fetchVideoById(id: String): Video? {
        videos.firstOrNull { it.id == id }?.let { return it }
        val (c, t) = api("GET", "/rest/v1/videos?id=eq.$id&deleted=eq.false&select=id,user_id,width,height,duration,views,created_at,title,description,video_url,thumbnail_url,likes,comments_count,is_quran,music_score,captions,profiles!videos_user_id_fkey(full_name,avatar_url,verified,followers_count)&limit=1")
        if (c != 200) return null
        return runCatching { parse(t).second.firstOrNull() }.getOrNull()
    }

    /**
     * Quran-flagged videos only, read-only: same fields, same ready/not-deleted rules and same Test Mode filter as the feed.
     * Returns null when the request or the parsing fails, so the page can show a retry instead of an empty list.
     */
    suspend fun fetchQuranVideos(limit: Int = 60): List<Video>? {
        val path = "/rest/v1/videos?select=id,user_id,width,height,duration,views,created_at,title,description,video_url,thumbnail_url,likes,comments_count,is_quran,music_score,captions,profiles!videos_user_id_fkey(full_name,avatar_url,verified,followers_count)&status=eq.ready&deleted=eq.false&is_quran=eq.true" + VcdnMode.filter() + "&order=created_at.desc,id.desc&limit=$limit"
        val (c, t) = api("GET", path)
        if (c != 200) return null
        return try {
            withContext(Dispatchers.Default) { parse(t).second }
        } catch (e: Exception) {
            null
        }
    }

    suspend fun load() {
        if (loading) return
        loading = true; error = false
        if (videos.isEmpty()) {
            restoreFromCache()
        }
        var (c, t) = api("GET", videosQuery(PAGE_SIZE, null))
        if (c == 401 && !App.loggedIn) {
            // Saved session was expired and cleared by refreshSession(); retry public feed as guest
            val res = api("GET", videosQuery(PAGE_SIZE, null))
            c = res.first; t = res.second
        } else if (c == -1 || c >= 500) {
            kotlinx.coroutines.delay(700)
            val res = api("GET", videosQuery(PAGE_SIZE, null))
            c = res.first; t = res.second
        }
        if (c == 200) {
            try {
                // Parsing the JSON of a page is pure work: keep it off the main thread
                val (raw0, parsed0) = withContext(Dispatchers.Default) { parse(t) }
                val merged = ArrayList<Video>(parsed0)
                var cursor: Video? = parsed0.lastOrNull()
                var moreAvailable = raw0 >= PAGE_SIZE
                var extraPages = 0
                // Ensure at least 10 horizontal videos are ready in Home right after initial load with minimal extra requests
                while (moreAvailable && merged.count { !it.portrait } < 10 && extraPages < 3) {
                    val (cExtra, tExtra) = api("GET", videosQuery(PAGE_SIZE, cursor))
                    if (cExtra != 200) break
                    val (rawExtra, parsedExtra) = withContext(Dispatchers.Default) { parse(tExtra) }
                    if (rawExtra == 0) {
                        moreAvailable = false
                        break
                    }
                    cursor = parsedExtra.lastOrNull() ?: cursor
                    moreAvailable = rawExtra >= PAGE_SIZE
                    extraPages++
                    val seenIds = merged.mapTo(HashSet()) { it.id }
                    val seenUrls = merged.mapTo(HashSet()) { it.url }
                    parsedExtra.forEach { v ->
                        if (seenIds.add(v.id) && seenUrls.add(v.url)) merged.add(v)
                    }
                }
                Reco.ensureLoaded()
                val rankedAll = Reco.rank(merged)
                val unseen = rankedAll.filter { !Reco.seen(it) }
                val watched = rankedAll.filter { Reco.seen(it) }
                // watched videos only come back as the last resort: after every unseen one, or when nothing unseen is left
                val shown = if (unseen.isEmpty() || !moreAvailable) unseen + watched else unseen
                deferredSeen.clear(); if (shown.size == unseen.size) deferredSeen.addAll(watched)
                // Keep the displayed order stable across refreshes: the cached paint must not visibly swap
                // the video the user is looking at when the network ranking lands. Items already on screen
                // keep their positions; genuinely new or re-ranked items follow after them.
                val finalOrder = withContext(Dispatchers.Main) {
                    val current = videos.toList()
                    val mergedOrder = if (current.isEmpty()) shown else {
                        val inShown = shown.mapTo(HashSet()) { it.id }
                        val kept = current.filter { inShown.contains(it.id) }
                        val keptIds = kept.mapTo(HashSet()) { it.id }
                        kept + shown.filter { !keptIds.contains(it.id) }
                    }
                    videos.clear()
                    videos.addAll(mergedOrder)
                    nextCursor = cursor
                    hasMore = moreAvailable
                    isOffline = false
                    error = false
                    cacheUpdatedAt = System.currentTimeMillis()
                    mergedOrder
                }
                appCtx?.let { ctx ->
                    // Cache the order actually shown so the next cold start paints the same list
                    VideoMetadataCache.save(ctx, finalOrder)
                    if (!Ui.inClips) {
                        val targets = finalOrder.filter { it.portrait }.ifEmpty { finalOrder }
                        MediaCache.launchSmartPrefetch(ctx, targets, currentIndex = -1, lookahead = 3)
                    }
                }
            } catch (_: Exception) {
                if (videos.isEmpty()) error = true else isOffline = true
            }
        } else {
            if (videos.isEmpty()) error = true else isOffline = true
        }
        loading = false
        if (!isOffline) {
            loadUserState(); loadFollows(); Notifs.refreshCount()
        }
    }

    private val deferredSeen = ArrayList<Video>()

    /** Re-sort what is loaded (after a taste change such as a not-interested tap). */
    fun rerank() {
        val r = Reco.rank(videos.toList())
        videos.clear(); videos.addAll(r)
    }

    suspend fun loadMore(ensureWide: Boolean = false) {
        if (loading || loadingMore || !hasMore || isOffline) return
        loadingMore = true
        try {
            var pages = 0
            val maxPages = if (ensureWide) 2 else 1
            while (hasMore && pages < maxPages) {
                val (c, t) = api("GET", videosQuery(PAGE_SIZE, nextCursor))
                if (c != 200) { kotlinx.coroutines.delay(3000); break }   // back off so a failing request cannot retry in a tight loop
                val (raw, parsed) = parse(t)
                if (raw == 0) {
                    hasMore = false
                    break
                }
                nextCursor = parsed.lastOrNull() ?: nextCursor
                hasMore = raw >= PAGE_SIZE
                pages++
                var addedWide = 0
                withContext(Dispatchers.Main) {
                    val seenIds = videos.mapTo(HashSet()) { it.id }
                    val seenUrls = videos.mapTo(HashSet()) { it.url }
                    val ranked = Reco.rank(parsed)
                    ranked.forEach { v ->
                        if (seenIds.add(v.id) && seenUrls.add(v.url)) {
                            if (Reco.seen(v)) deferredSeen.add(v) else { videos.add(v); if (!v.portrait) addedWide++ }
                        }
                    }
                    if (!hasMore && deferredSeen.isNotEmpty()) { deferredSeen.forEach { d -> if (videos.none { it.id == d.id }) videos.add(d) }; deferredSeen.clear() }
                }
                if (ensureWide && addedWide >= 5) break
            }
            persistCacheAsync()
        } catch (_: Exception) {
        } finally {
            loadingMore = false
        }
    }

    val demoComments = mutableStateMapOf<String, List<Comment>>()

    suspend fun loadUserState() {
        val u = App.userId ?: return
        if (App.isDemo) {
            liked.clear()
            saved.clear()
            gp?.getStringSet("demo_liked", emptySet())?.forEach { liked[it] = true }
            gp?.getStringSet("demo_saved", emptySet())?.forEach { saved[it] = true }
            return
        }
        try {
            val (c1, t1) = api("GET", "/rest/v1/likes?user_id=eq.$u&select=video_id")
            if (c1 == 200) { liked.clear(); val a = JSONArray(t1); for (i in 0 until a.length()) liked[a.getJSONObject(i).getString("video_id")] = true }
            val (c2, t2) = api("GET", "/rest/v1/saved_videos?user_id=eq.$u&select=video_id")
            if (c2 == 200) { saved.clear(); val a = JSONArray(t2); for (i in 0 until a.length()) saved[a.getJSONObject(i).getString("video_id")] = true }
        } catch (_: Exception) {}
    }

    private fun bump(id: String, d: Int) {
        val i = videos.indexOfFirst { it.id == id }
        if (i >= 0) {
            videos[i] = videos[i].copy(likes = maxOf(0, videos[i].likes + d))
            persistCacheAsync()
        }
    }

    suspend fun toggleLike(id: String) {
        val u = App.userId ?: return
        if (liked[id] == true) {
            liked.remove(id); bump(id, -1); videos.firstOrNull { it.id == id }?.let { Reco.onLike(it, false) }
            if (App.isDemo) { gp?.edit()?.putStringSet("demo_liked", liked.keys.toSet())?.apply(); return }
            api("DELETE", "/rest/v1/likes?user_id=eq.$u&video_id=eq.$id")
        } else {
            liked[id] = true; bump(id, 1); videos.firstOrNull { it.id == id }?.let { Reco.onLike(it, true) }
            if (App.isDemo) { gp?.edit()?.putStringSet("demo_liked", liked.keys.toSet())?.apply(); return }
            api("POST", "/rest/v1/likes", JSONObject().put("user_id", u).put("video_id", id).toString())
        }
    }

    val following = mutableStateMapOf<String, Boolean>()
    suspend fun loadFollows() {
        val u = App.userId ?: return
        if (App.isDemo) {
            following.clear()
            gp?.getStringSet("demo_following", emptySet())?.forEach { following[it] = true }
            return
        }
        val (c, t) = api("GET", "/rest/v1/follows?follower_id=eq.$u&select=following_id")
        if (c == 200) try { following.clear(); val a = JSONArray(t); for (i in 0 until a.length()) following[a.getJSONObject(i).getString("following_id")] = true } catch (_: Exception) {}
    }
    suspend fun toggleFollow(id: String) {
        val u = App.userId ?: return
        if (id.isBlank() || id == u) return
        val wasFollowing = following[id] == true
        val delta = if (wasFollowing) -1L else 1L
        for (i in videos.indices) {
            if (videos[i].userId == id) {
                videos[i] = videos[i].copy(followers = maxOf(0L, videos[i].followers + delta))
            }
        }
        persistCacheAsync()
        if (wasFollowing) {
            following.remove(id); Reco.onFollow(id, false)
            if (App.isDemo) { gp?.edit()?.putStringSet("demo_following", following.keys.toSet())?.apply(); return }
            api("DELETE", "/rest/v1/follows?follower_id=eq.$u&following_id=eq.$id")
        } else {
            following[id] = true; Reco.onFollow(id, true)
            if (App.isDemo) { gp?.edit()?.putStringSet("demo_following", following.keys.toSet())?.apply(); return }
            api("POST", "/rest/v1/follows", JSONObject().put("follower_id", u).put("following_id", id).toString())
        }
    }

    private var gp: android.content.SharedPreferences? = null
    fun init(ctx: Context) {
        if (gp != null) return
        appCtx = ctx.applicationContext
        gp = appCtx!!.getSharedPreferences("guest_saved", Context.MODE_PRIVATE)
        CoroutineScope(Dispatchers.IO).launch { restoreFromCache() }
        if (App.userId == null) gp!!.getStringSet("ids", emptySet())!!.forEach { saved[it] = true }
    }

    suspend fun toggleSave(id: String) {
        val u = App.userId
        if (u == null) {
            if (saved[id] == true) saved.remove(id) else saved[id] = true
            gp?.edit()?.putStringSet("ids", saved.keys.toSet())?.apply()
            return
        }
        if (App.isDemo) {
            if (saved[id] == true) {
                saved.remove(id); videos.firstOrNull { it.id == id }?.let { Reco.onSave(it, false) }
            } else {
                saved[id] = true; videos.firstOrNull { it.id == id }?.let { Reco.onSave(it, true) }
            }
            gp?.edit()?.putStringSet("demo_saved", saved.keys.toSet())?.apply()
            return
        }
        if (saved[id] == true) {
            saved.remove(id); videos.firstOrNull { it.id == id }?.let { Reco.onSave(it, false) }; api("DELETE", "/rest/v1/saved_videos?user_id=eq.$u&video_id=eq.$id")
        } else {
            saved[id] = true; videos.firstOrNull { it.id == id }?.let { Reco.onSave(it, true) }
            api("POST", "/rest/v1/saved_videos", JSONObject().put("user_id", u).put("video_id", id).toString())
        }
    }

    const val COMMENTS_PAGE = 25

    /** One page of comments, newest first. Pass the last comment of the previous page as [after] for the next page. */
    suspend fun comments(id: String, after: Comment? = null): List<Comment>? {
        val cur = if (after != null && after.ts.isNotBlank()) {
            val t = java.net.URLEncoder.encode(after.ts, "UTF-8")
            "&or=(created_at.lt.$t,and(created_at.eq.$t,id.lt.${after.id}))"
        } else ""
        val (c, t) = api("GET", "/rest/v1/comments?video_id=eq.$id&is_deleted=eq.false&select=id,user_id,content,created_at,likes,profiles!comments_user_id_fkey(full_name,avatar_url,verified)$cur&order=created_at.desc,id.desc&limit=$COMMENTS_PAGE")
        if (c != 200) return if (after == null && App.isDemo) demoComments[id].orEmpty() else null
        return try {
            val a = JSONArray(t)
            val remote = (0 until a.length()).map {
                val o = a.getJSONObject(it)
                val pr = o.optJSONObject("profiles")
                Comment(
                    id = o.getString("id"),
                    text = o.optString("content"),
                    author = pr?.optString("full_name").orEmpty().ifBlank { "مستخدم" },
                    avatar = if (pr == null || pr.isNull("avatar_url")) null else pr.optString("avatar_url"),
                    at = formatVideoDate(o.optString("created_at")),
                    likes = o.optInt("likes", 0),
                    verified = pr?.optBoolean("verified", false) == true,
                    userId = o.optString("user_id"),
                    ts = o.optString("created_at")
                )
            }
            if (after == null && App.isDemo) demoComments[id].orEmpty() + remote else remote
        } catch (e: Exception) { if (after == null && App.isDemo) demoComments[id].orEmpty() else null }
    }

    suspend fun addComment(id: String, text: String): Boolean {
        val u = App.userId ?: return false
        if (App.isDemo) {
            val entry = Comment(
                id = "demo_c_${System.currentTimeMillis()}",
                text = text,
                author = App.name.ifBlank { "حساب تجريبي" },
                avatar = App.avatar,
                at = "الآن",
                verified = false,
                userId = u,
                ts = java.time.Instant.now().toString()
            )
            demoComments[id] = listOf(entry) + demoComments[id].orEmpty()
            val i = videos.indexOfFirst { it.id == id }
            if (i >= 0) {
                videos[i] = videos[i].copy(comments = videos[i].comments + 1)
                persistCacheAsync()
            }
            return true
        }
        val (c, _) = api("POST", "/rest/v1/comments", JSONObject().put("user_id", u).put("video_id", id).put("content", text).toString())
        if (c in 200..299) {
            val i = videos.indexOfFirst { it.id == id }
            if (i >= 0) {
                videos[i] = videos[i].copy(comments = videos[i].comments + 1)
                persistCacheAsync()
            }
            return true
        }
        return false
    }
}


/* ---------- admin actions (server re-checks is_admin on every call) ---------- */
object AdminApi {
    private suspend fun rpc(fn: String, body: JSONObject): Boolean {
        val (c, t) = api("POST", "/rest/v1/rpc/$fn", body.toString())
        return c == 200 && try { JSONObject(t).optBoolean("success", false) } catch (_: Exception) { false }
    }
    suspend fun banUser(id: String, reason: String, days: Int = 0) = rpc("admin_ban_user_devices", JSONObject().put("p_target", id).put("p_reason", reason).put("p_days", days))
    suspend fun setReportVideoVisibility(id: String, hide: Boolean, reason: String, days: Int = 0) =
        rpc("admin_set_report_video_visibility", JSONObject().put("p_video_id", id).put("p_action", if (hide) "hide" else "restore")
            .put("p_reason", reason).put("p_days", days)).also { ok ->
            if (ok && hide) Feed.videos.removeAll { it.id == id }
        }
    suspend fun removeVideo(id: String, reason: String) = rpc("admin_remove_video", JSONObject().put("p_video_id", id).put("p_reason", reason)).also {
        if (it) { Feed.videos.removeAll { v -> v.id == id } }
    }
    suspend fun restrictVideo(id: String, reason: String) = rpc("restrict_video", JSONObject().put("p_video", id).put("p_reason", reason)).also {
        if (it) { Feed.videos.removeAll { v -> v.id == id } }
    }
    suspend fun deleteComment(id: String) = rpc("admin_delete_comment", JSONObject().put("p_comment_id", id))
    suspend fun setSuggestion(id: String, status: String) = rpc("admin_set_suggestion", JSONObject().put("p_id", id).put("p_status", status))
}
