package com.mawjalbarq.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ModeComment
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.Instant

data class Post(
    val id: String,
    val userId: String,
    val text: String,
    val mediaType: String,
    val mediaUrl: String?,
    val thumbUrl: String?,
    val videoId: String?,
    val author: String,
    val avatar: String?,
    val verified: Boolean,
    val likes: Int,
    val liked: Boolean,
    val comments: Int,
    val pinned: Boolean,
    val at: String = "",
    val ts: String = ""
)

private const val POSTS_PAGE = 30

object DemoPosts {
    val items = mutableStateListOf<Post>()
    val comments = mutableStateMapOf<String, List<Comment>>()
    val likedIds = mutableStateMapOf<String, Boolean>()
    fun clear() {
        items.clear()
        comments.clear()
        likedIds.clear()
    }
}

private val FeedSeparatorColor: Color get() = if (Pal.isDark) Color(0xFF13203C) else Color(0xFFDDE6F5)
private val GalleryGreen = Color(0xFF45BD62)

private fun formatRelativeTime(iso: String): String {
    if (iso.isBlank()) return ""
    return try {
        val diff = Duration.between(Instant.parse(iso), Instant.now())
        val mins = diff.toMinutes().coerceAtLeast(0)
        val hours = diff.toHours()
        val days = diff.toDays()
        when {
            mins < 1 -> "الآن"
            mins < 60 -> "$mins د"
            hours < 24 -> "$hours س"
            days < 7 -> "$days ي"
            else -> iso.take(10)
        }
    } catch (_: Exception) {
        iso.take(10)
    }
}

suspend fun loadPosts(after: Post? = null): List<Post>? {
    val cur = if (after == null) "" else {
        val ts = java.net.URLEncoder.encode(after.ts, "UTF-8")
        "&pinned=eq.false&or=(created_at.lt.$ts,and(created_at.eq.$ts,id.lt.${after.id}))"
    }
    val (c, t) = api(
        "GET",
        "/rest/v1/social_posts?select=id,user_id,created_at,content,media_url,thumbnail_url,media_type,video_id,pinned,profiles!social_posts_user_id_fkey(full_name,avatar_url,verified),post_likes(count),post_comments(count)&is_deleted=eq.false$cur&order=pinned.desc,created_at.desc,id.desc&limit=$POSTS_PAGE"
    )
    if (c != 200) return null
    return try {
        val a = JSONArray(t)
        val me = App.userId
        // which of these posts did I like: one extra query for the page, not an embedded row per like
        val likedByMe = HashSet<String>()
        if (me != null && !App.isDemo && a.length() > 0) {
            val ids = (0 until a.length()).joinToString(",") { a.getJSONObject(it).getString("id") }
            val (lc, lt) = api("GET", "/rest/v1/post_likes?user_id=eq.$me&post_id=in.($ids)&select=post_id")
            if (lc == 200) try { val b = JSONArray(lt); for (i in 0 until b.length()) likedByMe.add(b.getJSONObject(i).getString("post_id")) } catch (_: Exception) {}
        }
        fun cnt(o: JSONObject, k: String) = o.optJSONArray(k)?.optJSONObject(0)?.optInt("count", 0) ?: 0
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            val id = o.getString("id")
            val pr = o.optJSONObject("profiles")
            val mediaType = o.optString("media_type", "none")
            val mediaUrl = if (o.isNull("media_url")) null else o.optString("media_url").ifBlank { null }
            val thumbUrl = if (o.isNull("thumbnail_url")) null else o.optString("thumbnail_url").ifBlank { null }
            val videoId = if (o.isNull("video_id")) null else o.optString("video_id").ifBlank { null }
            val demoLiked = App.isDemo && DemoPosts.likedIds[id] == true
            val demoExtraComments = if (App.isDemo) DemoPosts.comments[id]?.size ?: 0 else 0
            Post(
                id = id,
                userId = o.optString("user_id"),
                text = if (o.isNull("content")) "" else o.optString("content"),
                mediaType = mediaType,
                mediaUrl = mediaUrl,
                thumbUrl = thumbUrl,
                videoId = videoId,
                author = pr?.optString("full_name").orEmpty().ifBlank { "مستخدم" },
                avatar = if (pr == null || pr.isNull("avatar_url")) null else pr.optString("avatar_url").ifBlank { null },
                verified = pr?.optBoolean("verified", false) ?: false,
                likes = cnt(o, "post_likes") + if (demoLiked) 1 else 0,
                liked = likedByMe.contains(id) || demoLiked,
                comments = cnt(o, "post_comments") + demoExtraComments,
                pinned = o.optBoolean("pinned", false),
                at = formatRelativeTime(o.optString("created_at")),
                ts = o.optString("created_at")
            )
        }
    } catch (_: Exception) {
        null
    }
}

