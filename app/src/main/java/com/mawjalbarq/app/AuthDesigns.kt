package com.mawjalbarq.app

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class AuthDesign(val num: Int, val title: String) {
    ORBS_FLIP(1, "النظام المتحرك"),
    PURPLE_SLIDE(2, "لوحة جانبية"),
    MATRIX(3, "ماتريكس"),
    RETRO_CYBER(4, "ريترو المستقبل")
}

private object AuthDesignPrefs {
    fun load(ctx: Context): AuthDesign {
        val n = ctx.getSharedPreferences("auth_ui_prefs", Context.MODE_PRIVATE).getInt("design", 1)
        return AuthDesign.entries.firstOrNull { it.num == n } ?: AuthDesign.ORBS_FLIP
    }

    fun save(ctx: Context, design: AuthDesign) {
        ctx.getSharedPreferences("auth_ui_prefs", Context.MODE_PRIVATE).edit().putInt("design", design.num).apply()
    }
}

private class AuthFormHolder {
    var isSignup by mutableStateOf(false)
    var name by mutableStateOf("")
    var email by mutableStateOf("")
    var pass by mutableStateOf("")
    var confirmPass by mutableStateOf("")
    var showPass by mutableStateOf(false)
    var avatarUri by mutableStateOf<android.net.Uri?>(null)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
}

@Composable
fun AuthPortalScreen(prefs: ThemePrefs, onSuggestions: () -> Unit) {
    DarkLock()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var design by remember { mutableStateOf(AuthDesignPrefs.load(ctx)) }
    val form = remember { AuthFormHolder() }

    fun submit() {
        val em = form.email.trim()
        if (em.isBlank() || form.pass.length < 8) {
            form.error = "أدخل البريد الإلكتروني وكلمة مرور من 8 أحرف على الأقل"
            return
        }
        if (form.isSignup && form.confirmPass != form.pass) {
            form.error = "كلمتا المرور غير متطابقتين"
            return
        }
        val pic = form.avatarUri
        if (form.isSignup && pic == null) {
            form.error = "صورة الحساب إجبارية، اختر صورة لإنشاء الحساب"
            return
        }
        form.busy = true
        form.error = null
        scope.launch {
            try {
                if (form.isSignup) {
                    form.error = signUp(ctx, form.name.trim(), em, form.pass, pic!!)
                } else form.error = signIn(em, form.pass)
            } finally {
                form.busy = false
            }
        }
    }

    fun demoLogin() {
        if (form.busy) return
        form.busy = true
        form.error = null
        scope.launch {
            try {
                signInDemo()
                Toast.makeText(ctx, "تم تسجيل الدخول بحساب التجربة ✓", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                form.error = "تعذر تفعيل حساب التجربة"
            } finally {
                form.busy = false
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (design) {
            AuthDesign.ORBS_FLIP -> OrbsBackdrop(Modifier.fillMaxSize())
            AuthDesign.PURPLE_SLIDE -> Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(listOf(Color(0xFF0F0C29), Color(0xFF302B63), Color(0xFF24243E))))
            )
            AuthDesign.MATRIX -> MatrixRainBackdrop(Modifier.fillMaxSize())
            AuthDesign.RETRO_CYBER -> RetroCyberBackdrop(Modifier.fillMaxSize())
        }

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(top = 14.dp, bottom = 96.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Sleek Brand Hero Header
            Row(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 430.dp)
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier
                        .size(42.dp)
                        .shadow(10.dp, CircleShape, ambientColor = MaterialTheme.colorScheme.primary, spotColor = MaterialTheme.colorScheme.primary)
                        .clip(CircleShape)
                        .background(Color(0xCC111622))
                        .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.75f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.logo_mark),
                        contentDescription = "موج البرق",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(32.dp).clip(CircleShape)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "موج البرق",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = Cairo
                    )
                    Text(
                        "منصة المحتوى الإبداعي والمقاطع القصيرة",
                        color = Color(0xB3D8DEE9),
                        fontSize = 11.sp,
                        fontFamily = Tajawal
                    )
                }
            }

            DesignSwitcherBar(
                active = design,
                onSelect = { d ->
                    design = d
                    form.error = null
                    AuthDesignPrefs.save(ctx, d)
                }
            )
            Spacer(Modifier.height(14.dp))

            Box(Modifier.fillMaxWidth().widthIn(max = 430.dp)) {
                when (design) {
                    AuthDesign.ORBS_FLIP -> OrbsFlipCard(form, ::submit, ::demoLogin)
                    AuthDesign.PURPLE_SLIDE -> PurpleSlideCard(form, ::submit, ::demoLogin)
                    AuthDesign.MATRIX -> MatrixAuthCard(form, ::submit, ::demoLogin)
                    AuthDesign.RETRO_CYBER -> RetroCyberCard(form, ::submit, ::demoLogin)
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .widthIn(max = 430.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xB3101520))
                    .border(0.85.dp, Color(0x2EFFFFFF), RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Row(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onSuggestions)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Filled.Lightbulb, null, tint = LampYellow, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("الاقتراحات", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = Cairo)
                }
                Box(Modifier.width(1.dp).height(20.dp).background(Color(0x28FFFFFF)))
                var settings by remember { mutableStateOf(false) }
                Row(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { settings = true }
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Filled.Settings, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("الإعدادات", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = Cairo)
                }
                if (settings) SettingsSheet(prefs) { settings = false }
            }
        }
        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 6.dp)) { VersionLine() }
    }
}

