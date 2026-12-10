package com.mawjalbarq.app
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class Notif(val id: String, val type: String, val actor: String, val actorAvatar: String?, val videoId: String?, val at: String, val read: Boolean, val ts: String = "", val reason: String = "")

object Notifs {
    var unread by mutableIntStateOf(0)
    var isAdmin by mutableStateOf(false)
    suspend fun checkAdmin() { if (App.userId == null || App.isDemo) { isAdmin = false; return }; val (c, t) = api("POST", "/rest/v1/rpc/is_admin", "{}"); isAdmin = c == 200 && t.trim() == "true" }
    suspend fun refreshCount() {
        val u = App.userId ?: run { unread = 0; return }
        if (App.isDemo) { unread = 0; return }
        val (c, t) = api("GET", "/rest/v1/notifications?user_id=eq.$u&is_read=eq.false&select=id&limit=100")
        if (c == 200) try { unread = JSONArray(t).length() } catch (_: Exception) {}
    }
    const val PAGE = 30
    suspend fun load(after: Notif? = null): List<Notif>? {
        val u = App.userId ?: return emptyList()
        if (App.isDemo) return emptyList()
        val cur = if (after != null && after.ts.isNotBlank()) { val t = java.net.URLEncoder.encode(after.ts, "UTF-8"); "&or=(created_at.lt.$t,and(created_at.eq.$t,id.lt.${after.id}))" } else ""
        val (c, t) = api("GET", "/rest/v1/notifications?user_id=eq.$u&select=id,type,actor_id,video_id,created_at,is_read,reason$cur&order=created_at.desc,id.desc&limit=$PAGE")
        if (c != 200) return null
        return try {
            val a = JSONArray(t)
            val ids = (0 until a.length()).mapNotNull { a.getJSONObject(it).optString("actor_id").takeIf { s -> s.isNotBlank() && s != "null" } }.distinct()
            val names = HashMap<String, Pair<String, String?>>()
            if (ids.isNotEmpty()) {
                val (c2, t2) = api("GET", "/rest/v1/profiles?id=in.(${ids.joinToString(",")})&select=id,full_name,avatar_url")
                if (c2 == 200) { val b = JSONArray(t2); for (i in 0 until b.length()) { val o = b.getJSONObject(i)
                    names[o.getString("id")] = o.optString("full_name").ifBlank { "مستخدم" } to (if (o.isNull("avatar_url")) null else o.optString("avatar_url")) } }
            }
            (0 until a.length()).map {
                val o = a.getJSONObject(it); val aid = o.optString("actor_id")
                Notif(o.getString("id"), o.getString("type"), names[aid]?.first ?: "مستخدم", names[aid]?.second,
                    if (o.isNull("video_id")) null else o.optString("video_id"), o.optString("created_at").take(10), o.optBoolean("is_read"), o.optString("created_at"), if (o.isNull("reason")) "" else o.optString("reason"))
            }
        } catch (e: Exception) { null }
    }
    suspend fun markAllRead() {
        val u = App.userId ?: return
        if (App.isDemo) { unread = 0; return }
        api("PATCH", "/rest/v1/notifications?user_id=eq.$u&is_read=eq.false", JSONObject().put("is_read", true).toString())
        unread = 0
    }
}

