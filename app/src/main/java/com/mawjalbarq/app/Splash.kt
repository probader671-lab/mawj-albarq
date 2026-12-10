package com.mawjalbarq.app

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SplashNightTop = Color(0xFF091226)
private val SplashNightMid = Color(0xFF122143)
private val SplashNightBot = Color(0xFF0A1428)
private val SplashAmber = Color(0xFFFF7A1A)
private val SplashEmerald = Color(0xFF10B981)
private val SplashSky = Color(0xFF2EA8FF)
private const val GREETING_TEXT = "أهلاً بك في موج البرق"

@Composable
fun SplashScreen(onDone: () -> Unit) {
    val view = LocalView.current
    val logoScale = remember { Animatable(0.6f) }
    val logoAlpha = remember { Animatable(0f) }
    val liftProgress = remember { Animatable(0f) }
    var showWordmark by remember { mutableStateOf(false) }
    var showTypingRow by remember { mutableStateOf(false) }
    var typedCount by rememberIntStateOfCompat()

    val cursorTr = rememberInfiniteTransition(label = "typeCursor")
    val cursorAlpha by cursorTr.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(tween(380), RepeatMode.Reverse),
        label = "cursorBlink"
    )

    SideEffect { Ui.inClips = false }

    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        val ctrl = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevLight = ctrl?.isAppearanceLightStatusBars
        val prevNav = ctrl?.isAppearanceLightNavigationBars
        ctrl?.isAppearanceLightStatusBars = false
        ctrl?.isAppearanceLightNavigationBars = false
        onDispose {
            if (prevLight != null) ctrl.isAppearanceLightStatusBars = prevLight
            if (prevNav != null) ctrl.isAppearanceLightNavigationBars = prevNav
        }
    }

    LaunchedEffect(Unit) {
        launch { logoAlpha.animateTo(1f, tween(280)) }
        logoScale.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        )
        delay(100)
        showWordmark = true
        delay(520)

        // Slide logo + wordmark gently upward and start typing the welcome greeting
        showTypingRow = true
        liftProgress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))

        for (i in 1..GREETING_TEXT.length) {
            typedCount = i
            delay(46)
        }
        delay(420)
        onDone()
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(SplashNightTop, SplashNightMid, SplashNightBot)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(SplashAmber.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(size.width * 0.2f, size.height * 0.22f),
                        radius = size.minDimension * 0.65f
                    ),
                    radius = size.minDimension * 0.65f,
                    center = Offset(size.width * 0.2f, size.height * 0.22f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(SplashSky.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.72f),
                        radius = size.minDimension * 0.70f
                    ),
                    radius = size.minDimension * 0.70f,
                    center = Offset(size.width * 0.85f, size.height * 0.72f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(SplashEmerald.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.48f),
                        radius = size.minDimension * 0.50f
                    ),
                    radius = size.minDimension * 0.50f,
                    center = Offset(size.width * 0.5f, size.height * 0.48f)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .padding(horizontal = 28.dp)
                    .offset(y = (-22 * liftProgress.value).dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .scale(logoScale.value)
                        .alpha(logoAlpha.value)
                ) {
                    Box(
                        Modifier
                            .size(58.dp)
                            .shadow(16.dp, RoundedCornerShape(18.dp), ambientColor = SplashAmber, spotColor = SplashSky)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFF1A2A4B), Color(0xFF0E172E))))
                            .border(
                                1.5.dp,
                                Brush.linearGradient(listOf(SplashAmber, SplashSky, SplashEmerald)),
                                RoundedCornerShape(18.dp)
                            )
                            .padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(R.drawable.logo_mark),
                            contentDescription = "شعار موج البرق",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().clip(CircleShape)
                        )
                    }

                    AnimatedVisibility(
                        visible = showWordmark,
                        enter = fadeIn(tween(320)) + expandHorizontally(
                            animationSpec = tween(360, easing = FastOutSlowInEasing),
                            expandFrom = Alignment.Start
                        )
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = "موج البرق",
                                color = Color(0xFFF8FAFC),
                                fontSize = 31.sp,
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = Cairo
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showTypingRow,
                    enter = fadeIn(tween(240))
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(16.dp))
                        val visiblePart = GREETING_TEXT.take(typedCount)
                        Text(
                            text = buildAnnotatedString {
                                append(visiblePart)
                                withStyle(
                                    SpanStyle(
                                        color = SplashAmber.copy(alpha = cursorAlpha),
                                        fontWeight = FontWeight.Bold
                                    )
                                ) {
                                    append("|")
                                }
                            },
                            color = Color(0xFFCBD8F0),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = Cairo,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberIntStateOfCompat() = remember { mutableIntStateOf(0) }