@Composable
private fun DesignSwitcherBar(active: AuthDesign, onSelect: (AuthDesign) -> Unit) {
    val barBg = if (active == AuthDesign.MATRIX) Color(0xCC001400) else Color(0x99121722)
    val barBorder = if (active == AuthDesign.MATRIX) Color(0x9900FF00) else Color(0x33FFFFFF)
    val shortNames = remember {
        mapOf(
            AuthDesign.ORBS_FLIP to "المتحرك",
            AuthDesign.PURPLE_SLIDE to "الأنيق",
            AuthDesign.MATRIX to "ماتريكس",
            AuthDesign.RETRO_CYBER to "سايبر"
        )
    }
    Row(
        Modifier
            .widthIn(max = 430.dp)
            .clip(RoundedCornerShape(50))
            .background(barBg)
            .border(1.dp, barBorder, RoundedCornerShape(50))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AuthDesign.entries.forEach { d ->
            val selected = d == active
            val activeBg = when (active) {
                AuthDesign.ORBS_FLIP -> Color(0xFFFF6B6B)
                AuthDesign.PURPLE_SLIDE -> Color.White
                AuthDesign.MATRIX -> Color(0xFF00FF00)
                AuthDesign.RETRO_CYBER -> Color(0xFF00FFFF)
            }
            val activeText = when (active) {
                AuthDesign.PURPLE_SLIDE -> Color(0xFF4C2F80)
                AuthDesign.MATRIX, AuthDesign.RETRO_CYBER -> Color.Black
                AuthDesign.ORBS_FLIP -> Color.White
            }
            val pillBg by animateColorAsState(
                targetValue = if (selected) activeBg else Color.Transparent,
                animationSpec = tween(200),
                label = "authPillBg_${d.num}"
            )
            val txtColor by animateColorAsState(
                targetValue = if (selected) activeText else if (active == AuthDesign.MATRIX) Color(0xB300FF00) else Color(0xCCFFFFFF),
                animationSpec = tween(200),
                label = "authPillTxt_${d.num}"
            )

            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(pillBg)
                    .clickable { onSelect(d) }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
                    .testTag("auth_design_${d.num}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    shortNames[d] ?: d.title,
                    color = txtColor,
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontFamily = Cairo,
                    maxLines = 1
                )
            }
        }
    }
}

/* ==================== DESIGN 1: ORBS + 3D FLIP CARD (login.html) ==================== */

@Composable
private fun OrbsBackdrop(modifier: Modifier) {
    // Static and cheap (no infinite animation, no per-frame gradient allocation): the old moving orbs + 20 floating bubbles made weak phones lag.
    Canvas(modifier.background(Color(0xFF0F0F0F))) {
        val w = size.width
        val h = size.height
        val o1 = Offset(w * 0.16f, h * 0.16f)
        val o2 = Offset(w * 0.84f, h * 0.82f)
        val o3 = Offset(w * 0.50f, h * 0.48f)
        drawCircle(Brush.radialGradient(listOf(Color(0x66FF6B6B), Color.Transparent), center = o1, radius = w * 0.62f), radius = w * 0.62f, center = o1)
        drawCircle(Brush.radialGradient(listOf(Color(0x664FACFE), Color.Transparent), center = o2, radius = w * 0.68f), radius = w * 0.68f, center = o2)
        drawCircle(Brush.radialGradient(listOf(Color(0x44764BA2), Color.Transparent), center = o3, radius = w * 0.48f), radius = w * 0.48f, center = o3)
        for (i in 0 until 8) {
            val fx = ((i * 73 % 100) / 100f) * w
            val fy = ((i * 0.13f + 0.1f) % 1f) * h
            drawCircle(Color.White.copy(alpha = 0.18f), radius = (2f + (i % 3) * 1.3f).dp.toPx(), center = Offset(fx, fy))
        }
    }
}

