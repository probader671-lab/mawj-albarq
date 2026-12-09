package com.mawjalbarq.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class GuidePointerTarget {
    BOTTOM_TAB_0,
    BOTTOM_TAB_1,
    BOTTOM_TAB_2,
    BOTTOM_TAB_3,
    BOTTOM_TAB_4,
    TOP_HOME_MODE,
    TOP_LAMP
}

data class OnboardingStage(
    val id: String,
    val title: String,
    val body: String,
    val icon: ImageVector,
    val accent: Color,
    val tabIndex: Int,
    val pointer: GuidePointerTarget,
    val hints: List<String>,
    val actionLabel: String? = null
)

object OnboardingGuide {
    private var sp: SharedPreferences? = null
    var active by mutableStateOf(false)
    var step by mutableIntStateOf(0)
    var fullGuideOpen by mutableStateOf(false)

    fun init(ctx: Context) {
        sp = ctx.applicationContext.getSharedPreferences("onboarding", Context.MODE_PRIVATE)
        val seen = sp?.getBoolean("completed_v1", false) ?: false
        if (!seen) {
            step = 0
            active = true
        }
    }

    fun replay() {
        step = 0
        active = true
    }

    fun skipStage(total: Int) {
        if (step < total - 1) step++ else dismiss()
    }

    fun nextStage(total: Int) {
        if (step < total - 1) step++ else dismiss()
    }

    fun prevStage() {
        if (step > 0) step--
    }

    fun dismiss() {
        active = false
        sp?.edit()?.putBoolean("completed_v1", true)?.apply()
    }
}