private suspend fun uploadImage(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        val bytes = scaledJpeg(ctx, uri, 1600, 85) ?: ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
        val sig = cloudSign("image") ?: return@withContext null
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).addSig(sig)
            .addFormDataPart("file", "p.jpg", bytes.toRequestBody("image/jpeg".toMediaType()))
            .build()
        http.newCall(Request.Builder().url("https://api.cloudinary.com/v1_1/${Cfg.CLOUD}/image/upload").post(body).build())
            .execute().use { if (it.code == 200) JSONObject(it.body!!.string()).getString("secure_url") else null }
    } catch (_: Exception) {
        null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostsScreen(onNeedLogin: () -> Unit, onSuggestions: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var posts by remember { mutableStateOf<List<Post>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var morePosts by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var composing by remember { mutableStateOf(false) }
    var autoPickPhoto by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSaved by remember { mutableStateOf(false) }
    var openComments by remember { mutableStateOf<Post?>(null) }
    var reportPost by remember { mutableStateOf<Post?>(null) }
    var creatorId by remember { mutableStateOf<String?>(null) }
    var previewImage by remember { mutableStateOf<String?>(null) }
    var postPublishedNotice by remember { mutableStateOf(false) }
    val dismissedIds = remember { mutableStateListOf<String>() }
    LaunchedEffect(postPublishedNotice) {
        if (postPublishedNotice) {
            kotlinx.coroutines.delay(3000)
            postPublishedNotice = false
        }
    }

    fun refresh() {
        scope.launch {
            refreshing = true
            val r = loadPosts()
            if (r == null) {
                if (App.isDemo && DemoPosts.items.isNotEmpty()) {
                    posts = DemoPosts.items.toList()
                    failed = false
                } else {
                    failed = true
                }
            } else {
                posts = if (App.isDemo && DemoPosts.items.isNotEmpty()) {
                    val demoIds = DemoPosts.items.mapTo(HashSet()) { it.id }
                    DemoPosts.items.toList() + r.filter { !demoIds.contains(it.id) }
                } else r
                morePosts = r.size >= POSTS_PAGE
                failed = false
            }
            refreshing = false
        }
    }

    LaunchedEffect(Unit) { refresh() }

    val savedIds = remember {
        mutableStateListOf<String>().apply {
            addAll(ctx.getSharedPreferences("posts", Context.MODE_PRIVATE).getStringSet("saved", emptySet())!!)
        }
    }

    fun toggleSaved(id: String) {
        if (savedIds.contains(id)) savedIds.remove(id) else savedIds.add(id)
        ctx.getSharedPreferences("posts", Context.MODE_PRIVATE).edit().putStringSet("saved", savedIds.toSet()).apply()
    }

    val conn = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -12f) Ui.barVisible = false else if (available.y > 12f) Ui.barVisible = true
                return Offset.Zero
            }
        }
    }

    val surf = MaterialTheme.colorScheme.surface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val hairline = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Top Brand + Actions Header
        Row(
            Modifier
                .fillMaxWidth()
                .background(surf)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .border(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.logo_mark),
                        contentDescription = "موج البرق",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                }
                Column {
                    Text(
                        "المنشورات",
                        color = Ink,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = Cairo
                    )
                    Text(
                        "مجتمع موج البرق",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = Tajawal
                    )
                }
            }
            HeaderIconBtn(Icons.Filled.ArrowUpward, "منشور جديد", "posts_create_button") {
                if (App.loggedIn) {
                    autoPickPhoto = false
                    composing = true
                } else onNeedLogin()
            }
            Spacer(Modifier.width(6.dp))
            HeaderIconBtn(Icons.Filled.Lightbulb, "الاقتراحات", "posts_suggestions_button", tint = LampYellowInk) { onSuggestions() }
            Spacer(Modifier.width(6.dp))
            HeaderIconBtn(
                if (searchOpen) Icons.Filled.Close else Icons.Filled.Search,
                "بحث",
                "posts_search_button"
            ) {
                searchOpen = !searchOpen
                if (!searchOpen) searchQuery = ""
            }
            Spacer(Modifier.width(6.dp))
            BadgedBox(badge = {
                if (savedIds.isNotEmpty()) Badge(containerColor = Color(0xFFFF2D55)) { Text(savedIds.size.toString(), color = Ink, fontSize = 10.sp) }
            }) {
                HeaderIconBtn(Icons.Filled.Bookmark, "المحفوظات", "posts_saved_button") {
                    showSaved = true
                }
            }
        }

        androidx.compose.animation.AnimatedVisibility(visible = postPublishedNotice) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF10B981).copy(alpha = if (Pal.isDark) 0.16f else 0.12f))
                    .padding(horizontal = 14.dp, vertical = 9.dp)
                    .testTag("post_published_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.CheckCircle, null, tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                Text("تم النشر بنجاح!", color = Ink, fontFamily = Cairo, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (searchOpen) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(surf)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth().testTag("posts_search_input"),
                    placeholder = { Text("ابحث في المنشورات أو الهاشتاج...", fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(999.dp),
                    leadingIcon = { Icon(Icons.Filled.Search, null, tint = muted) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Close, "مسح", tint = muted)
                            }
                        }
                    }
                )
            }
        }

        if (refreshing && posts != null) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = surf
            )
        } else {
            HorizontalDivider(thickness = 0.5.dp, color = hairline)
        }

        var debouncedQuery by remember { mutableStateOf("") }
        LaunchedEffect(searchQuery) { if (searchQuery.isBlank()) debouncedQuery = "" else { kotlinx.coroutines.delay(400); debouncedQuery = searchQuery } }
        val visiblePosts = remember(posts, debouncedQuery, dismissedIds.size) {
            val q = debouncedQuery.trim()
            posts?.filter { p ->
                !dismissedIds.contains(p.id) &&
                    (q.isEmpty() || p.text.contains(q, ignoreCase = true) || p.author.contains(q, ignoreCase = true))
            }
        }

        LazyColumn(
            Modifier.weight(1f).nestedScroll(conn),
            contentPadding = PaddingValues(bottom = 86.dp)
        ) {
            // Elevated Composer Card
            item(key = "composer") {
                val cardShape = RoundedCornerShape(20.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .clip(cardShape)
                        .background(surf)
                        .border(0.85.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f), cardShape)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .border(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), CircleShape)
                            .padding(2.dp)
                    ) {
                        Avatar(App.avatar, App.name.ifBlank { "م" }, 38)
                    }
                    Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .border(0.85.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            .clickable {
                                if (App.loggedIn) {
                                    autoPickPhoto = false
                                    composing = true
                                } else onNeedLogin()
                            }
                            .testTag("posts_composer_pill")
                            .padding(horizontal = 15.dp, vertical = 10.dp)
                    ) {
                        Text("شارك أفكارك مع المجتمع...", color = muted, fontSize = 13.5.sp, fontFamily = Tajawal)
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier
                            .minimumInteractiveComponentSize()
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(GalleryGreen.copy(alpha = 0.14f))
                            .border(0.85.dp, GalleryGreen.copy(alpha = 0.35f), CircleShape)
                            .clickable {
                                if (App.loggedIn) {
                                    autoPickPhoto = true
                                    composing = true
                                } else onNeedLogin()
                            }
                            .testTag("posts_composer_photo"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, "إضافة صورة", tint = GalleryGreen, modifier = Modifier.size(20.dp))
                    }
                }
            }

            // Elevated Stories Card
            item(key = "stories") {
                val cardShape = RoundedCornerShape(20.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .clip(cardShape)
                        .background(surf)
                        .border(0.85.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.24f), cardShape)
                        .padding(vertical = 10.dp)
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                        Text("القصص اليومية", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                    }
                    StoriesStrip(onNeedLogin = onNeedLogin, tallCards = true)
                }
            }

            when {
                failed && visiblePosts == null -> item(key = "err") {
                    Column(
                        Modifier.fillMaxWidth().background(surf).padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("تعذر تحميل المنشورات", color = muted, fontFamily = Cairo)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { refresh() }, shape = RoundedCornerShape(50)) {
                            Text("إعادة المحاولة", fontFamily = Cairo)
                        }
                    }
                }
                visiblePosts == null -> items(3, key = { "post_sk_$it" }) {
                    PostSkeletonItem(FeedSeparatorColor)
                }
                visiblePosts.isEmpty() -> item(key = "empty") {
                    val cardShape = RoundedCornerShape(22.dp)
                    val pCol = MaterialTheme.colorScheme.primary
                    val sCol = MaterialTheme.colorScheme.secondary
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .clip(cardShape)
                            .background(surf)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        pCol.copy(alpha = if (Pal.isDark) 0.12f else 0.07f),
                                        Color.Transparent,
                                        sCol.copy(alpha = if (Pal.isDark) 0.10f else 0.06f)
                                    )
                                )
                            )
                            .border(
                                1.dp,
                                Brush.linearGradient(listOf(pCol.copy(alpha = 0.36f), sCol.copy(alpha = 0.32f))),
                                cardShape
                            )
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(pCol, sCol))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (searchQuery.isNotBlank()) Icons.Filled.SearchOff else Icons.Filled.Forum,
                                null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            if (searchQuery.isNotBlank()) "لا توجد نتائج مطابقة للبحث" else "ساحة المنشورات بانتظارك",
                            color = Ink,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = Cairo,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            if (searchQuery.isNotBlank()) "جرّب كلمات أخرى أو تصفح كل المنشورات" else "شارك فكرة، صورة، أو سؤالاً مع مجتمع موج البرق الآن",
                            color = muted,
                            fontSize = 13.sp,
                            fontFamily = Tajawal,
                            textAlign = TextAlign.Center
                        )
                        Box(
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Brush.horizontalGradient(listOf(pCol, sCol)))
                                .clickable {
                                    if (searchQuery.isNotBlank()) {
                                        searchQuery = ""
                                    } else if (App.loggedIn) {
                                        autoPickPhoto = false
                                        composing = true
                                    } else {
                                        onNeedLogin()
                                    }
                                }
                                .padding(horizontal = 22.dp, vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    if (searchQuery.isNotBlank()) Icons.Filled.Close else Icons.Filled.ArrowUpward,
                                    null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    if (searchQuery.isNotBlank()) "مسح البحث" else "انشر الآن",
                                    color = Color.White,
                                    fontFamily = Cairo,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
                else -> items(visiblePosts, key = { it.id }) { p ->
                    PostFeedItem(
                        p = p,
                        saved = savedIds.contains(p.id),
                        onAuthorClick = { if (p.userId.isNotBlank()) creatorId = p.userId },
                        onFollow = {
                            if (!App.loggedIn) onNeedLogin()
                            else scope.launch { Feed.toggleFollow(p.userId) }
                        },
                        onReport = { reportPost = p },
                        onDismiss = { dismissedIds.add(p.id) },
                        onImageClick = { previewImage = it },
                        onVideoClick = {
                            val match = p.videoId?.let { vid -> Feed.videos.firstOrNull { it.id == vid } }
                            val target = match ?: p.mediaUrl?.let { url ->
                                Video(
                                    id = p.videoId ?: p.id,
                                    title = p.text.ifBlank { p.author },
                                    desc = p.text,
                                    url = url,
                                    thumb = p.thumbUrl,
                                    author = p.author,
                                    likes = p.likes,
                                    comments = p.comments,
                                    userId = p.userId,
                                    avatar = p.avatar
                                )
                            }
                            if (target != null) Feed.activeVideo = target
                        },
                        onLike = {
                            if (!App.loggedIn) onNeedLogin()
                            else scope.launch {
                                val u = App.userId!!
                                val nextLiked = !p.liked
                                posts = posts?.map { x ->
                                    if (x.id == p.id) x.copy(liked = nextLiked, likes = (x.likes + if (nextLiked) 1 else -1).coerceAtLeast(0))
                                    else x
                                }
                                if (App.isDemo) {
                                    if (nextLiked) DemoPosts.likedIds[p.id] = true else DemoPosts.likedIds.remove(p.id)
                                    val di = DemoPosts.items.indexOfFirst { it.id == p.id }
                                    if (di >= 0) {
                                        DemoPosts.items[di] = DemoPosts.items[di].copy(
                                            liked = nextLiked,
                                            likes = (DemoPosts.items[di].likes + if (nextLiked) 1 else -1).coerceAtLeast(0)
                                        )
                                    }
                                    return@launch
                                }
                                if (p.liked) api("DELETE", "/rest/v1/post_likes?user_id=eq.$u&post_id=eq.${p.id}")
                                else api("POST", "/rest/v1/post_likes", JSONObject().put("user_id", u).put("post_id", p.id).toString())
                            }
                        },
                        onComment = { openComments = p },
                        onSave = { toggleSaved(p.id) },
                        onShare = {
                            ctx.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND)
                                        .setType("text/plain")
                                        .putExtra(Intent.EXTRA_TEXT, "${p.text}\n- ${p.author} على موج البرق"),
                                    "مشاركة"
                                )
                            )
                        }
                    )
                }
            }
                if (morePosts && searchQuery.isBlank() && visiblePosts != null) item(key = "more_posts") {
                    LaunchedEffect(posts?.size) {
                        if (!loadingMore) {
                            loadingMore = true
                            val cur = posts
                            val r = loadPosts(cur?.lastOrNull { !it.pinned } ?: cur?.lastOrNull())
                            if (r == null) morePosts = false else if (cur != null) {
                                val seen = cur.mapTo(HashSet()) { it.id }
                                posts = cur + r.filter { seen.add(it.id) }
                                morePosts = r.size >= POSTS_PAGE
                            }
                            loadingMore = false
                        }
                    }
                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) }
                }
        }
    }

    previewImage?.let { url ->
        Dialog(onDismissRequest = { previewImage = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AsyncImage(url, "معاينة الصورة", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                IconButton(
                    onClick = { previewImage = null },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(12.dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0x99000000))
                ) {
                    Icon(Icons.Filled.Close, "إغلاق", tint = Color.White)
                }
            }
        }
    }

    creatorId?.let { id ->
        CreatorSheet(id, onPlay = { vid ->
            creatorId = null
            Feed.videos.firstOrNull { it.id == vid }?.let { Feed.activeVideo = it }
        }) { creatorId = null }
    }

    reportPost?.let { p -> ReportSheet("post", p.id) { reportPost = null } }

    if (showSaved) {
        SavedPage(posts, savedIds, { toggleSaved(it) }, { p -> showSaved = false; openComments = p }, { v -> showSaved = false; Feed.minimizedVideo = null; Feed.activeVideo = v }, { showSaved = false })
    }

    if (composing) {
        ModalBottomSheet(
            sheetState = fullSheet(),
            onDismissRequest = { composing = false; autoPickPhoto = false },
            containerColor = MaterialTheme.colorScheme.surface,
            dragHandle = { BottomSheetDefaults.DragHandle(color = if (Pal.isDark) Color(0x55FFFFFF) else Color(0x55000000)) }
        ) {
            var text by remember { mutableStateOf("") }
            var img by remember { mutableStateOf<Uri?>(null) }
            var busy by remember { mutableStateOf(false) }
            val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) img = it }
            LaunchedEffect(autoPickPhoto) {
                if (autoPickPhoto) {
                    autoPickPhoto = false
                    pick.launch("image/*")
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp).navigationBarsPadding().imePadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("إنشاء منشور", color = Ink, fontSize = 18.sp, fontFamily = Cairo, modifier = Modifier.weight(1f))
                    IconButton(onClick = { composing = false }) {
                        Icon(Icons.Filled.Close, "إغلاق", tint = muted)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(App.avatar, App.name.ifBlank { "م" }, 40)
                    Spacer(Modifier.width(10.dp))
                    Text(App.name.ifBlank { "مستخدم" }, color = Ink, fontFamily = Cairo, fontSize = 15.sp)
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().testTag("post_compose_input"),
                    placeholder = { Text("بم تفكر؟") },
                    minLines = 3,
                    shape = RoundedCornerShape(16.dp)
                )
                if (img != null) {
                    Box(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(14.dp))) {
                        AsyncImage(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        IconButton(
                            onClick = { img = null },
                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(32.dp).clip(CircleShape).background(Color(0xAA000000))
                        ) {
                            Icon(Icons.Filled.Close, "إزالة الصورة", tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = { PermissionHub.requestMediaLibrary(ctx) { pick.launch("image/*") } },
                        enabled = !busy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("post_compose_pick_image")
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, null, tint = GalleryGreen, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (img == null) "صورة" else "تغيير الصورة", fontFamily = Cairo)
                    }
                    Button(
                        enabled = !busy && (text.isNotBlank() || img != null),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("post_compose_submit"),
                        onClick = {
                            busy = true
                            scope.launch {
                                if (App.isDemo) {
                                    val newPost = Post(
                                        id = "demo_post_${System.currentTimeMillis()}",
                                        userId = App.userId ?: App.DEMO_USER_ID,
                                        text = text.trim(),
                                        mediaType = if (img != null) "image" else "none",
                                        mediaUrl = img?.toString(),
                                        thumbUrl = null,
                                        videoId = null,
                                        author = App.name.ifBlank { "حساب تجريبي" },
                                        avatar = App.avatar,
                                        verified = false,
                                        likes = 0,
                                        liked = false,
                                        comments = 0,
                                        pinned = false,
                                        at = "الآن",
                                        ts = Instant.now().toString()
                                    )
                                    DemoPosts.items.add(0, newPost)
                                    busy = false
                                    composing = false
                                    postPublishedNotice = true
                                    android.widget.Toast.makeText(ctx, "تم النشر", android.widget.Toast.LENGTH_SHORT).show()
                                    refresh()
                                    return@launch
                                }
                                val url = img?.let { uploadImage(ctx, it) }
                                val b = JSONObject().put("user_id", App.userId).put("content", text.trim())
                                if (url != null) b.put("media_url", url).put("media_type", "image")
                                val (c, _) = api("POST", "/rest/v1/social_posts", b.toString())
                                busy = false
                                if (c in 200..299) {
                                    composing = false
                                    postPublishedNotice = true
                                    android.widget.Toast.makeText(ctx, "تم النشر", android.widget.Toast.LENGTH_SHORT).show()
                                    refresh()
                                }
                            }
                        }
                    ) {
                        Text(if (busy) "جاري النشر..." else "نشر", fontFamily = Cairo)
                    }
                }
            }
        }
    }

    openComments?.let { p ->
        PostCommentsSheet(
            post = p,
            onNeedLogin = { openComments = null; onNeedLogin() },
            onClose = { openComments = null; refresh() }
        )
    }
}