@Composable
private fun OrbsFlipCard(form: AuthFormHolder, onSubmit: () -> Unit, onDemoLogin: () -> Unit) {
    val flipDeg by animateFloatAsState(
        targetValue = if (form.isSignup) 180f else 0f,
        animationSpec = tween(650),
        label = "cardFlip"
    )
    val tr = rememberInfiniteTransition(label = "stripe")
    val shift by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Reverse), label = "shift")
    val showBack = flipDeg > 90f

    Column(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                rotationY = flipDeg
                cameraDistance = 14f * density
            }
            .shadow(18.dp, RoundedCornerShape(26.dp), ambientColor = Color(0x44000000), spotColor = Color(0x554FACFE))
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xD4141822))
            .border(
                1.dp,
                Brush.linearGradient(listOf(Color(0x66FF6B6B), Color(0x24FFFFFF), Color(0x664FACFE))),
                RoundedCornerShape(26.dp)
            )
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFFFF6B6B),
                            if (shift > 0.5f) Color(0xFF4FACFE) else Color(0xFFEE5A52),
                            Color(0xFF4FACFE),
                            Color(0xFFFF6B6B)
                        )
                    )
                )
        )
        Column(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { rotationY = if (showBack) 180f else 0f }
                .padding(horizontal = 22.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Segmented quick mode switch pill inside the card
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x55090C12))
                    .border(0.75.dp, Color(0x22FFFFFF), RoundedCornerShape(14.dp))
                    .padding(4.dp)
            ) {
                listOf(false to "تسجيل الدخول", true to "حساب جديد").forEach { (up, lbl) ->
                    val on = form.isSignup == up
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (on) Brush.horizontalGradient(listOf(Color(0xFFFF6B6B), Color(0xFFEE5A52)))
                                else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                            )
                            .clickable { form.isSignup = up; form.error = null }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(lbl, color = if (on) Color.White else Color(0x99FFFFFF), fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                if (showBack) "إنشاء حساب جديد" else "مرحباً بعودتك",
                color = Color.White,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Cairo
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (showBack) "أنشئ حسابك وانضم إلى مجتمع موج البرق" else "سجّل الدخول للمتابعة ومشاهدة المقاطع",
                color = Color(0xB3B4BCCB),
                fontSize = 12.5.sp,
                fontFamily = Tajawal,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))

            ErrorBanner(form.error, bg = Color(0x33FF6B6B), fg = Color(0xFFFF8E8E))

            if (showBack) {
                AvatarPickerField(form)
                StyledDarkField(form.name, { form.name = it }, "الاسم (اختياري)", Color(0xFF4FACFE), leadingIcon = Icons.Filled.Person)
                Spacer(Modifier.height(10.dp))
            }
            StyledDarkField(form.email, { form.email = it.trim() }, "البريد الإلكتروني", Color(0xFFFF6B6B), keyboardType = KeyboardType.Email, leadingIcon = Icons.Filled.Email)
            EmailInlineHint(form.email)
            Spacer(Modifier.height(10.dp))
            StyledDarkField(
                form.pass, { form.pass = it }, "كلمة المرور (8+ أحرف)", Color(0xFFFF6B6B), password = !form.showPass,
                onTogglePass = { form.showPass = !form.showPass }, leadingIcon = Icons.Filled.Lock
            )
            if (showBack) {
                PasswordStrengthRow(form.pass)
                Spacer(Modifier.height(10.dp))
                StyledDarkField(
                    form.confirmPass, { form.confirmPass = it }, "تأكيد كلمة المرور", Color(0xFF4FACFE),
                    password = !form.showPass, onTogglePass = { form.showPass = !form.showPass }, leadingIcon = Icons.Filled.Lock
                )
                ConfirmPassInlineHint(form.pass, form.confirmPass)
            }

            Spacer(Modifier.height(16.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .shadow(8.dp, RoundedCornerShape(14.dp), ambientColor = Color(0xFFFF6B6B), spotColor = Color(0xFFFF6B6B))
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFFFF6B6B), Color(0xFFEE5A52))))
                    .clickable(enabled = !form.busy, onClick = onSubmit)
                    .testTag("auth_submit_button"),
                contentAlignment = Alignment.Center
            ) {
                if (form.busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                else Text(if (showBack) "إنشاء حساب" else "تسجيل الدخول", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
            }

            OrDivider(Color(0x24FFFFFF), Color(0x99FFFFFF))
            GoogleWhiteButton()
            DemoLoginButton(
                busy = form.busy,
                bg = Color(0x264FACFE),
                border = Color(0x804FACFE),
                textColor = Color.White,
                accent = Color(0xFF4FACFE),
                badgeBg = Color(0x334FACFE),
                badgeFg = Color(0xFF93C5FD),
                onClick = onDemoLogin
            )

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (showBack) "لديك حساب بالفعل؟" else "ليس لديك حساب؟", color = Color(0x88FFFFFF), fontSize = 13.sp, fontFamily = Cairo)
                Text(
                    if (showBack) "تسجيل الدخول" else "إنشاء حساب جديد",
                    color = Color(0xFFFF7A7A),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = Cairo,
                    modifier = Modifier.clickable { form.isSignup = !form.isSignup; form.error = null }
                )
            }
        }
    }
}