@Composable
fun OnboardingOverlay(
    onSelectTab: (Int) -> Unit,
    onOpenSuggestions: () -> Unit,
    onToggleHomeVideoMode: () -> Unit
) {
    if (!OnboardingGuide.active) return

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val stages = remember(primary, secondary) {
        listOf(
            OnboardingStage(
                id = "clips",
                title = "كليبس: المشاهدة والتفاعل السريع",
                body = "اسحب للأعلى والأسفل للتنقل بين المقاطع، واضغط مرتين للإعجاب، أو استخدم الأزرار الجانبية للتعليق والحفظ والمشاركة وتبديل شكل العرض من شعار التطبيق.",
                icon = Icons.Filled.PlayCircle,
                accent = primary,
                tabIndex = 1,
                pointer = GuidePointerTarget.BOTTOM_TAB_1,
                hints = listOf("سحب رأسي", "ضغطة مزدوجة للإعجاب", "حفظ ومشاركة"),
                actionLabel = null
            ),
            OnboardingStage(
                id = "home_mode",
                title = "المقاطع الطويلة وتبديل الوضع",
                body = "تعرض الصفحة الرئيسية الفيديوهات العريضة فقط بالوضع العريض افتراضياً. اضغط على صورة التطبيق أو كلمة (موج البرق) في الأعلى للتبديل بين الوضع العريض للفيديوهات العريضة وعرض الفيديوهات الأخرى، ومن الإعدادات في حسابي يمكنك تغيير المظهر الليلي والنهاري.",
                icon = Icons.Filled.StayCurrentLandscape,
                accent = secondary,
                tabIndex = 0,
                pointer = GuidePointerTarget.TOP_HOME_MODE,
                hints = listOf("الوضع العريض", "الفيديوهات الأخرى", "تبديل من موج البرق"),
                actionLabel = "تبديل الوضع الآن"
            ),
            OnboardingStage(
                id = "account",
                title = "إنشاء حساب وتسجيل الدخول",
                body = "افتح تبويب (حسابي) بالأسفل لإنشاء حساب جديد أو تسجيل الدخول، حتى تتمكن من نشر المقاطع والمنشورات والتعليق ومتابعة المبدعين.",
                icon = Icons.Filled.PersonAdd,
                accent = primary,
                tabIndex = 4,
                pointer = GuidePointerTarget.BOTTOM_TAB_4,
                hints = listOf("تسجيل سريع", "متابعة المبدعين", "مزامنة المحفوظات"),
                actionLabel = "الانتقال إلى حسابي"
            ),
            OnboardingStage(
                id = "profile_edit",
                title = "تغيير الاسم والبانر الشخصي",
                body = "من صفحة (حسابي) اضغط زر (تعديل الملف) لتغيير اسمك والنبذة الشخصية والصورة، واختيار بانر متحرك أو رفع صورة بانر مخصصة لحسابك.",
                icon = Icons.Filled.Edit,
                accent = Color(0xFFA066FF),
                tabIndex = 4,
                pointer = GuidePointerTarget.BOTTOM_TAB_4,
                hints = listOf("تعديل الاسم", "بانرات متحركة", "صورة شخصية"),
                actionLabel = null
            ),
            OnboardingStage(
                id = "suggestions",
                title = "كتابة الاقتراحات (المصباح الأصفر)",
                body = "اضغط على أيقونة المصباح الأصفر في الأعلى أو زر (لوحة الاقتراحات) في حسابك لكتابة فكرتك والضغط على نشر الاقتراح لتظهر لك عبارة (تم النشر).",
                icon = Icons.Filled.Lightbulb,
                accent = LampYellow,
                tabIndex = 0,
                pointer = GuidePointerTarget.TOP_LAMP,
                hints = listOf("المصباح الأصفر", "اكتب فكرتك", "تم النشر"),
                actionLabel = "فتح لوحة الاقتراحات"
            ),
            OnboardingStage(
                id = "publish",
                title = "النشر ورفع المقاطع والمنشورات",
                body = "اضغط على علامة (+) بالأسفل لرفع كليبس أو مقطع طويل مع تجهيز وعنوان ذكي تلقائي، كما يمكنك نشر التدوينات والصور والقصص من تبويب (المنشورات).",
                icon = Icons.Filled.CloudUpload,
                accent = Color(0xFF10B981),
                tabIndex = 2,
                pointer = GuidePointerTarget.BOTTOM_TAB_2,
                hints = listOf("زر (+) للنشر", "مقاطع طويلة وكليبس", "منشورات وقصص"),
                actionLabel = "فتح استوديو النشر"
            ),
            OnboardingStage(
                id = "interact",
                title = "التفاعل والمجتمع والمحفوظات",
                body = "تفاعل مع الفيديوهات والمنشورات بالإعجاب والتعليق (مع الحمامة والطائرة النفاثة!) والمشاركة في الكليبس والمقاطع الطويلة، واحفظ المفضلة في قسم (المحفوظات) في أي وقت.",
                icon = Icons.Filled.Favorite,
                accent = Color(0xFFFF3B5C),
                tabIndex = 3,
                pointer = GuidePointerTarget.BOTTOM_TAB_3,
                hints = listOf("إعجاب وتعليق", "تبويب المنشورات", "المحفوظات"),
                actionLabel = null
            ),
            OnboardingStage(
                id = "modes_hidden",
                title = "الإعدادات والبحث والخيارات المخفية",
                body = "اسحب الحافة اليمنى لضبط الصوت، واضغط مطولاً لتكبير البانر أو تسريع المقطع، واستكشف أنماط العرض الـ4 في المقاطع والإعدادات من الترس في حسابي.",
                icon = Icons.Filled.AutoAwesome,
                accent = Color(0xFF06D4D4),
                tabIndex = 4,
                pointer = GuidePointerTarget.BOTTOM_TAB_4,
                hints = listOf("خيارات مخفية", "الوضع الداكن/الفاتح", "21 قسماً تعليمياً"),
                actionLabel = "فتح الدليل الشامل (21 قسماً)"
            )
        )
    }

    val idx = OnboardingGuide.step.coerceIn(0, stages.lastIndex)
    val cur = stages[idx]

    LaunchedEffect(idx) {
        Ui.barVisible = true
        Ui.deep = false
        onSelectTab(cur.tabIndex)
    }

    val tr = rememberInfiniteTransition(label = "guideBounce")
    val bounce by tr.animateFloat(
        initialValue = 0f,
        targetValue = 8f,
        animationSpec = infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bounce"
    )
    val pulse by tr.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )

    val isDark = Pal.isDark
    val cardBg = if (isDark) Color(0xF5111723) else Color(0xFAFFFFFF)
    val cardBorder = cur.accent.copy(alpha = if (isDark) 0.55f else 0.45f)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x9E04070D))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { /* absorb backdrop taps */ }
            .testTag("onboarding_overlay")
    ) {
        // Top directional pointers (for Home logo/title mode toggle & Yellow Lightbulb)
        if (cur.pointer == GuidePointerTarget.TOP_HOME_MODE) {
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 18.dp, top = 50.dp)
                    .offset(y = (-bounce).dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(cur.accent.copy(alpha = 0.25f))
                        .border(2.dp, cur.accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "اضغط الشعار أو موج البرق",
                    color = Color.White,
                    fontFamily = Cairo,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xCC0D131E))
                        .border(1.dp, cur.accent.copy(alpha = 0.6f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        } else if (cur.pointer == GuidePointerTarget.TOP_LAMP) {
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(end = 44.dp, top = 50.dp)
                    .offset(y = (-bounce).dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(cur.accent.copy(alpha = 0.25f))
                        .border(2.dp, cur.accent, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.ArrowUpward, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "المصباح الأصفر هنا",
                    color = Color.White,
                    fontFamily = Cairo,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xCC0D131E))
                        .border(1.dp, cur.accent.copy(alpha = 0.6f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }

        // Center interactive walkthrough card
        Box(
            Modifier
                .align(Alignment.Center)
                .padding(horizontal = 18.dp)
                .widthIn(max = 440.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = cardBg,
                border = androidx.compose.foundation.BorderStroke(1.25.dp, cardBorder),
                shadowElevation = 16.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header: stage counter + Skip All
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "المرحلة ${idx + 1} من ${stages.size}",
                            color = cur.accent,
                            fontFamily = Cairo,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(cur.accent.copy(alpha = 0.14f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = {
                                OnboardingGuide.dismiss()
                                OnboardingGuide.fullGuideOpen = true
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 40.dp).testTag("onboarding_open_full_guide")
                        ) {
                            Text(
                                "الدليل الشامل",
                                color = cur.accent,
                                fontFamily = Cairo,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                        TextButton(
                            onClick = { OnboardingGuide.dismiss() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 40.dp).testTag("onboarding_skip_all")
                        ) {
                            Text(
                                "تخطي الكل",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = Cairo,
                                fontSize = 12.sp
                            )
                        }
                    }

                    // Clickable interactive stage pills
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        stages.forEachIndexed { i, st ->
                            val selected = i == idx
                            val passed = i < idx
                            Box(
                                Modifier
                                    .weight(if (selected) 2.2f else 1f)
                                    .height(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            selected -> cur.accent
                                            passed -> cur.accent.copy(alpha = 0.45f)
                                            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)
                                        }
                                    )
                                    .clickable { OnboardingGuide.step = i }
                            )
                        }
                    }

                    AnimatedContent(
                        targetState = cur,
                        transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                        label = "guideStage"
                    ) { stage ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(
                                                    stage.accent.copy(alpha = 0.25f),
                                                    stage.accent.copy(alpha = 0.08f)
                                                )
                                            )
                                        )
                                        .border(1.dp, stage.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        stage.icon,
                                        contentDescription = null,
                                        tint = if (stage.accent == LampYellow && !isDark) LampYellowInk else stage.accent,
                                        modifier = Modifier.size(25.dp)
                                    )
                                }
                                Text(
                                    stage.title,
                                    color = Ink,
                                    fontFamily = Cairo,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.5.sp,
                                    lineHeight = 22.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            Text(
                                stage.body,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = Tajawal,
                                fontSize = 13.5.sp,
                                lineHeight = 21.sp
                            )

                            // Quick option chips showing key capabilities of this stage
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                stage.hints.forEach { hint ->
                                    Text(
                                        hint,
                                        color = Ink,
                                        fontFamily = Cairo,
                                        fontSize = 10.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(stage.accent.copy(alpha = if (isDark) 0.12f else 0.09f))
                                            .border(0.75.dp, stage.accent.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 6.dp, vertical = 5.dp),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            // Optional direct interactive action for this step
                            stage.actionLabel?.let { act ->
                                OutlinedButton(
                                    onClick = {
                                        when (stage.id) {
                                            "home_mode" -> onToggleHomeVideoMode()
                                            "account" -> {
                                                onSelectTab(4)
                                                OnboardingGuide.dismiss()
                                            }
                                            "suggestions" -> {
                                                OnboardingGuide.dismiss()
                                                onOpenSuggestions()
                                            }
                                            "publish" -> {
                                                onSelectTab(2)
                                                OnboardingGuide.dismiss()
                                            }
                                            "modes_hidden" -> {
                                                OnboardingGuide.dismiss()
                                                OnboardingGuide.fullGuideOpen = true
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, stage.accent.copy(alpha = 0.55f)),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 42.dp).testTag("onboarding_action")
                                ) {
                                    Icon(Icons.Filled.TouchApp, null, tint = if (stage.accent == LampYellow && !isDark) LampYellowInk else stage.accent, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(act, color = Ink, fontFamily = Cairo, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f))

                    // Bottom controls: Back + Skip Stage (every stage!) + Next / Finish
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (idx > 0) {
                            OutlinedButton(
                                onClick = { OnboardingGuide.prevStage() },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier.height(44.dp).testTag("onboarding_prev")
                            ) {
                                Text("السابق", fontFamily = Cairo, fontSize = 12.5.sp)
                            }
                        }
                        TextButton(
                            onClick = { OnboardingGuide.skipStage(stages.size) },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                            modifier = Modifier.height(44.dp).testTag("onboarding_skip_step")
                        ) {
                            Text(
                                "تخطي المرحلة",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = Cairo,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.5.sp
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Button(
                            onClick = { OnboardingGuide.nextStage(stages.size) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (cur.accent == LampYellow) LampYellow else cur.accent,
                                contentColor = Color.Black
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                            modifier = Modifier.height(44.dp).testTag("onboarding_next")
                        ) {
                            Text(
                                if (idx == stages.lastIndex) "ابدأ الآن ✓" else "التالي",
                                fontFamily = Cairo,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }

        // Bottom tab pointer aligned precisely over the 5 navigation tabs in PillBar
        val bottomTabIdx = when (cur.pointer) {
            GuidePointerTarget.BOTTOM_TAB_0 -> 0
            GuidePointerTarget.BOTTOM_TAB_1 -> 1
            GuidePointerTarget.BOTTOM_TAB_2 -> 2
            GuidePointerTarget.BOTTOM_TAB_3 -> 3
            GuidePointerTarget.BOTTOM_TAB_4 -> 4
            else -> -1
        }
        if (bottomTabIdx >= 0) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 64.dp, start = 6.dp, end = 6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                val order = if (NavPrefs.swapHomeClips) listOf(1, 0, 2, 3, 4) else listOf(0, 1, 2, 3, 4)
                order.forEach { i ->
                    Box(
                        Modifier.weight(if (i == 2) 0.95f else 1f),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        if (i == bottomTabIdx) {
                            Column(
                                Modifier.offset(y = bounce.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    "اضغط هنا",
                                    color = Color.White,
                                    fontFamily = Cairo,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color(0xCC0D131E))
                                        .border(1.dp, cur.accent.copy(alpha = 0.7f), RoundedCornerShape(50))
                                        .padding(horizontal = 9.dp, vertical = 2.dp)
                                )
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    Modifier
                                        .size((34f * pulse).dp)
                                        .clip(CircleShape)
                                        .background(cur.accent.copy(alpha = 0.25f))
                                        .border(2.dp, cur.accent, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.ArrowDownward, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
