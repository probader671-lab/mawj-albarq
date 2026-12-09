package com.mawjalbarq.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray

/** Unique immutable public IDs (server-generated, shown instead of an @handle). */
object Pids {
    val map = mutableStateMapOf<String, String>()
    private val asked = HashSet<String>()
    suspend fun ensure(userId: String) {
        if (userId.isBlank() || map.containsKey(userId) || !asked.add(userId)) return
        try {
            val (c, t) = api("GET", "/rest/v1/profiles?id=eq.$userId&select=public_id")
            if (c == 200) JSONArray(t).optJSONObject(0)?.optString("public_id")?.takeIf { it.isNotBlank() }?.let { map[userId] = it } else asked.remove(userId)
        } catch (_: Exception) { asked.remove(userId) }
    }
}

@Composable
fun pidOf(userId: String): String {
    LaunchedEffect(userId) { Pids.ensure(userId) }
    return Pids.map[userId] ?: if (userId == App.userId && App.publicId.isNotBlank()) App.publicId else ""
}

/** Accent picker. compact = one scrolling row of swatches; full = grid with names and a live preview. */
@Composable
fun AccentPicker(prefs: ThemePrefs, compact: Boolean, modifier: Modifier = Modifier) {
    @Composable fun Swatch(i: Int, a: Accent, size: Int) {
        val on = i == prefs.index
        val sc by animateFloatAsState(if (on) 1.12f else 1f, label = "sw")
        Box(Modifier.size((size + 8).dp).border(if (on) 2.dp else 0.dp, a.main, CircleShape), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(size.dp).scale(sc).clip(CircleShape)
                .background(Brush.linearGradient(listOf(a.main, a.second)))
                .border(if (on) 3.dp else 1.dp, if (on) Color.White else Color(0x55FFFFFF), CircleShape)
                .clickable { prefs.set(i) },
            contentAlignment = Alignment.Center
        ) { if (on) Icon(Icons.Filled.Check, a.name, tint = Color.Black, modifier = Modifier.size((size / 2).dp)) }
        }
    }
    if (compact) {
        LazyRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(Accents) { i, a -> Swatch(i, a, 26) }
        }
        return
    }
    val cur = Accents[prefs.index]
    Column(modifier.fillMaxWidth()) {
        Accents.chunked(4).forEachIndexed { r, row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEachIndexed { k, a ->
                    val i = r * 4 + k
                    Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Swatch(i, a, 48)
                        Spacer(Modifier.height(4.dp))
                        Text(a.name, color = if (i == prefs.index) Color.White else Color(0xFF8A8F9C), fontSize = 11.sp, maxLines = 1)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.width(72.dp)) }
            }
        }
        Spacer(Modifier.height(10.dp))
        // live preview of the chosen color
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color(0xFF141A24)).padding(14.dp)) {
            Text("معاينة اللون: " + cur.name, color = Ink, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(cur.main, cur.second))))
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("زر رئيسي", color = Color.Black, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(50)).background(cur.main).padding(horizontal = 16.dp, vertical = 8.dp))
                Text("زر ثانوي", color = cur.main, fontSize = 13.sp, modifier = Modifier.clip(RoundedCornerShape(50)).border(1.5.dp, cur.main, RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 7.dp))
                Icon(Icons.Filled.Favorite, null, tint = cur.second, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("اللون يُحفظ على هذا الجهاز فقط", color = Color(0xFF8A8F9C), fontSize = 11.sp)
    }
}