/* ==================== DESIGN 2: PURPLE SLIDE CARD (login2.html) ==================== */

@Composable
private fun PurpleSlideCard(form: AuthFormHolder, onSubmit: () -> Unit, onDemoLogin: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(26.dp), ambientColor = Color(0x55302B63))
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xFFFAF8FF))
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(Color(0xFF140F38), Color(0xFF342B6E), Color(0xFF5E3FA3))))
                .padding(horizontal = 22.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(targetState = form.isSignup, label = "purpleOverlay") { signup ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (signup) "هل لديك حساب بالفعل؟" else "ليس لديك حساب؟",
                        color = Color.White,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = Cairo,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (signup) "سجل الدخول الآن لتبقى على اتصال" else "انضم إلينا الآن وابدأ رحلتك معنا",
                        color = Color(0xDDFFFFFF),
                        fontSize = 13.sp,
                        fontFamily = Cairo,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { form.isSignup = !form.isSignup; form.error = null },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.2.dp, Color.White),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Text(if (signup) "تسجيل الدخول" else "إنشاء حساب جديد", fontFamily = Cairo, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 20.dp)) {
            Text(
                if (form.isSignup) "إنشاء حساب" else "تسجيل الدخول",
                color = Color(0xFF333333),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Cairo
            )
            Spacer(Modifier.height(4.dp))
            Text(
                if (form.isSignup) "استخدم بريدك الإلكتروني للتسجيل" else "استخدم حسابك الخاص للدخول",
                color = Color(0xFF666666),
                fontSize = 12.sp,
                fontFamily = Cairo
            )
            Spacer(Modifier.height(12.dp))

            ErrorBanner(form.error, bg = Color(0x22FF4D4D), fg = Color(0xFFD32F2F))

            if (form.isSignup) {
                AvatarPickerField(form)
                LightFilledInput(form.name, { form.name = it }, "الاسم (اختياري)", leadingIcon = Icons.Filled.Person)
                Spacer(Modifier.height(8.dp))
            }
            LightFilledInput(form.email, { form.email = it.trim() }, "البريد الإلكتروني", KeyboardType.Email, leadingIcon = Icons.Filled.Email)
            EmailInlineHint(form.email, lightBg = true)
            Spacer(Modifier.height(8.dp))
            LightFilledInput(
                form.pass, { form.pass = it }, "كلمة المرور", KeyboardType.Password, password = !form.showPass,
                onTogglePass = { form.showPass = !form.showPass }, leadingIcon = Icons.Filled.Lock
            )
            if (form.isSignup) {
                PasswordStrengthRow(form.pass, lightBg = true)
                Spacer(Modifier.height(8.dp))
                LightFilledInput(
                    form.confirmPass, { form.confirmPass = it }, "تأكيد كلمة المرور", KeyboardType.Password,
                    password = !form.showPass, onTogglePass = { form.showPass = !form.showPass }, leadingIcon = Icons.Filled.Lock
                )
                ConfirmPassInlineHint(form.pass, form.confirmPass, lightBg = true)
            }

            Spacer(Modifier.height(14.dp))
            Button(
                enabled = !form.busy,
                onClick = onSubmit,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF573B8A)),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("auth_submit_button")
            ) {
                if (form.busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                else Text(if (form.isSignup) "إنشاء حساب" else "تسجيل الدخول", fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }

            OrDivider(Color(0xFFE0E0E0), Color(0xFF888888))
            GoogleWhiteButton(border = Color(0xFFDDDDDD))
            DemoLoginButton(
                busy = form.busy,
                bg = Color(0xFFF3F0FA),
                border = Color(0x66573B8A),
                textColor = Color(0xFF4C2F80),
                accent = Color(0xFF573B8A),
                badgeBg = Color(0xFFE9E2F8),
                badgeFg = Color(0xFF573B8A),
                onClick = onDemoLogin
            )
        }
    }
}

/* ==================== DESIGN 3: MATRIX MODE (login3.html) ==================== */

