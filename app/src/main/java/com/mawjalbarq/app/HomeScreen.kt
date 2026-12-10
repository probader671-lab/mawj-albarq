package com.mawjalbarq.app

import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
private fun RoundBtn(
    icon: ImageVector,
    contentDesc: String,
    size: Int = 44,
    tint: Color = WatchTextMain,
    accentGlow: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier
            .sizeIn(minWidth = 44.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(size.dp)
                .clip(CircleShape)
                .background(accentGlow.copy(alpha = if (Pal.isDark) 0.16f else 0.12f))
                .border(1.dp, accentGlow.copy(alpha = 0.40f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDesc, tint = tint, modifier = Modifier.size((size * 0.50f).dp))
        }
    }
}

@Composable
private fun WatchFeedVideoCard(
    v: Video,
    ratio: Float,
    hero: Boolean,
    onOpen: () -> Unit,
    onCreator: () -> Unit,
    onNeedLogin: () -> Unit,
    onReport: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val saved = Feed.saved[v.id] == true
    val borderColor = if (hero) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else WatchCardBorder
    Column(
        modifier
            .clip(RoundedCornerShape(if (hero) 16.dp else 12.dp))
            .background(WatchCardBg)
            .border(if (hero) 1.25.dp else 0.75.dp, borderColor, RoundedCornerShape(if (hero) 16.dp else 12.dp))
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio)
                .background(Color.Black)
                .clickable(onClick = onOpen)
                .testTag("video_card_${v.id}")
        ) {
            if (v.portrait == (ratio < 1f)) {
                VideoThumb(v, Modifier.fillMaxSize(), ContentScale.Crop)
            } else {
                VideoThumb(v, Modifier.fillMaxSize().alpha(0.32f), ContentScale.Crop)
                VideoThumb(v, Modifier.fillMaxSize(), ContentScale.Fit)
            }
            if (hero) {
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.92f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Filled.AutoAwesome, null, tint = Color.Black, modifier = Modifier.size(12.dp))
                    Text("مميز • HD", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                }
            }
            if (v.duration > 0) {
                Text(
                    formatDuration(v.duration),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable(onClick = onOpen), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    v.title,
                    color = WatchTextMain,
                    fontFamily = Cairo,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (hero) 14.5.sp else 12.5.sp,
                    lineHeight = if (hero) 20.sp else 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.clickable(enabled = v.userId.isNotBlank(), onClick = onCreator)
                ) {
                    Text(
                        v.author,
                        color = WatchTextSec,
                        fontSize = 11.5.sp,
                        fontFamily = Cairo,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (v.verified) VerifiedBadge(12)
                    Text(
                        "• ${formatCount(v.views)} مشاهدة",
                        color = WatchTextSec,
                        fontSize = 11.sp,
                        fontFamily = Tajawal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch { Feed.toggleSave(v.id) }
                    },
                    modifier = Modifier.minimumInteractiveComponentSize().size(40.dp).testTag("home_save_${v.id}")
                ) {
                    Icon(
                        if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        "حفظ",
                        tint = if (saved) MaterialTheme.colorScheme.primary else WatchTextSec,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(
                    onClick = onReport,
                    modifier = Modifier.minimumInteractiveComponentSize().size(40.dp).testTag("home_report_${v.id}")
                ) {
                    Icon(
                        Icons.Outlined.Flag,
                        "إبلاغ",
                        tint = WatchTextSec,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

/** Home layout modes (2 modes): true = YouTube-style wide 1-col layout (wide videos only), false = 2-col grid (other/portrait videos). Toggled by tapping "موج البرق" or the app logo in the header. */
object HomePrefs {
    private var sp: android.content.SharedPreferences? = null
    var wideMode by androidx.compose.runtime.mutableStateOf(true)
        private set
    fun init(ctx: android.content.Context) {
        sp = ctx.applicationContext.getSharedPreferences("home", android.content.Context.MODE_PRIVATE)
        wideMode = sp?.getBoolean("wide_only_mode", true) ?: true
    }
    fun toggle() {
        wideMode = !wideMode
        sp?.edit()?.putBoolean("wide_only_mode", wideMode)?.apply()
    }
    fun modeLabel(): String = if (wideMode) "الوضع العريض (الفيديوهات العريضة)" else "عرض الفيديوهات الأخرى"
}

@Composable
private fun ColoredVideoDivider() {
    val colors = listOf(
        Color.Transparent,
        MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
        LampYellow.copy(alpha = 0.78f),
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.78f),
        Color.Transparent
    )
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 2.dp)
            .height(1.5.dp)
            .clip(CircleShape)
            .background(Brush.horizontalGradient(colors))
    )
}

@Composable
private fun CardRow(
    pair: List<Video>, cols: Int, open: (Video) -> Unit, onCreator: (Video) -> Unit, onNeedLogin: () -> Unit, onReport: (Video) -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = if (cols == 1) 12.dp else 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        pair.forEach { v ->
            WatchFeedVideoCard(v, if (cols == 1) 16f / 9f else 0.78f, false, { open(v) }, { onCreator(v) }, onNeedLogin, { onReport(v) }, Modifier.weight(1f))
        }
        repeat((cols - pair.size).coerceAtLeast(0)) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
fun HomeScreen(
    onOpen: () -> Unit,
    onNeedLogin: () -> Unit = {},
    onSuggestions: () -> Unit = {},
    onNotifs: () -> Unit = {},
    onGames: () -> Unit = {},
    onGoUpload: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var searching by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    var reportFor by remember { mutableStateOf<Video?>(null) }
    var creatorId by remember { mutableStateOf<String?>(null) }

    // Silent pull-to-refresh: dragging down past the top edge refreshes Home with no spinner
    // and no message. A second pull within 10 seconds is silently ignored.
    var pullAcc by remember { mutableStateOf(0f) }
    var lastPullRefresh by remember { mutableLongStateOf(0L) }
    val pullThreshold = with(LocalDensity.current) { 110.dp.toPx() }
    val pullHaptic = LocalHapticFeedback.current
    val conn = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -12f) Ui.barVisible = false else if (available.y > 12f) Ui.barVisible = true
                if (available.y < 0f) pullAcc = 0f
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f) {
                    pullAcc += available.y
                    if (pullAcc > pullThreshold) {
                        pullAcc = 0f
                        val now = System.currentTimeMillis()
                        if (now - lastPullRefresh >= 10_000L && !Feed.loading) {
                            lastPullRefresh = now
                            pullHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch { Feed.load() }
                        }
                    }
                }
                return Offset.Zero
            }
        }
    }

    // Default Home shows wide (landscape) videos in classic 1-col wide mode; switching mode reveals the other (portrait) videos in grid mode
    val wideMode = HomePrefs.wideMode
    val all = if (wideMode) Feed.videos.filter { !it.portrait } else Feed.videos.filter { it.portrait }
    // debounce: filter once typing pauses (400 ms) instead of on every keystroke
    var dq by remember { mutableStateOf("") }
    LaunchedEffect(q) { if (q.isBlank()) dq = "" else { kotlinx.coroutines.delay(400); dq = q } }
    val vids = if (dq.isBlank()) all else all.filter { it.title.contains(dq, true) || it.author.contains(dq, true) }

    var promptVid by remember { mutableStateOf<Video?>(null) }
    LaunchedEffect(vids.size, App.userId) { if (promptVid == null) promptVid = Reco.promptCandidate(all) }

    val lastVisible by remember {
        derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
    }
    val totalItems by remember {
        derivedStateOf { list.layoutInfo.totalItemsCount }
    }
    LaunchedEffect(lastVisible, totalItems, vids.size, Feed.loading, Feed.loadingMore, Feed.hasMore, q, wideMode) {
        if (q.isBlank() && !Feed.loading && !Feed.loadingMore && Feed.hasMore) {
            val remaining = (totalItems - 1 - lastVisible).coerceAtLeast(0)
            if (vids.size < 10 || remaining < 10) {
                Feed.loadMore(ensureWide = wideMode)
            }
        }
    }

    fun open(v: Video) {
        Feed.open(v, onOpen)
    }

    val primaryCol = MaterialTheme.colorScheme.primary
    val secondaryCol = MaterialTheme.colorScheme.secondary
    val bgBrush = remember(Pal.isDark, primaryCol, secondaryCol) {
        Brush.verticalGradient(
            listOf(
                WatchBg,
                if (Pal.isDark) Color(0xFF0E172E) else Color(0xFFDCE7FA)
            )
        )
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(bgBrush)
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryCol.copy(alpha = if (Pal.isDark) 0.16f else 0.10f), Color.Transparent),
                        center = Offset(size.width * 0.16f, size.height * 0.10f),
                        radius = size.maxDimension * 0.55f
                    ),
                    radius = size.maxDimension * 0.55f,
                    center = Offset(size.width * 0.16f, size.height * 0.10f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(secondaryCol.copy(alpha = if (Pal.isDark) 0.12f else 0.08f), Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.34f),
                        radius = size.maxDimension * 0.50f
                    ),
                    radius = size.maxDimension * 0.50f,
                    center = Offset(size.width * 0.88f, size.height * 0.34f)
                )
            },
        contentAlignment = Alignment.TopCenter
    ) {
        val cols = if (wideMode) 1 else if (maxWidth >= 600.dp) 3 else 2
        Column(Modifier.fillMaxSize().statusBarsPadding().widthIn(max = 920.dp)) {
            val haptic = LocalHapticFeedback.current
            val headerBg = if (Pal.isDark) Color(0xFF172544).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.94f)
            Column(Modifier.fillMaxWidth().background(headerBg)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                HomePrefs.toggle()
                            }
                            .padding(horizontal = 4.dp)
                            .testTag("home_mode_toggle"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image38()
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "موج البرق",
                            color = WatchTextMain,
                            fontFamily = Cairo,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(primaryCol.copy(alpha = 0.18f))
                                .border(0.8.dp, primaryCol.copy(alpha = 0.45f), RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                if (wideMode) "العريض" else "العمودي",
                                color = primaryCol,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = Cairo,
                                maxLines = 1
                            )
                        }
                    }
                    BadgedBox(badge = { if (Notifs.unread > 0) Badge { Text(Notifs.unread.toString()) } }) {
                        RoundBtn(Icons.Filled.Notifications, "الإشعارات", 36, secondaryCol, secondaryCol, onClick = onNotifs)
                    }
                    RoundBtn(Icons.Filled.Lightbulb, "الاقتراحات", 36, LampYellowInk, LampYellow, onClick = onSuggestions)
                    RoundBtn(
                        if (searching) Icons.Filled.Close else Icons.Filled.Search,
                        "بحث",
                        36,
                        primaryCol,
                        primaryCol
                    ) { searching = !searching; if (!searching) q = "" }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(1.8.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    primaryCol.copy(alpha = 0.65f),
                                    LampYellow.copy(alpha = 0.60f),
                                    secondaryCol.copy(alpha = 0.65f)
                                )
                            )
                        )
                )
            }

            AnimatedVisibility(searching) {
                val spinTransition = rememberInfiniteTransition(label = "searchBorderSpin")
                val spinAngle by spinTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
                    label = "angle"
                )
                val ringColors = remember {
                    listOf(
                        Color(0xFFFF7A1A),
                        Color(0xFF10B981),
                        Color(0xFF2EA8FF),
                        Color(0xFFFFD21F),
                        Color(0xFFFF5CA8),
                        Color(0xFFFF7A1A)
                    )
                }
                Box(
                    Modifier
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(999.dp))
                        .drawBehind {
                            val r = maxOf(size.width, size.height) * 1.4f
                            rotate(spinAngle) {
                                drawRect(
                                    brush = Brush.sweepGradient(ringColors, center = center),
                                    topLeft = Offset(center.x - r, center.y - r),
                                    size = Size(r * 2f, r * 2f)
                                )
                            }
                        }
                        .padding(2.5.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = WatchCardBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Search, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.weight(1f)) {
                                if (q.isEmpty()) Text("ابحث عن فيديوهات أو صناع محتوى...", color = WatchTextSec, fontSize = 14.sp)
                                BasicTextField(
                                    q,
                                    { q = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = WatchTextMain, fontSize = 14.sp),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth().testTag("home_search_input")
                                )
                            }
                            if (q.isNotEmpty()) {
                                Icon(Icons.Filled.Close, "مسح البحث", tint = WatchTextMain, modifier = Modifier.size(18.dp).clickable { q = "" })
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(Feed.isOffline) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(WatchCardBg)
                        .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("home_offline_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.CloudOff, "وضع عدم الاتصال", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                    Text(
                        "أنت غير متصل • يتم عرض البيانات المحفوظة محلياً",
                        color = WatchTextMain,
                        fontSize = 12.sp,
                        fontFamily = Cairo,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "تحديث",
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = Cairo,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(WatchPillBg)
                            .clickable(enabled = !Feed.loading) { scope.launch { Feed.load() } }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            LazyColumn(
                Modifier.fillMaxSize().navigationBarsPadding().nestedScroll(conn),
                state = list,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(top = 12.dp, bottom = 92.dp)
            ) {
                if (q.isBlank()) {
                    item(key = "home_stories_card") {
                        val cardShape = RoundedCornerShape(20.dp)
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .clip(cardShape)
                                .background(WatchCardBg)
                                .border(
                                    1.dp,
                                    Brush.linearGradient(
                                        listOf(primaryCol.copy(alpha = 0.36f), secondaryCol.copy(alpha = 0.28f))
                                    ),
                                    cardShape
                                )
                                .padding(vertical = 12.dp)
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(
                                        Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Brush.linearGradient(listOf(primaryCol, secondaryCol)))
                                    )
                                    Text("القصص اليومية", color = WatchTextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                                }
                                Text("٢٤ ساعة", color = secondaryCol, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, fontFamily = Cairo)
                            }
                            StoriesStrip(onNeedLogin = onNeedLogin, tallCards = false)
                        }
                    }
                }
                when {
                    vids.isEmpty() && Feed.loading -> {
                        item(key = "sk0") { HomeVideoSkeletonCard(0.78f) }
                        item(key = "sk1") { HomeVideoSkeletonCard(0.78f) }
                    }
                    vids.isEmpty() -> item(key = "home_empty_card") {
                        val cardShape = RoundedCornerShape(24.dp)
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .clip(cardShape)
                                .background(WatchCardBg)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            primaryCol.copy(alpha = if (Pal.isDark) 0.14f else 0.08f),
                                            Color.Transparent,
                                            secondaryCol.copy(alpha = if (Pal.isDark) 0.12f else 0.07f)
                                        )
                                    )
                                )
                                .border(
                                    1.dp,
                                    Brush.linearGradient(
                                        listOf(primaryCol.copy(alpha = 0.42f), secondaryCol.copy(alpha = 0.36f))
                                    ),
                                    cardShape
                                )
                                .padding(horizontal = 24.dp, vertical = 32.dp)
                        ) {
                            Column(
                                Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Box(
                                    Modifier
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.linearGradient(listOf(primaryCol, secondaryCol))
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        when {
                                            Feed.error -> Icons.Filled.WifiOff
                                            q.isNotBlank() -> Icons.Filled.SearchOff
                                            else -> Icons.Filled.VideoLibrary
                                        },
                                        null,
                                        tint = Color.White,
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                                Text(
                                    when {
                                        Feed.error -> "تعذر تحميل الفيديوهات"
                                        q.isNotBlank() -> "لا توجد نتائج مطابقة لبحثك"
                                        Feed.videos.isEmpty() -> "ابدأ بأول فيديو على موج البرق"
                                        wideMode -> "لا توجد فيديوهات عريضة حالياً"
                                        else -> "لا توجد فيديوهات عمودية حالياً"
                                    },
                                    color = WatchTextMain,
                                    fontFamily = Cairo,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    when {
                                        Feed.error -> "تحقق من اتصالك بالإنترنت ثم حاول التحديث مجدداً"
                                        q.isNotBlank() -> "جرّب كلمات بحث أخرى أو تصفح كل الفيديوهات"
                                        Feed.videos.isEmpty() -> "ارفع فيديو الآن ليظهر هنا ويستمتع به الجميع على المنصة"
                                        else -> "يمكنك رفع فيديو جديد أو التبديل إلى الوضع الآخر"
                                    },
                                    color = WatchTextSec,
                                    fontFamily = Tajawal,
                                    fontSize = 13.5.sp,
                                    lineHeight = 20.sp,
                                    textAlign = TextAlign.Center
                                )
                                if (Feed.error) {
                                    Button(
                                        onClick = { scope.launch { Feed.load() } },
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("إعادة المحاولة", fontFamily = Cairo, fontWeight = FontWeight.Bold)
                                    }
                                } else if (q.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = { q = "" },
                                        shape = RoundedCornerShape(50),
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("مسح البحث", fontFamily = Cairo, fontWeight = FontWeight.SemiBold)
                                    }
                                } else {
                                    Box(
                                        Modifier
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(Brush.horizontalGradient(listOf(primaryCol, secondaryCol)))
                                            .clickable { onGoUpload() }
                                            .padding(horizontal = 24.dp, vertical = 12.dp)
                                            .testTag("home_empty_upload_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(Icons.Filled.ArrowUpward, null, tint = Color.White, modifier = Modifier.size(19.dp))
                                            Text("ارفع أول فيديو", color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                        }
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        OutlinedButton(
                                            onClick = { scope.launch { Feed.load() } },
                                            shape = RoundedCornerShape(50),
                                            border = BorderStroke(1.dp, WatchCardBorder),
                                            modifier = Modifier.heightIn(min = 48.dp)
                                        ) {
                                            Icon(Icons.Filled.Refresh, null, tint = WatchTextMain, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("تحديث", color = WatchTextMain, fontFamily = Cairo, fontSize = 13.sp)
                                        }
                                        if (Feed.videos.isNotEmpty()) {
                                            OutlinedButton(
                                                onClick = { HomePrefs.toggle() },
                                                shape = RoundedCornerShape(50),
                                                border = BorderStroke(1.dp, primaryCol.copy(alpha = 0.5f)),
                                                modifier = Modifier.heightIn(min = 48.dp)
                                            ) {
                                                Text(
                                                    if (wideMode) "الفيديوهات الأخرى" else "الفيديوهات العريضة",
                                                    color = primaryCol,
                                                    fontFamily = Cairo,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val hasHero = false
                        if (hasHero) {
                            val heroVid = vids.first()
                            item(key = "hero_${heroVid.id}") {
                                WatchFeedVideoCard(
                                    v = heroVid,
                                    ratio = 2.0f,
                                    hero = true,
                                    onOpen = { open(heroVid) },
                                    onCreator = { if (heroVid.userId.isNotBlank()) creatorId = heroVid.userId },
                                    onNeedLogin = onNeedLogin,
                                    onReport = { reportFor = heroVid },
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                                )
                            }
                        }
                        val restAfterHero = if (hasHero) vids.drop(1) else vids
                        val featuredCount = if (q.isBlank()) minOf(4, restAfterHero.size) else restAfterHero.size
                        val topRows = restAfterHero.take(featuredCount).chunked(cols)
                        itemsIndexed(topRows, key = { _, pr -> "top_${pr.first().id}" }) { rowIdx, pr ->
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                CardRow(pr, cols, { open(it) }, { if (it.userId.isNotBlank()) creatorId = it.userId }, onNeedLogin, { reportFor = it })
                                if (rowIdx < topRows.lastIndex || (q.isBlank() && vids.size > 5)) ColoredVideoDivider()
                            }
                        }
                    }
                }

                if (q.isBlank() && vids.size > 5) {
                    val afterFive = vids.drop(5)
                    promptVid?.let { pv -> item(key = "reco_prompt") { InterestCard(pv) { yes -> Reco.answerPrompt(pv, yes); promptVid = null } } }
                    val feedRows = afterFive.chunked(cols)
                    itemsIndexed(feedRows, key = { _, pr -> "feed_${pr.first().id}" }) { rowIdx, pr ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CardRow(pr, cols, { open(it) }, { if (it.userId.isNotBlank()) creatorId = it.userId }, onNeedLogin, { reportFor = it })
                            if (rowIdx < feedRows.lastIndex) ColoredVideoDivider()
                        }
                    }
                }

                if (Feed.loadingMore) {
                    item(key = "home_loading_more") {
                        HomeVideoSkeletonCard(0.78f)
                    }
                }
            }
        }
    }
    reportFor?.let { v -> ReportSheet("video", v.id) { reportFor = null } }
    creatorId?.let { cid ->
        CreatorSheet(
            id = cid,
            onPlay = { vid ->
                creatorId = null
                Feed.videos.firstOrNull { it.id == vid }?.let { open(it) }
            },
            onClose = { creatorId = null }
        )
    }
}

@Composable
private fun Image38() {
    androidx.compose.foundation.Image(painterResource(R.drawable.logo_mark), "شعار موج البرق", Modifier.size(30.dp).clip(CircleShape))
}
