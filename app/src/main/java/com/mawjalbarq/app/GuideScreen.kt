package com.mawjalbarq.app

import android.content.Context
import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object GuideProgress {
    private var sp: SharedPreferences? = null
    val completed = mutableStateMapOf<String, Boolean>()

    fun init(ctx: Context) {
        sp = ctx.applicationContext.getSharedPreferences("guide_progress", Context.MODE_PRIVATE)
        completed.clear()
        sp?.getStringSet("done_ids", emptySet())?.forEach { completed[it] = true }
    }

    fun isDone(id: String): Boolean = completed[id] == true

    fun toggle(id: String) {
        if (completed[id] == true) completed.remove(id) else completed[id] = true
        sp?.edit()?.putStringSet("done_ids", completed.keys.toSet())?.apply()
    }

    fun markDone(id: String) {
        if (completed[id] != true) {
            completed[id] = true
            sp?.edit()?.putStringSet("done_ids", completed.keys.toSet())?.apply()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompleteGuideScreen(
    onBack: () -> Unit,
    onJump: (GuideJumpTarget) -> Unit
) {
    BackHandler { onBack() }

    val allSections = GuideCatalog.sections
    val totalLessons = remember(allSections) { allSections.sumOf { it.lessons.size } }
    val doneCount = allSections.sumOf { s -> s.lessons.count { GuideProgress.isDone(it.id) } }
    val progressFrac = if (totalLessons > 0) (doneCount.toFloat() / totalLessons).coerceIn(0f, 1f) else 0f

    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(GuideCategory.ALL) }
    var expandedId by remember { mutableStateOf<String?>(allSections.firstOrNull()?.id) }
    var activeLesson by remember { mutableStateOf<Pair<GuideSection, GuideLesson>?>(null) }

    val filtered = remember(query, category, allSections) {
        val q = query.trim()
        allSections.mapNotNull { sec ->
            if (category != GuideCategory.ALL && sec.category != category) return@mapNotNull null
            if (q.isBlank()) sec
            else {
                val secMatch = sec.title.contains(q, true) || sec.subtitle.contains(q, true)
                val matchingLessons = sec.lessons.filter { l ->
                    l.title.contains(q, true) ||
                        l.location.contains(q, true) ||
                        l.purpose.contains(q, true) ||
                        l.optionsAndStates.contains(q, true) ||
                        (l.errorHandling?.contains(q, true) == true) ||
                        l.howTo.any { it.contains(q, true) }
                }
                when {
                    secMatch -> sec
                    matchingLessons.isNotEmpty() -> sec.copy(lessons = matchingLessons)
                    else -> null
                }
            }
        }
    }

    val isDark = Pal.isDark
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val surf = MaterialTheme.colorScheme.surface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val cardBorder = MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.28f else 0.18f)

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("complete_guide_screen")
    ) {
        Column(Modifier.fillMaxSize().widthIn(max = 900.dp).align(Alignment.TopCenter)) {
            // Top bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack, modifier = Modifier.minimumInteractiveComponentSize().testTag("guide_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Ink)
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        "نظام التعليم والإرشاد الشامل",
                        color = Ink,
                        fontFamily = Cairo,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${allSections.size} قسماً • $totalLessons درساً تفاعلياً",
                        color = muted,
                        fontFamily = Tajawal,
                        fontSize = 12.sp
                    )
                }
                Text(
                    "$doneCount/$totalLessons",
                    color = primary,
                    fontFamily = Cairo,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(primary.copy(alpha = 0.14f))
                        .border(1.dp, primary.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Hero Welcome & Mastery Card
                item(key = "hero") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = surf,
                        border = BorderStroke(1.dp, primary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            Modifier
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            primary.copy(alpha = if (isDark) 0.14f else 0.08f),
                                            secondary.copy(alpha = if (isDark) 0.08f else 0.05f),
                                            Color.Transparent
                                        )
                                    )
                                )
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.logo_mark),
                                    contentDescription = "موج البرق",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, primary.copy(alpha = 0.7f), CircleShape)
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "مرحباً بك في أكاديمية موج البرق",
                                        color = Ink,
                                        fontFamily = Cairo,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp
                                    )
                                    Text(
                                        "دليلك الكامل لإتقان كل شاشة، زر، قائمة مخفية، وضع عرض، وحلول الأخطاء.",
                                        color = muted,
                                        fontFamily = Tajawal,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("مستوى الإتقان", color = Ink, fontFamily = Cairo, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                    Text("${(progressFrac * 100).toInt()}%", color = primary, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                }
                                LinearProgressIndicator(
                                    progress = { progressFrac },
                                    modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                                    color = primary,
                                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)
                                )
                            }

                            Button(
                                onClick = {
                                    onBack()
                                    onJump(GuideJumpTarget.START_VISUAL_TOUR)
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("guide_start_visual_tour")
                            ) {
                                Icon(Icons.Filled.PlayCircle, null, modifier = Modifier.size(19.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("ابدأ الجولة التفاعلية المرئية الآن", fontFamily = Cairo, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // Search bar
                item(key = "search") {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        leadingIcon = { Icon(Icons.Filled.Search, null, tint = primary) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Filled.Close, "مسح البحث", tint = muted)
                                }
                            }
                        },
                        placeholder = { Text("ابحث عن أي زر، شاشة، خيار مخفي، أو رسالة خطأ...", fontFamily = Tajawal, fontSize = 13.sp) },
                        modifier = Modifier.fillMaxWidth().testTag("guide_search_input")
                    )
                }

                // Category chips
                item(key = "categories") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(GuideCategory.entries, key = { it.name }) { cat ->
                            FilterChip(
                                selected = category == cat,
                                onClick = { category = cat },
                                label = { Text(cat.label, fontFamily = Cairo, fontSize = 12.5.sp) },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.testTag("guide_cat_${cat.name}")
                            )
                        }
                    }
                }

                if (filtered.isEmpty()) {
                    item(key = "empty") {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 36.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.SearchOff, null, tint = muted, modifier = Modifier.size(40.dp))
                            Text("لا توجد دروس مطابقة لبحثك", color = Ink, fontFamily = Cairo, fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { query = ""; category = GuideCategory.ALL }) {
                                Text("عرض جميع الأقسام الـ 21", fontFamily = Cairo)
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { sec ->
                        val isExp = expandedId == sec.id || query.isNotBlank()
                        val secDone = sec.lessons.count { GuideProgress.isDone(it.id) }
                        val allDone = secDone == sec.lessons.size && sec.lessons.isNotEmpty()
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = surf,
                            border = BorderStroke(
                                if (isExp) 1.2.dp else 0.85.dp,
                                if (isExp) sec.accent.copy(alpha = 0.55f) else cardBorder
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("guide_section_${sec.number}")
                        ) {
                            Column(Modifier.fillMaxWidth()) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { expandedId = if (expandedId == sec.id) null else sec.id }
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(sec.accent.copy(alpha = 0.16f))
                                            .border(1.dp, sec.accent.copy(alpha = 0.40f), RoundedCornerShape(13.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            sec.icon,
                                            contentDescription = null,
                                            tint = if (sec.accent == LampYellow && !isDark) LampYellowInk else sec.accent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                "القسم ${sec.number}",
                                                color = if (sec.accent == LampYellow && !isDark) LampYellowInk else sec.accent,
                                                fontFamily = Cairo,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp
                                            )
                                            if (allDone) {
                                                Icon(Icons.Filled.CheckCircle, "مكتمل", tint = Color(0xFF10B981), modifier = Modifier.size(14.dp))
                                            } else {
                                                Text(
                                                    "$secDone/${sec.lessons.size}",
                                                    color = muted,
                                                    fontFamily = Tajawal,
                                                    fontSize = 11.sp
                                                )
                                            }
                                        }
                                        Text(
                                            sec.title,
                                            color = Ink,
                                            fontFamily = Cairo,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp
                                        )
                                        Text(
                                            sec.subtitle,
                                            color = muted,
                                            fontFamily = Tajawal,
                                            fontSize = 12.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        if (isExp) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                        contentDescription = null,
                                        tint = muted
                                    )
                                }

                                AnimatedVisibility(visible = isExp) {
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        HorizontalDivider(color = cardBorder)
                                        sec.lessons.forEach { lesson ->
                                            val done = GuideProgress.isDone(lesson.id)
                                            Row(
                                                Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(
                                                        if (isDark) Color(0xFF141C28) else Color(0xFFF3F6FB)
                                                    )
                                                    .border(
                                                        0.85.dp,
                                                        if (done) Color(0xFF10B981).copy(alpha = 0.45f) else cardBorder,
                                                        RoundedCornerShape(14.dp)
                                                    )
                                                    .clickable {
                                                        GuideProgress.markDone(lesson.id)
                                                        activeLesson = sec to lesson
                                                    }
                                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                                    .testTag("guide_lesson_${lesson.id}"),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    if (done) Icons.Filled.CheckCircle else Icons.Filled.MenuBook,
                                                    contentDescription = null,
                                                    tint = if (done) Color(0xFF10B981) else sec.accent,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        lesson.title,
                                                        color = Ink,
                                                        fontFamily = Cairo,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 13.sp
                                                    )
                                                    Text(
                                                        lesson.location,
                                                        color = muted,
                                                        fontFamily = Tajawal,
                                                        fontSize = 11.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Icon(Icons.Filled.ChevronLeft, null, tint = muted, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    activeLesson?.let { (sec, lesson) ->
        GuideLessonDetailSheet(
            section = sec,
            lesson = lesson,
            onDismiss = { activeLesson = null },
            onJump = { target ->
                activeLesson = null
                onBack()
                onJump(target)
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuideLessonDetailSheet(
    section: GuideSection,
    lesson: GuideLesson,
    onDismiss: () -> Unit,
    onJump: (GuideJumpTarget) -> Unit
) {
    val isDark = Pal.isDark
    val done = GuideProgress.isDone(lesson.id)
    val accentInk = if (section.accent == LampYellow && !isDark) LampYellowInk else section.accent

    ModalBottomSheet(
        sheetState = fullSheet(),
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 28.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "القسم ${section.number} • ${section.title}",
                    color = accentInk,
                    fontFamily = Cairo,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(Icons.Filled.Close, "إغلاق", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Text(
                lesson.title,
                color = Ink,
                fontFamily = Cairo,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                lineHeight = 25.sp
            )

            LessonInfoBlock(icon = Icons.Filled.Place, label = "الموقع داخل التطبيق", text = lesson.location, accent = accentInk)
            LessonInfoBlock(icon = Icons.Filled.Info, label = "الوظيفة", text = lesson.purpose, accent = accentInk)

            // Step-by-step usage
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isDark) Color(0xFF141C28) else Color(0xFFF3F6FB),
                border = BorderStroke(0.85.dp, accentInk.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.FormatListNumbered, null, tint = accentInk, modifier = Modifier.size(17.dp))
                        Text("طريقة الاستخدام خطوة بخطوة", color = Ink, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    lesson.howTo.forEachIndexed { i, step ->
                        Text(
                            "${i + 1}. $step",
                            color = Ink,
                            fontFamily = Tajawal,
                            fontSize = 13.sp,
                            lineHeight = 20.sp
                        )
                    }
                }
            }

            LessonInfoBlock(icon = Icons.Filled.Bolt, label = "نتيجة الضغط / الإجراء", text = lesson.result, accent = Color(0xFF10B981))
            lesson.defaultValue?.let {
                LessonInfoBlock(icon = Icons.Filled.Tune, label = "القيمة الافتراضية", text = it, accent = accentInk)
            }
            LessonInfoBlock(icon = Icons.Filled.SettingsSuggest, label = "الخيارات والحالات والعودة", text = lesson.optionsAndStates, accent = accentInk)
            lesson.errorHandling?.let {
                LessonInfoBlock(icon = Icons.Filled.WarningAmber, label = "الحالات الاستثنائية وحل الأخطاء", text = it, accent = Color(0xFFFF4D5E))
            }
            LessonInfoBlock(icon = Icons.Filled.Hub, label = "علاقته بباقي أجزاء التطبيق", text = lesson.relation, accent = accentInk)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { GuideProgress.toggle(lesson.id) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("guide_lesson_done_toggle")
                ) {
                    Icon(
                        if (done) Icons.Filled.CheckCircle else Icons.Filled.CheckCircleOutline,
                        null,
                        tint = if (done) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (done) "مكتمل ✓" else "تحديد كمكتمل", fontFamily = Cairo, fontSize = 13.sp)
                }

                val jt = lesson.jumpTarget ?: section.jumpTarget
                if (jt != null) {
                    Button(
                        onClick = { onJump(jt) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("guide_lesson_jump")
                    ) {
                        Icon(Icons.Filled.OpenInNew, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(lesson.jumpLabel ?: "جرّبها الآن", fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun LessonInfoBlock(icon: ImageVector, label: String, text: String, accent: Color) {
    val isDark = Pal.isDark
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isDark) Color(0xFF141C28) else Color(0xFFF6F8FC))
            .border(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.20f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(icon, null, tint = accent, modifier = Modifier.size(18.dp).padding(top = 2.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = accent, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Text(text, color = Ink, fontFamily = Tajawal, fontSize = 13.sp, lineHeight = 20.sp)
        }
    }
}