@Composable
private fun MatrixRainBackdrop(modifier: Modifier) {
    val tr = rememberInfiniteTransition(label = "matrix")
    val tick by tr.animateFloat(0f, 100f, infiniteRepeatable(tween(12000, easing = LinearEasing), RepeatMode.Restart), label = "tick")
    val paint = remember {
        Paint().apply {
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
            textSize = 36f
        }
    }
    val glyphs = remember { listOf("0", "1", "م", "ب", "7", "X", "9", "A", "Z", "3") }

    Canvas(modifier.background(Color.Black)) {
        val colW = 44f
        val cols = (size.width / colW).toInt().coerceAtLeast(8)
        for (c in 0 until cols) {
            val speed = 1f + (c % 4) * 0.45f
            val headY = ((tick * speed * 14f + c * 97f) % (size.height + 360f)) - 120f
            val x = c * colW + 10f
            for (k in 0 until 9) {
                val y = headY - k * 34f
                if (y < -40f || y > size.height + 40f) continue
                val alpha = ((1f - k / 9f) * 0.42f).coerceIn(0.04f, 0.45f)
                paint.color = Color(0xFF00FF00).copy(alpha = alpha).toArgb()
                val ch = glyphs[(c + k + tick.toInt()) % glyphs.size]
                drawContext.canvas.nativeCanvas.drawText(ch, x, y, paint)
            }
        }
    }
}

@Composable
private fun MatrixAuthCard(form: AuthFormHolder, onSubmit: () -> Unit, onDemoLogin: () -> Unit) {
    val tr = rememberInfiniteTransition(label = "mPulse")
    val pulse by tr.animateFloat(0.92f, 1.08f, infiniteRepeatable(tween(1300), RepeatMode.Reverse), label = "p")
    val neonGreen = Color(0xFF00FF00)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xB3001400))
            .border(1.dp, Color(0x4D00FF00), RoundedCornerShape(16.dp))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Filled.Terminal, null, tint = neonGreen, modifier = Modifier.size(38.dp).scale(pulse))
        Spacer(Modifier.height(6.dp))
        Text("نظام الدخول الآمن", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
        Spacer(Modifier.height(14.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0x88000000))
                .border(1.dp, Color(0x3300FF00), RoundedCornerShape(10.dp))
                .padding(4.dp)
        ) {
            listOf(false to "تسجيل الدخول", true to "حساب جديد").forEach { (isUp, lbl) ->
                val on = form.isSignup == isUp
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (on) neonGreen else Color.Transparent)
                        .clickable { form.isSignup = isUp; form.error = null }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lbl, color = if (on) Color.Black else Color(0x99FFFFFF), fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        ErrorBanner(form.error, bg = Color(0x33FF0000), fg = Color(0xFFFF6666))

        if (form.isSignup) {
            AvatarPickerField(form)
            MatrixField(form.name, { form.name = it }, "الاسم (اختياري)", Icons.Filled.Person)
            Spacer(Modifier.height(10.dp))
        }
        MatrixField(form.email, { form.email = it.trim() }, "البريد الإلكتروني", Icons.Filled.Email, keyboardType = KeyboardType.Email)
        EmailInlineHint(form.email)
        Spacer(Modifier.height(10.dp))
        MatrixField(
            form.pass, { form.pass = it }, "كلمة المرور", Icons.Filled.Lock, password = !form.showPass,
            onTogglePass = { form.showPass = !form.showPass }
        )
        if (form.isSignup) {
            PasswordStrengthRow(form.pass)
            Spacer(Modifier.height(10.dp))
            MatrixField(
                form.confirmPass, { form.confirmPass = it }, "تأكيد كلمة المرور", Icons.Filled.Lock,
                password = !form.showPass, onTogglePass = { form.showPass = !form.showPass }
            )
            ConfirmPassInlineHint(form.pass, form.confirmPass)
        }

        Spacer(Modifier.height(16.dp))
        OutlinedButton(
            enabled = !form.busy,
            onClick = onSubmit,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, neonGreen),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.Transparent, contentColor = neonGreen),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("auth_submit_button")
        ) {
            if (form.busy) CircularProgressIndicator(Modifier.size(20.dp), color = neonGreen, strokeWidth = 2.dp)
            else Text(if (form.isSignup) "إنشاء الحساب" else "دخول للنظام", fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }

        OrDivider(Color(0x3300FF00), Color(0x8800FF00))
        GoogleWhiteButton()
        DemoLoginButton(
            busy = form.busy,
            bg = Color(0x1A00FF00),
            border = Color(0x8000FF00),
            textColor = Color(0xFF00FF00),
            accent = Color(0xFF00FF00),
            badgeBg = Color(0x3300FF00),
            badgeFg = Color(0xFF00FF00),
            onClick = onDemoLogin
        )
    }
}

/* ==================== DESIGN 4: RETRO CYBER (login4.html) ==================== */