@Composable
fun NotificationsScreen(onBack: () -> Unit, onOpenVideo: (String) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Notif>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var moreN by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showReports by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("all") }
    val permTick = PermissionHub.notifGrantVersion
    val notifGranted = remember(permTick) { PermissionHub.hasNotificationPermission(ctx) }

    LaunchedEffect(Unit) { Notifs.checkAdmin() }
    if (showQueue) { ModerationQueueScreen { showQueue = false }; return }
    if (showReports) { ReportsInboxScreen { showReports = false }; return }
    LaunchedEffect(Unit) { val r = Notifs.load(); if (r == null) failed = true else { list = r; moreN = r.size >= Notifs.PAGE }; Notifs.markAllRead() }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("notifs_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Ink)
            }
            Text("الإشعارات", color = Ink, fontSize = 23.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo, modifier = Modifier.weight(1f))
            IconButton(
                onClick = {
                    scope.launch {
                        failed = false
                        val r = Notifs.load()
                        if (r == null) failed = true else { list = r; moreN = r.size >= Notifs.PAGE }
                    }
                },
                modifier = Modifier.testTag("notifs_refresh")
            ) {
                Icon(Icons.Filled.Refresh, "تحديث", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (Notifs.isAdmin) TextButton(onClick = { showQueue = true }) { Text("المراجعة", fontFamily = Cairo) }
            if (Notifs.isAdmin) TextButton(onClick = { showReports = true }) { Text("البلاغات", fontFamily = Cairo) }
        }

        if (!notifGranted) {
            NotificationEnableCard(
                onAllowClick = { PermissionHub.requestNotifications(ctx, forcePrompt = true) }
            )
            Spacer(Modifier.height(10.dp))
        }

        val filters = remember {
            listOf("all" to "الكل", "like" to "الإعجابات", "comment" to "التعليقات", "follow" to "المتابعات", "new_video" to "المقاطع")
        }
        androidx.compose.foundation.lazy.LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(filters, key = { it.first }) { (key, label) ->
                val selected = filter == key
                FilterChip(
                    selected = selected,
                    onClick = { filter = key },
                    label = { Text(label, fontFamily = Cairo, fontSize = 12.sp) },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.testTag("notif_filter_$key")
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        val l = list
        val shown = remember(l, filter) {
            when {
                l == null -> null
                filter == "all" -> l
                else -> l.filter { it.type == filter }
            }
        }
        when {
            !App.loggedIn -> Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) {
                Text("سجّل الدخول لرؤية الإشعارات", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = Cairo)
            }
            failed -> Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.Center) {
                Text("تعذر تحميل الإشعارات", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = Cairo)
            }
            shown == null -> ListSkeleton()
            shown.isEmpty() -> Column(Modifier.fillMaxWidth().padding(top = 72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Notifications, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    if (filter == "all") "لا توجد إشعارات بعد" else "لا توجد إشعارات في هذا التصنيف",
                    color = Ink,
                    fontFamily = Cairo,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "سنخبرك هنا بالإعجابات والتعليقات والمتابعين",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp,
                    fontFamily = Tajawal
                )
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
                items(shown, key = { it.id }) { n ->
                    val (icon, tint, msg) = when (n.type) {
                        "like" -> Triple(Icons.Filled.Favorite, Color(0xFFFF2D55), "أعجبه مقطعك")
                        "comment" -> Triple(Icons.Filled.Comment, MaterialTheme.colorScheme.secondary, "علّق على مقطعك")
                        "new_video" -> Triple(Icons.Filled.VideoLibrary, MaterialTheme.colorScheme.primary, "نزّل فيديو جديد")
                        "moderation" -> Triple(Icons.Filled.Shield, Color(0xFFFFB300), "مقطع بانتظار مراجعتك")
                        "restricted" -> Triple(Icons.Filled.Shield, Color(0xFFFF2D55), "تم تقييد منشورك" + if (n.reason.isNotBlank()) ": " + n.reason else "")
                        "moderation_blocked" -> Triple(Icons.Filled.Shield, Color(0xFFFF2D55), "تم منع مقطع تلقائياً")
                        else -> Triple(Icons.Filled.PersonAdd, Color(0xFF8B5CF6), "بدأ بمتابعتك")
                    }
                    val card = if (n.read) MaterialTheme.colorScheme.surface else tint.copy(alpha = 0.10f)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(card)
                            .border(
                                0.85.dp,
                                if (n.read) MaterialTheme.colorScheme.outline.copy(alpha = 0.22f) else tint.copy(alpha = 0.38f),
                                RoundedCornerShape(20.dp)
                            )
                            .clickable { if (n.type.startsWith("moderation")) showQueue = true else n.videoId?.let(onOpenVideo) }
                            .padding(13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(52.dp)) {
                            Avatar(n.actorAvatar, n.actor, 46)
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(tint)
                                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(icon, null, tint = Color.White, modifier = Modifier.size(12.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                buildAnnotatedString {
                                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(if (n.type == "restricted") "إدارة موج البرق" else n.actor) }
                                    append("  "); append(msg)
                                },
                                color = Ink, fontFamily = Cairo, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 3
                            )
                            Text(n.at, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.5.sp, fontFamily = Tajawal)
                        }
                        if (!n.read) {
                            Spacer(Modifier.width(6.dp))
                            Box(Modifier.size(9.dp).clip(CircleShape).background(tint))
                        }
                    }
                }
                if (moreN && l != null) item(key = "more_notifs") {
                    LaunchedEffect(l.size) {
                        val r = Notifs.load(l.lastOrNull())
                        if (r == null) { moreN = false } else {
                            val seen = l.mapTo(HashSet()) { it.id }
                            list = l + r.filter { seen.add(it.id) }
                            moreN = r.size >= Notifs.PAGE
                        }
                    }
                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
                }
            }
        }
    }
}

@Composable
private fun NotificationEnableCard(onAllowClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val borderCol = if (Pal.isDark) Color(0x24FFFFFF) else Color(0x180F172A)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, borderCol, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.NotificationsActive, null, tint = primary, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("إشعارات الهاتف متوقفة", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
            Text("فعّلها لتصلك تنبيهات التفاعل والمقاطع الجديدة", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontFamily = Tajawal)
        }
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = onAllowClick,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            modifier = Modifier.height(40.dp).testTag("notifs_banner_allow_button")
        ) {
            Text("السماح", fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}