@Composable
private fun HeaderIconBtn(icon: ImageVector, desc: String, tag: String, tint: Color = Ink, onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f))
            .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), CircleShape)
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun PostFeedItem(
    p: Post,
    saved: Boolean,
    onAuthorClick: () -> Unit,
    onFollow: () -> Unit,
    onReport: () -> Unit,
    onDismiss: () -> Unit,
    onImageClick: (String) -> Unit,
    onVideoClick: () -> Unit,
    onLike: () -> Unit,
    onComment: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    val surf = MaterialTheme.colorScheme.surface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    val isFollowing = Feed.following[p.userId] == true
    var expanded by remember(p.id) { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(20.dp)

    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 5.dp)
            .clip(cardShape)
            .background(surf)
            .border(
                width = if (p.pinned) 1.1.dp else 0.85.dp,
                color = if (p.pinned) primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
                shape = cardShape
            )
    ) {
        // Post Header
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .then(
                        if (p.verified || p.pinned) Modifier.border(1.5.dp, primary.copy(alpha = 0.65f), CircleShape).padding(2.dp)
                        else Modifier
                    )
                    .clickable(onClick = onAuthorClick),
                contentAlignment = Alignment.Center
            ) {
                Avatar(p.avatar, p.author, 40)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        p.author,
                        color = Ink,
                        fontFamily = Cairo,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).clickable(onClick = onAuthorClick)
                    )
                    if (p.verified) {
                        Icon(Icons.Filled.Verified, "موثق", tint = primary, modifier = Modifier.size(15.dp))
                    }
                    if (p.userId.isNotBlank() && p.userId != App.userId) {
                        Text(
                            if (isFollowing) "تتابعه" else "متابعة",
                            color = if (isFollowing) muted else primary,
                            fontFamily = Cairo,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(if (isFollowing) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f) else primary.copy(alpha = 0.14f))
                                .clickable(onClick = onFollow)
                                .padding(horizontal = 9.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (p.pinned) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(primary.copy(alpha = 0.15f))
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(Icons.Filled.PushPin, null, tint = primary, modifier = Modifier.size(10.dp))
                            Text("مثبت", color = primary, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                        }
                    }
                    if (p.at.isNotBlank()) {
                        Text(p.at, color = muted, fontSize = 11.5.sp)
                    }
                    Icon(Icons.Filled.Public, "عام", tint = muted.copy(alpha = 0.8f), modifier = Modifier.size(12.dp))
                }
            }
            IconButton(onClick = onReport, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Filled.MoreHoriz, "خيارات", tint = muted, modifier = Modifier.size(21.dp))
            }
            IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                Icon(Icons.Filled.Close, "إخفاء", tint = muted, modifier = Modifier.size(20.dp))
            }
        }

        // Post Text with Hashtag Highlight + Expandable "... المزيد"
        if (p.text.isNotBlank()) {
            val annotated = remember(p.text, primary) {
                buildAnnotatedString {
                    append(p.text)
                    Regex("#[\\p{L}\\p{N}_]+").findAll(p.text).forEach { m ->
                        addStyle(SpanStyle(color = primary, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
                    }
                }
            }
            val needsTruncate = !expanded && (p.text.length > 120 || p.text.count { it == '\n' } >= 3)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                Text(
                    text = annotated,
                    color = Ink,
                    fontSize = 15.sp,
                    lineHeight = 22.5.sp,
                    maxLines = if (expanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis
                )
                if (needsTruncate) {
                    Text("عرض المزيد...", color = primary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, fontFamily = Cairo, modifier = Modifier.padding(top = 3.dp))
                }
            }
        }

        // Rounded Inset Media
        if (p.mediaType == "image" && p.mediaUrl != null) {
            Spacer(Modifier.height(6.dp))
            AsyncImage(
                model = p.mediaUrl,
                contentDescription = p.text.ifBlank { "صورة المنشور" },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .heightIn(min = 180.dp, max = 420.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (Pal.isDark) Color(0xFF0A0E14) else Color(0xFFE5E9F0))
                    .clickable { onImageClick(p.mediaUrl) },
                contentScale = ContentScale.Crop
            )
        } else if (p.mediaType == "video" && (p.thumbUrl != null || p.mediaUrl != null)) {
            Spacer(Modifier.height(6.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .height(240.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
                    .clickable(onClick = onVideoClick),
                contentAlignment = Alignment.Center
            ) {
                val preview = p.thumbUrl ?: p.mediaUrl
                if (preview != null) {
                    AsyncImage(preview, "فيديو المنشور", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color(0xA60E131B))
                        .border(1.2.dp, primary.copy(alpha = 0.8f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.PlayArrow, "تشغيل الفيديو", tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Text(
                    "فيديو",
                    color = Color.White,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = Cairo,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x990B0F17))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }

        // Engagement Count Summary
        if (p.likes > 0 || p.comments > 0) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (p.likes > 0) {
                    Box(
                        Modifier
                            .size(19.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(primary, MaterialTheme.colorScheme.secondary))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.ThumbUp, null, tint = Color.Black, modifier = Modifier.size(11.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("${p.likes}", color = muted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.weight(1f))
                if (p.comments > 0) {
                    Text(
                        "${p.comments} تعليق",
                        color = muted,
                        fontSize = 12.5.sp,
                        modifier = Modifier.clickable(onClick = onComment)
                    )
                }
            }
        } else {
            Spacer(Modifier.height(8.dp))
        }

        HorizontalDivider(
            Modifier.padding(horizontal = 14.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
        )

        // 4-Action Bottom Bar with subtle pill highlight & spring bounce
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PostActionItem(
                icon = if (p.liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                label = "أعجبني",
                tint = if (p.liked) primary else muted,
                activeBg = if (p.liked) primary.copy(alpha = 0.13f) else Color.Transparent,
                modifier = Modifier.weight(1f),
                onClick = onLike
            )
            PostActionItem(
                icon = Icons.Outlined.ModeComment,
                label = "تعليق",
                tint = muted,
                modifier = Modifier.weight(1f),
                onClick = onComment
            )
            PostActionItem(
                icon = if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                label = if (saved) "محفوظ" else "حفظ",
                tint = if (saved) MaterialTheme.colorScheme.secondary else muted,
                activeBg = if (saved) MaterialTheme.colorScheme.secondary.copy(alpha = 0.13f) else Color.Transparent,
                modifier = Modifier.weight(1f),
                onClick = onSave
            )
            PostActionItem(
                icon = Icons.Outlined.Share,
                label = "مشاركة",
                tint = muted,
                modifier = Modifier.weight(1f),
                onClick = onShare
            )
        }
    }
}

@Composable
private fun PostActionItem(
    icon: ImageVector,
    label: String,
    tint: Color,
    activeBg: Color = Color.Transparent,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val sc = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .background(activeBg)
            .clickable {
                scope.launch { sc.animateTo(1.22f, tween(95)); sc.animateTo(1f, spring()) }
                onClick()
            }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(18.dp).scale(sc.value))
        Spacer(Modifier.width(5.dp))
        Text(label, color = tint, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, fontFamily = Cairo, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostCommentsSheet(post: Post, onNeedLogin: () -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var list by remember { mutableStateOf<List<Comment>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }

    var moreC by remember { mutableStateOf(false) }

    suspend fun loadMoreC() {
        val cur = list ?: return
        val last = cur.lastOrNull() ?: return
        val ts = java.net.URLEncoder.encode(last.ts, "UTF-8")
        val (c, t) = api("GET", "/rest/v1/post_comments?post_id=eq.${post.id}&is_deleted=eq.false&select=id,user_id,content,created_at,profiles!post_comments_user_id_fkey(full_name,avatar_url,verified)&or=(created_at.lt.$ts,and(created_at.eq.$ts,id.lt.${last.id}))&order=created_at.desc,id.desc&limit=${Feed.COMMENTS_PAGE}")
        if (c != 200) return
        try {
            val a = JSONArray(t)
            val more = (0 until a.length()).map {
                val o = a.getJSONObject(it); val pr = o.optJSONObject("profiles")
                Comment(
                    id = o.getString("id"), text = o.optString("content"),
                    author = pr?.optString("full_name").orEmpty().ifBlank { "مستخدم" },
                    avatar = if (pr == null || pr.isNull("avatar_url")) null else pr.optString("avatar_url").ifBlank { null },
                    at = formatRelativeTime(o.optString("created_at")),
                    verified = pr?.optBoolean("verified", false) == true,
                    userId = o.optString("user_id"),
                    ts = o.optString("created_at")
                )
            }
            val seen = cur.mapTo(HashSet()) { it.id }
            list = cur + more.filter { seen.add(it.id) }
            moreC = a.length() >= Feed.COMMENTS_PAGE
        } catch (_: Exception) {}
    }

    suspend fun load() {
        failed = false
        if (post.id.startsWith("demo_post_")) {
            list = DemoPosts.comments[post.id].orEmpty()
            moreC = false
            return
        }
        val (c, t) = api(
            "GET",
            "/rest/v1/post_comments?post_id=eq.${post.id}&is_deleted=eq.false&select=id,user_id,content,created_at,profiles!post_comments_user_id_fkey(full_name,avatar_url,verified)&order=created_at.desc,id.desc&limit=${Feed.COMMENTS_PAGE}"
        )
        if (c == 200) {
            try {
                val a = JSONArray(t)
                val remote = (0 until a.length()).map {
                    val o = a.getJSONObject(it)
                    val pr = o.optJSONObject("profiles")
                    Comment(
                        id = o.getString("id"),
                        text = o.optString("content"),
                        author = pr?.optString("full_name").orEmpty().ifBlank { "مستخدم" },
                        avatar = if (pr == null || pr.isNull("avatar_url")) null else pr.optString("avatar_url").ifBlank { null },
                        at = formatRelativeTime(o.optString("created_at")),
                        verified = pr?.optBoolean("verified", false) == true,
                        userId = o.optString("user_id"),
                        ts = o.optString("created_at")
                    )
                }
                list = if (App.isDemo) DemoPosts.comments[post.id].orEmpty() + remote else remote
                moreC = remote.size >= Feed.COMMENTS_PAGE
            } catch (_: Exception) {
                if (App.isDemo) list = DemoPosts.comments[post.id].orEmpty() else failed = true
            }
        } else {
            if (App.isDemo) list = DemoPosts.comments[post.id].orEmpty() else failed = true
        }
    }

    LaunchedEffect(post.id) { load() }

    fun send() {
        val t = text.trim()
        if (t.isBlank() || sending) return
        sending = true
        scope.launch {
            if (App.isDemo || post.id.startsWith("demo_post_")) {
                val entry = Comment(
                    id = "demo_pc_${System.currentTimeMillis()}",
                    text = t,
                    author = App.name.ifBlank { "حساب تجريبي" },
                    avatar = App.avatar,
                    at = "الآن",
                    verified = false,
                    userId = App.userId ?: App.DEMO_USER_ID,
                    ts = Instant.now().toString()
                )
                DemoPosts.comments[post.id] = listOf(entry) + DemoPosts.comments[post.id].orEmpty()
                val di = DemoPosts.items.indexOfFirst { it.id == post.id }
                if (di >= 0) DemoPosts.items[di] = DemoPosts.items[di].copy(comments = DemoPosts.items[di].comments + 1)
                text = ""
                CommentCelebration.trigger(t)
                load()
                sending = false
                return@launch
            }
            val (c, _) = api(
                "POST",
                "/rest/v1/post_comments",
                JSONObject().put("user_id", App.userId).put("post_id", post.id).put("content", t).toString()
            )
            if (c in 200..299) {
                text = ""
                CommentCelebration.trigger(t)
                load()
            } else {
                android.widget.Toast.makeText(ctx, "تعذر نشر التعليق", android.widget.Toast.LENGTH_SHORT).show()
            }
            sending = false
        }
    }

    ModalBottomSheet(
        sheetState = fullSheet(),
        onDismissRequest = onClose,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = if (Pal.isDark) Color(0x55FFFFFF) else Color(0x55000000)) }
    ) {
        val dark = Pal.isDark
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 360.dp, max = 600.dp)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .imePadding()
        ) {
            CommentsHeaderBar(
                count = list?.size ?: post.comments,
                darkSurface = dark,
                onClose = onClose
            )

            Box(Modifier.weight(1f, fill = true).fillMaxWidth()) {
                val l = list
                when {
                    failed -> CommentsErrorState(darkSurface = dark, onRetry = { scope.launch { load() } }, modifier = Modifier.align(Alignment.Center))
                    l == null -> ListSkeleton(5, Modifier.padding(16.dp))
                    l.isEmpty() -> CommentsEmptyState(darkSurface = dark, modifier = Modifier.align(Alignment.Center))
                    else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                        items(l, key = { it.id }) { c ->
                            FormattedCommentCard(c = c, darkSurface = dark)
                        }
                        if (moreC) item(key = "more_post_comments") {
                            LaunchedEffect(l.size) { loadMoreC() }
                            Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))
            FormattedCommentComposer(
                text = text,
                onTextChange = { text = it },
                sending = sending,
                loggedIn = App.loggedIn,
                darkSurface = dark,
                inputTag = "post_comment_input",
                sendTag = "post_comment_send",
                onNeedLogin = onNeedLogin,
                onSend = { send() }
            )
        }
    }
}