@Composable
private fun RetroCyberBackdrop(modifier: Modifier) {
    val tr = rememberInfiniteTransition(label = "cyberGrid")
    val shift by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(5000, easing = LinearEasing), RepeatMode.Restart), label = "s")
    Canvas(
        modifier.background(
            Brush.linearGradient(
                listOf(Color(0xFF0A0A2E), Color(0xFF16213E), Color(0xFF0F3460), Color(0xFF533483), Color(0xFFE94560))
            )
        )
    ) {
        val step = 38.dp.toPx()
        val off = shift * step
        var x = off - step
        while (x < size.width + step) {
            var y = off - step
            while (y < size.height + step) {
                drawCircle(Color(0x4DFFFF00), radius = 1.4.dp.toPx(), center = Offset(x, y))
                y += step
            }
            x += step
        }
    }
}

@Composable
private fun RetroCyberCard(form: AuthFormHolder, onSubmit: () -> Unit, onDemoLogin: () -> Unit) {
    val cyan = Color(0xFF00FFFF)
    val magenta = Color(0xFFFF00FF)
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(18.dp, RoundedCornerShape(26.dp), ambientColor = Color(0x6600FFFF), spotColor = Color(0x55FF00FF))
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xCC0D102C))
            .border(1.2.dp, Brush.linearGradient(listOf(cyan.copy(alpha = 0.7f), magenta.copy(alpha = 0.6f))), RoundedCornerShape(26.dp))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(Color(0x1AFFFFFF))
                .border(2.dp, cyan, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Bolt, null, tint = magenta, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "موج البرق",
            style = TextStyle(brush = Brush.linearGradient(listOf(magenta, cyan)), fontSize = 24.sp, fontWeight = FontWeight.Black, fontFamily = Cairo)
        )
        Spacer(Modifier.height(12.dp))

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x4D000000))
                .border(1.dp, Color(0x3300FFFF), RoundedCornerShape(12.dp))
                .padding(5.dp)
        ) {
            listOf(false to "تسجيل الدخول", true to "حساب جديد").forEach { (isUp, lbl) ->
                val on = form.isSignup == isUp
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (on) cyan else Color.Transparent)
                        .clickable { form.isSignup = isUp; form.error = null }
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(lbl, color = if (on) Color.Black else Color(0xB3FFFFFF), fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        ErrorBanner(form.error, bg = Color(0x44FF0055), fg = Color(0xFFFFB3C6))

        if (form.isSignup) {
            AvatarPickerField(form)
            CyberLabeledField("الاسم // NAME", form.name, { form.name = it }, "مستخدم جديد", leadingIcon = Icons.Filled.Person)
            Spacer(Modifier.height(10.dp))
        }
        CyberLabeledField("البريد الإلكتروني // EMAIL", form.email, { form.email = it.trim() }, "name@example.com", KeyboardType.Email, leadingIcon = Icons.Filled.Email)
        EmailInlineHint(form.email)
        Spacer(Modifier.height(10.dp))
        CyberLabeledField(
            "كلمة المرور // PASSWORD", form.pass, { form.pass = it }, "••••••••", KeyboardType.Password,
            password = !form.showPass, onTogglePass = { form.showPass = !form.showPass }, leadingIcon = Icons.Filled.Lock
        )
        if (form.isSignup) {
            PasswordStrengthRow(form.pass)
            Spacer(Modifier.height(10.dp))
            CyberLabeledField(
                "تأكيد كلمة المرور // CONFIRM", form.confirmPass, { form.confirmPass = it }, "••••••••", KeyboardType.Password,
                password = !form.showPass, onTogglePass = { form.showPass = !form.showPass }, leadingIcon = Icons.Filled.Lock
            )
            ConfirmPassInlineHint(form.pass, form.confirmPass)
        }

        Spacer(Modifier.height(16.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .shadow(10.dp, RoundedCornerShape(14.dp), ambientColor = magenta, spotColor = cyan)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.horizontalGradient(listOf(magenta, Color(0xFF7B2FF7), cyan)))
                .clickable(enabled = !form.busy, onClick = onSubmit)
                .testTag("auth_submit_button"),
            contentAlignment = Alignment.Center
        ) {
            if (form.busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            else Text(if (form.isSignup) "إنشاء الحساب" else "دخول الآن", color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }

        OrDivider(Color(0x33FFFFFF), Color(0x88FFFFFF))
        GoogleWhiteButton()
        DemoLoginButton(
            busy = form.busy,
            bg = Color(0x2200FFFF),
            border = Color(0x8800FFFF),
            textColor = Color.White,
            accent = Color(0xFF00FFFF),
            badgeBg = Color(0x3300FFFF),
            badgeFg = Color(0xFF00FFFF),
            onClick = onDemoLogin
        )
    }
}

/* ==================== SHARED INPUT & HELPER COMPONENTS ==================== */

@Composable
private fun ErrorBanner(error: String?, bg: Color, fg: Color) {
    if (error == null) return
    Text(
        error,
        color = fg,
        fontSize = 12.sp,
        fontFamily = Cairo,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    )
}

@Composable
private fun OrDivider(lineColor: Color, textColor: Color) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(Modifier.weight(1f), thickness = 1.dp, color = lineColor)
        Text("أو", color = textColor, fontSize = 12.sp, fontFamily = Cairo, modifier = Modifier.padding(horizontal = 10.dp))
        HorizontalDivider(Modifier.weight(1f), thickness = 1.dp, color = lineColor)
    }
}