/** Settings sheet reached from the gear next to the account title. Holds the accent color. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(prefs: ThemePrefs, onClose: () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onClose, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .navigationBarsPadding()
        ) {
            Text("الإعدادات", color = Ink, fontSize = 20.sp, fontFamily = Cairo, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (prefs.dark) "الوضع الداكن" else "الوضع الفاتح", color = Ink, fontSize = 15.sp, fontFamily = Cairo, modifier = Modifier.weight(1f))
                DayNightToggle(dark = prefs.dark) { prefs.applyDark(!prefs.dark) }
            }
            Spacer(Modifier.height(16.dp))
            Text("لون التطبيق", color = Ink, fontSize = 15.sp, fontFamily = Cairo)
            Spacer(Modifier.height(8.dp))
            AccentPicker(prefs, compact = false)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("تبديل زر المقاطع والرئيسية", color = Ink, fontSize = 15.sp, fontFamily = Cairo)
                    Text("نقل زر المقاطع إلى أقصى اليمين مكان الرئيسية", color = Color(0xFF8A8F9C), fontSize = 12.sp, fontFamily = Tajawal)
                }
                androidx.compose.material3.Switch(
                    checked = NavPrefs.swapHomeClips,
                    onCheckedChange = { NavPrefs.setSwap(it) },
                    modifier = Modifier.testTag("settings_swap_tabs_switch")
                )
            }
            Spacer(Modifier.height(16.dp))
            val vctx = androidx.compose.ui.platform.LocalContext.current
            val vscope = rememberCoroutineScope()
            var askVcdn by remember { mutableStateOf(false) }
            fun switchVcdn(b: Boolean) {
                VcdnMode.set(b)
                vscope.launch {
                    VideoMetadataCache.clear(vctx.applicationContext)
                    Feed.videos.clear()
                    Feed.load()
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("وضع التجربة (vcdn)", color = Ink, fontSize = 15.sp, fontFamily = Cairo)
                    Text(if (VcdnMode.on) "مفعّل: يظهر ويُنشر فقط محتوى هذا الوضع" else "مغلق: التطبيق يعمل بشكل عادي", color = Color(0xFF8A8F9C), fontSize = 12.sp, fontFamily = Tajawal)
                }
                androidx.compose.material3.Switch(
                    checked = VcdnMode.on,
                    onCheckedChange = { if (it) askVcdn = true else switchVcdn(false) },
                    modifier = Modifier.testTag("settings_vcdn_switch")
                )
            }
            if (askVcdn) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { askVcdn = false },
                    title = { Text("تنبيه: وضع التجربة", fontFamily = Cairo, fontWeight = FontWeight.Bold) },
                    text = { Text("في هذا الوضع يعمل التطبيق على خوادم غير رسمية. قد تُحذف الفيديوهات في أي وقت ولا يوجد أي ضمان لبقائها. سيظهر لك فقط محتوى وضع التجربة، وما تنشره فيه يبقى فيه. يمكنك الخروج من الوضع في أي وقت من الإعدادات.", fontFamily = Tajawal) },
                    confirmButton = { androidx.compose.material3.TextButton(onClick = { askVcdn = false; switchVcdn(true) }) { Text("أفهم، ادخل", fontFamily = Cairo, fontWeight = FontWeight.Bold) } },
                    dismissButton = { androidx.compose.material3.TextButton(onClick = { askVcdn = false }) { Text("إلغاء", fontFamily = Cairo) } }
                )
            }
            Spacer(Modifier.height(14.dp))
            androidx.compose.material3.Button(
                onClick = { onClose(); OnboardingGuide.fullGuideOpen = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_complete_guide")
            ) {
                Text("نظام التعليم والإرشاد الشامل (21 قسماً)", fontFamily = Cairo, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.OutlinedButton(
                onClick = { onClose(); OnboardingGuide.replay() },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_replay_guide")
            ) {
                Text("جولة تعليم التطبيق المرئية", fontFamily = Cairo)
            }
            if (App.loggedIn) {
                Spacer(Modifier.height(10.dp))
                val dangerTint = if (Pal.isDark) Color(0xFFF87171) else Color(0xFFDC2626)
                androidx.compose.material3.OutlinedButton(
                    onClick = { onClose(); App.logout() },
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFEF4444).copy(alpha = 0.45f)),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                        containerColor = Color(0xFFEF4444).copy(alpha = if (Pal.isDark) 0.12f else 0.08f),
                        contentColor = dangerTint
                    ),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("settings_logout_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, null, tint = dangerTint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("تسجيل الخروج", fontFamily = Cairo, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(12.dp))
            val uctx = androidx.compose.ui.platform.LocalContext.current
            Text("سياسة الخصوصية", color = androidx.compose.material3.MaterialTheme.colorScheme.primary, fontSize = 15.sp, modifier = Modifier.clickable {
                uctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://probader671-lab.github.io/mawj-albarq/")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }.padding(vertical = 6.dp))
            Spacer(Modifier.height(10.dp))
            Text("رقم النسخة: ${BuildConfig.VERSION_CODE}", color = Color(0xFF8A8F9C), fontSize = 12.sp)
        }
    }
}

/** Animated sun/moon switch: the knob slides and turns between a moon (night, stars) and a sun (day, rays, clouds). */
@Composable
fun DayNightToggle(dark: Boolean, onToggle: () -> Unit) {
    val p by androidx.compose.animation.core.animateFloatAsState(if (dark) 0f else 1f, androidx.compose.animation.core.tween(650), label = "dn")
    androidx.compose.foundation.Canvas(Modifier.size(width = 84.dp, height = 42.dp).clip(RoundedCornerShape(50)).clickable(onClick = onToggle)) {
        val w = size.width; val h = size.height
        drawRoundRect(androidx.compose.ui.graphics.lerp(Color(0xFF1B2540), Color(0xFF7CC4FF), p), cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2, h / 2))
        // stars (night)
        val starA = (1f - p).coerceIn(0f, 1f)
        listOf(0.62f to 0.30f, 0.74f to 0.62f, 0.50f to 0.68f, 0.82f to 0.25f).forEach { (fx, fy) ->
            drawCircle(Color.White.copy(alpha = starA), radius = h * 0.04f, center = androidx.compose.ui.geometry.Offset(w * fx, h * fy))
        }
        // clouds (day)
        val cloudA = p.coerceIn(0f, 1f)
        drawCircle(Color.White.copy(alpha = cloudA * 0.9f), radius = h * 0.13f, center = androidx.compose.ui.geometry.Offset(w * 0.32f, h * 0.66f))
        drawCircle(Color.White.copy(alpha = cloudA * 0.9f), radius = h * 0.17f, center = androidx.compose.ui.geometry.Offset(w * 0.42f, h * 0.60f))
        drawCircle(Color.White.copy(alpha = cloudA * 0.9f), radius = h * 0.12f, center = androidx.compose.ui.geometry.Offset(w * 0.52f, h * 0.68f))
        // knob
        val r = h * 0.38f
        val cx = h / 2 + (w - h) * p
        val c = androidx.compose.ui.geometry.Offset(cx, h / 2)
        val knob = androidx.compose.ui.graphics.lerp(Color(0xFFE8EAF2), Color(0xFFFFC83D), p)
        rotate(degrees = p * 180f, pivot = c) {
            for (k in 0 until 8) {
                rotate(degrees = k * 45f, pivot = c) {
                    drawLine(Color(0xFFFFC83D).copy(alpha = cloudA), androidx.compose.ui.geometry.Offset(cx, h / 2 - r * 1.25f), androidx.compose.ui.geometry.Offset(cx, h / 2 - r * 1.55f), strokeWidth = h * 0.06f)
                }
            }
        }
        drawCircle(knob, radius = r, center = c)
        // moon craters
        drawCircle(Color(0xFFC9CDDA).copy(alpha = starA), radius = r * 0.22f, center = androidx.compose.ui.geometry.Offset(cx - r * 0.3f, h / 2 - r * 0.25f))
        drawCircle(Color(0xFFC9CDDA).copy(alpha = starA), radius = r * 0.15f, center = androidx.compose.ui.geometry.Offset(cx + r * 0.25f, h / 2 + r * 0.3f))
    }
}