@Composable
private fun EmailInlineHint(email: String, lightBg: Boolean = false) {
    val trimmed = email.trim()
    if (trimmed.isBlank()) return
    val ok = trimmed.contains("@") && trimmed.substringAfter("@").contains(".")
    if (!ok) {
        Text(
            "أدخل بريد إلكتروني صحيح (مثال: name@domain.com)",
            color = if (lightBg) Color(0xFFD32F2F) else Color(0xFFFFB74D),
            fontSize = 11.sp,
            fontFamily = Cairo,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp)
        )
    }
}

@Composable
private fun ConfirmPassInlineHint(pass: String, confirm: String, lightBg: Boolean = false) {
    if (confirm.isEmpty()) return
    val match = pass == confirm
    Text(
        if (match) "كلمتا المرور متطابقتان ✓" else "كلمتا المرور غير متطابقتين",
        color = when {
            match && lightBg -> Color(0xFF059669)
            match -> Color(0xFF34D399)
            lightBg -> Color(0xFFD32F2F)
            else -> Color(0xFFFF8A8A)
        },
        fontSize = 11.sp,
        fontFamily = Cairo,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp)
    )
}

@Composable
private fun PasswordStrengthRow(pass: String, lightBg: Boolean = false) {
    if (pass.isEmpty()) return
    val score = when {
        pass.length < 8 -> 1
        pass.any { it.isDigit() } && (pass.any { it.isUpperCase() } || pass.any { !it.isLetterOrDigit() }) && pass.length >= 10 -> 3
        else -> 2
    }
    val barColor = when (score) {
        1 -> Color(0xFFEF4444)
        2 -> Color(0xFFF59E0B)
        else -> Color(0xFF10B981)
    }
    val label = when (score) {
        1 -> "ضعيفة (${8 - pass.length} أحرف متبقية على الأقل)"
        2 -> "متوسطة • يفضل إضافة أرقام ورموز"
        else -> "قوية ومحمية ✓"
    }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, start = 2.dp, end = 2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            for (step in 1..3) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(if (step <= score) barColor else if (lightBg) Color(0x22000000) else Color(0x28FFFFFF))
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(label, color = barColor, fontSize = 11.sp, fontFamily = Cairo)
    }
}

@Composable
private fun StyledDarkField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    accent: Color,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    onTogglePass: (() -> Unit)? = null,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(hint, color = Color(0x88FFFFFF), fontSize = 13.sp) },
        leadingIcon = leadingIcon?.let { ic -> { Icon(ic, null, tint = accent, modifier = Modifier.size(18.dp)) } },
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        trailingIcon = onTogglePass?.let { toggle ->
            {
                IconButton(onClick = toggle, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(if (password) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "إظهار", tint = Color(0xAAFFFFFF))
                }
            }
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = accent,
            unfocusedBorderColor = Color(0x28FFFFFF),
            focusedContainerColor = Color(0x12FFFFFF),
            unfocusedContainerColor = Color(0x0DFFFFFF),
            cursorColor = accent
        )
    )
}

@Composable
private fun LightFilledInput(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    onTogglePass: (() -> Unit)? = null,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(hint, color = Color(0xFF6B7280), fontSize = 13.sp) },
        leadingIcon = leadingIcon?.let { ic -> { Icon(ic, null, tint = Color(0xFF5E3FA3), modifier = Modifier.size(18.dp)) } },
        singleLine = true,
        shape = RoundedCornerShape(14.dp),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        trailingIcon = onTogglePass?.let { toggle ->
            {
                IconButton(onClick = toggle, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(if (password) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "إظهار", tint = Color(0xFF5E3FA3))
                }
            }
        },
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color(0xFF1F2937),
            unfocusedTextColor = Color(0xFF1F2937),
            focusedBorderColor = Color(0xFF5E3FA3),
            unfocusedBorderColor = Color(0x1F5E3FA3),
            focusedContainerColor = Color(0xFFF3F0FA),
            unfocusedContainerColor = Color(0xFFF3F0FA),
            cursorColor = Color(0xFF5E3FA3)
        )
    )
}

@Composable
private fun MatrixField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    onTogglePass: (() -> Unit)? = null
) {
    val green = Color(0xFF00FF00)
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(hint, color = Color(0x6600FF00), fontSize = 13.sp) },
        leadingIcon = { Icon(icon, null, tint = green, modifier = Modifier.size(18.dp)) },
        trailingIcon = onTogglePass?.let { toggle ->
            {
                IconButton(onClick = toggle, modifier = Modifier.minimumInteractiveComponentSize()) {
                    Icon(if (password) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "إظهار", tint = green)
                }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(8.dp),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = green,
            unfocusedTextColor = green,
            focusedBorderColor = green,
            unfocusedBorderColor = Color(0x4D00FF00),
            focusedContainerColor = Color(0xCC000000),
            unfocusedContainerColor = Color(0x99000000),
            cursorColor = green
        )
    )
}

@Composable
private fun CyberLabeledField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    onTogglePass: (() -> Unit)? = null,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null
) {
    val cyan = Color(0xFF00FFFF)
    Column(Modifier.fillMaxWidth()) {
        Text(label, color = cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(5.dp))
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(hint, color = Color(0x66FFFFFF), fontSize = 13.sp) },
            leadingIcon = leadingIcon?.let { ic -> { Icon(ic, null, tint = cyan, modifier = Modifier.size(18.dp)) } },
            trailingIcon = onTogglePass?.let { toggle ->
                {
                    IconButton(onClick = toggle, modifier = Modifier.minimumInteractiveComponentSize()) {
                        Icon(if (password) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "إظهار", tint = cyan)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = cyan,
                unfocusedBorderColor = cyan,
                focusedContainerColor = Color(0x1A00FFFF),
                unfocusedContainerColor = Color(0x4D000000),
                cursorColor = cyan
            )
        )
    }
}

@Composable
private fun GoogleWhiteButton(border: Color = Color.Transparent) {
    val ctx = LocalContext.current
    val borderCol = if (border != Color.Transparent) border else Color(0xFFE2E8F0)
    Box(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .shadow(4.dp, RoundedCornerShape(14.dp), ambientColor = Color(0x22000000))
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFFF8FAFC))
            .border(1.dp, borderCol, RoundedCornerShape(14.dp))
            .clickable {
                if (GoogleAuth.enabled) GoogleAuth.start?.invoke()
                else Toast.makeText(ctx, "تسجيل الدخول عبر Google قريباً", Toast.LENGTH_SHORT).show()
            }
            .testTag("auth_google_button"),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEEF2FF))
                    .border(1.dp, Color(0xFFDbeafe), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "G",
                    color = Color(0xFFEA4335),
                    fontWeight = FontWeight.Black,
                    fontSize = 14.sp
                )
            }
            Text(
                "المتابعة عبر Google",
                color = Color(0xFF0F172A),
                fontFamily = Cairo,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            if (!GoogleAuth.enabled) {
                Text(
                    "قريباً",
                    color = Color(0xFF475569),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = Cairo,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFE2E8F0))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun DemoLoginButton(
    busy: Boolean,
    bg: Color,
    border: Color,
    textColor: Color,
    accent: Color,
    badgeBg: Color,
    badgeFg: Color,
    onClick: () -> Unit
) {
    Spacer(Modifier.height(10.dp))
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .clickable(enabled = !busy, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("auth_demo_button"),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(
                "الدخول بحساب تجربة",
                color = textColor,
                fontFamily = Cairo,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp
            )
            Text(
                "دخول فوري",
                color = badgeFg,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Cairo,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(badgeBg)
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            )
        }
    }
}


@Composable
private fun AvatarPickerField(form: AuthFormHolder) {
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) form.avatarUri = uri
    }
    val pic = form.avatarUri
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(86.dp).clickable { launcher.launch("image/*") }) {
            Box(
                Modifier
                    .size(82.dp)
                    .align(Alignment.Center)
                    .clip(CircleShape)
                    .background(Color(0x28FFFFFF))
                    .border(
                        width = 2.dp,
                        brush = Brush.linearGradient(
                            if (pic == null) listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                            else listOf(Color.White, MaterialTheme.colorScheme.primary)
                        ),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (pic != null) coil.compose.AsyncImage(pic, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                else Icon(Icons.Filled.Person, null, tint = Color.White, modifier = Modifier.size(36.dp))
            }
            Box(
                Modifier
                    .size(26.dp)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .border(1.5.dp, Color(0xFF141822), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.CameraAlt, "اختيار صورة", tint = Color.Black, modifier = Modifier.size(14.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (pic == null) "صورة الحساب (إجبارية) - اضغط للاختيار" else "اضغط لتغيير الصورة",
            color = if (pic == null) MaterialTheme.colorScheme.primary else Color(0xCCFFFFFF), fontSize = 11.5.sp, fontFamily = Cairo
        )
    }
}
