package com.mawjalbarq.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Global celebration controller when a comment is published from Clips, Posts, or FullPlayer.
 * Triggers a choreographed Dialog overlay above sheets/players:
 * 1) Carrier pigeon picks up the message & circles around the sky.
 * 2) Fighter jet rockets across, drawing the Mawj Albarq logo (wave + lightning bolt) in glowing contrails.
 * 3) Displays "موج البرق" and "تم النشر" underneath the drawn emblem.
 */
object CommentCelebration {
    var playId by mutableIntStateOf(0)
        private set
    var active by mutableStateOf(false)
        private set
    var snippet by mutableStateOf("")
        private set

    fun trigger(commentText: String) {
        snippet = commentText.trim().take(36)
        playId++
        active = true
    }

    fun dismiss() {
        active = false
    }
}

/** Comment send icon: when [sending] starts, swaps for a flapping carrier pigeon holding a letter. */
@Composable
fun PigeonSend(sending: Boolean, tint: Color, modifier: Modifier = Modifier) {
    val p = remember { Animatable(0f) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(sending) { if (sending) tick++ }
    LaunchedEffect(tick) {
        if (tick > 0) {
            p.snapTo(0f)
            p.animateTo(1f, tween(1000, easing = LinearEasing))
            p.snapTo(0f)
        }
    }
    val dir = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val t = p.value
    val flying = t > 0f
    val iconAlpha = when {
        !flying -> 1f
        t < 0.10f -> 1f - t / 0.10f
        t > 0.85f -> (t - 0.85f) / 0.15f
        else -> 0f
    }
    Box(modifier.size(24.dp)) {
        Icon(
            Icons.AutoMirrored.Filled.Send,
            contentDescription = "إرسال",
            tint = tint,
            modifier = Modifier.size(22.dp).align(Alignment.Center).alpha(iconAlpha)
        )
        if (flying && t < 0.85f) {
            Canvas(Modifier.size(24.dp)) {
                val s = size.width
                val move = (t - 0.06f).coerceAtLeast(0f)
                val cx = s / 2f + dir * move * s * 3.8f
                val cy = s / 2f - move * s * 2.8f + sin(t * 20f) * s * 0.06f
                val a = if (t > 0.65f) ((0.85f - t) / 0.2f).coerceIn(0f, 1f) else 1f
                drawCarrierPigeon(
                    cx = cx,
                    cy = cy,
                    scaleFactor = s / 24f,
                    headingDeg = -18f,
                    flipX = dir < 0f,
                    flap = sin(t * 62f),
                    alpha = a,
                    withLetter = true
                )
            }
        }
    }
}

@Composable
fun CommentCelebrationHost() {
    if (!CommentCelebration.active) return
    val playId = CommentCelebration.playId
    val primary = MaterialTheme.colorScheme.primary

    Dialog(
        onDismissRequest = { CommentCelebration.dismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val progress = remember(playId) { Animatable(0f) }
        LaunchedEffect(playId) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(durationMillis = 3100, easing = LinearEasing))
            CommentCelebration.dismiss()
        }

        val t = progress.value
        val overallAlpha = when {
            t < 0.05f -> t / 0.05f
            t > 0.92f -> ((1f - t) / 0.08f).coerceIn(0f, 1f)
            else -> 1f
        }

        // Brand & "تم النشر" reveal timing (right after jet draws the logo)
        val labelProgress = ((t - 0.72f) / 0.11f).coerceIn(0f, 1f)
        val labelAlpha = labelProgress * overallAlpha
        val labelScale = if (labelProgress > 0f) {
            val eased = FastOutSlowInEasing.transform(labelProgress)
            0.82f + 0.18f * eased
        } else 0.82f

        Box(
            Modifier
                .fillMaxSize()
                .alpha(overallAlpha)
                .background(
                    Brush.radialGradient(
                        listOf(
                            Color(0xD80A1628),
                            Color(0xE8040811)
                        )
                    )
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { CommentCelebration.dismiss() }
                .testTag("comment_celebration_overlay")
        ) {
            // Full-screen Canvas for Pigeon Orbit + Fighter Jet Skywriting Mawj Albarq Logo
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val emblem = minOf(w * 0.66f, 240.dp.toPx())
                val cx = w * 0.5f
                val cy = h * 0.41f

                // Subtle sky stars / atmospheric particles
                val starSeeds = listOf(
                    0.15f to 0.18f, 0.82f to 0.20f, 0.24f to 0.34f,
                    0.76f to 0.32f, 0.18f to 0.58f, 0.84f to 0.55f,
                    0.35f to 0.16f, 0.65f to 0.64f
                )
                starSeeds.forEachIndexed { idx, (sx, sy) ->
                    val tw = 0.25f + 0.45f * (0.5f + 0.5f * sin(t * 14f + idx * 1.7f))
                    drawCircle(Color.White.copy(alpha = tw * 0.55f), 1.8.dp.toPx(), Offset(w * sx, h * sy))
                }

                // ── ACT 1: Carrier pigeon takes comment and circles ("تاخذها حمامه وتلف") ──
                if (t < 0.40f) {
                    val pPhase = (t / 0.36f).coerceIn(0f, 1f)
                    val pAlpha = when {
                        t < 0.04f -> t / 0.04f
                        t > 0.33f -> ((0.40f - t) / 0.07f).coerceIn(0f, 1f)
                        else -> 1f
                    }
                    fun pigeonPos(u: Float): Offset {
                        val angle = -PI / 2.0 + u * 2.25 * PI
                        val radiusX = emblem * (0.72f - 0.44f * u)
                        val radiusY = emblem * (0.52f - 0.28f * u)
                        val entryLift = (1f - u) * (1f - u) * (h * 0.25f)
                        return Offset(
                            cx + (cos(angle) * radiusX).toFloat(),
                            cy + (sin(angle) * radiusY).toFloat() + entryLift
                        )
                    }

                    // Draw graceful circular wind/feather ribbon trail behind the pigeon
                    val trailSteps = 18
                    val trailPath = Path()
                    var started = false
                    for (k in 0..trailSteps) {
                        val u = (pPhase - 0.16f + 0.16f * (k / trailSteps.toFloat())).coerceIn(0f, pPhase)
                        val pt = pigeonPos(u)
                        if (!started) {
                            trailPath.moveTo(pt.x, pt.y)
                            started = true
                        } else {
                            trailPath.lineTo(pt.x, pt.y)
                        }
                    }
                    drawPath(
                        trailPath,
                        brush = Brush.linearGradient(
                            listOf(Color.Transparent, Color(0x8838BDF8), Color(0xCCFFFFFF))
                        ),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )

                    val curPos = pigeonPos(pPhase)
                    val prevPos = pigeonPos((pPhase - 0.015f).coerceAtLeast(0f))
                    val dx = curPos.x - prevPos.x
                    val dy = curPos.y - prevPos.y
                    val headingDeg = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()

                    drawCarrierPigeon(
                        cx = curPos.x,
                        cy = curPos.y,
                        scaleFactor = 2.6f * density,
                        headingDeg = headingDeg,
                        flipX = false,
                        flap = sin(t * 78f),
                        alpha = pAlpha,
                        withLetter = true
                    )
                }

                // ── ACT 2: Fighter jet draws Mawj Albarq logo (Wave + Lightning Bolt) ──
                // Wave path ("موج"): sweeping curling ocean wave crest
                val wavePath = Path().apply {
                    moveTo(cx - emblem * 0.36f, cy + emblem * 0.28f)
                    cubicTo(
                        cx - emblem * 0.50f, cy - emblem * 0.12f,
                        cx - emblem * 0.26f, cy - emblem * 0.44f,
                        cx + emblem * 0.06f, cy - emblem * 0.38f
                    )
                    cubicTo(
                        cx + emblem * 0.28f, cy - emblem * 0.34f,
                        cx + emblem * 0.30f, cy - emblem * 0.08f,
                        cx + emblem * 0.11f, cy - emblem * 0.12f
                    )
                    cubicTo(
                        cx - emblem * 0.02f, cy - emblem * 0.15f,
                        cx - emblem * 0.10f, cy + emblem * 0.06f,
                        cx + emblem * 0.02f, cy + emblem * 0.26f
                    )
                    cubicTo(
                        cx + emblem * 0.15f, cy + emblem * 0.42f,
                        cx + emblem * 0.38f, cy + emblem * 0.28f,
                        cx + emblem * 0.44f, cy + emblem * 0.14f
                    )
                }

                // Lightning bolt path ("برق"): sharp golden bolt slashing diagonally across the wave
                val boltPath = Path().apply {
                    moveTo(cx + emblem * 0.38f, cy - emblem * 0.44f)
                    lineTo(cx - emblem * 0.09f, cy - emblem * 0.02f)
                    lineTo(cx + emblem * 0.14f, cy - emblem * 0.02f)
                    lineTo(cx - emblem * 0.34f, cy + emblem * 0.42f)
                    lineTo(cx - emblem * 0.02f, cy + emblem * 0.07f)
                    lineTo(cx - emblem * 0.21f, cy + emblem * 0.07f)
                    lineTo(cx + emblem * 0.38f, cy - emblem * 0.44f)
                }

                val waveMeasure = PathMeasure().apply { setPath(wavePath, false) }
                val boltMeasure = PathMeasure().apply { setPath(boltPath, false) }

                val waveProg = ((t - 0.32f) / 0.23f).coerceIn(0f, 1f)
                val boltProg = ((t - 0.55f) / 0.21f).coerceIn(0f, 1f)

                if (waveProg > 0f) {
                    val seg = Path()
                    waveMeasure.getSegment(0f, waveMeasure.length * waveProg, seg, true)
                    // Outer ocean aura
                    drawPath(
                        seg,
                        color = Color(0x4406D4D4),
                        style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    // Vibrant wave ribbon
                    drawPath(
                        seg,
                        brush = Brush.linearGradient(
                            listOf(Color(0xFF0EA5E9), Color(0xFF06D4D4), Color(0xFF38BDF8)),
                            start = Offset(cx - emblem * 0.5f, cy + emblem * 0.4f),
                            end = Offset(cx + emblem * 0.5f, cy - emblem * 0.4f)
                        ),
                        style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    // Crisp foam core
                    drawPath(
                        seg,
                        color = Color(0xFFE0F7FA),
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                if (boltProg > 0f) {
                    val seg = Path()
                    boltMeasure.getSegment(0f, boltMeasure.length * boltProg, seg, true)
                    // Electric amber aura
                    drawPath(
                        seg,
                        color = Color(0x4DFF7A1A),
                        style = Stroke(width = 16.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    // Golden lightning contrail
                    drawPath(
                        seg,
                        brush = Brush.linearGradient(
                            listOf(Color(0xFFFFD21F), Color(0xFFFF9800)),
                            start = Offset(cx + emblem * 0.4f, cy - emblem * 0.4f),
                            end = Offset(cx - emblem * 0.4f, cy + emblem * 0.4f)
                        ),
                        style = Stroke(width = 7.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    // White-hot lightning core
                    drawPath(
                        seg,
                        color = Color(0xFFFFFBE6),
                        style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                // Jet position & exit flight
                if (t in 0.32f..0.84f) {
                    val jetPos: Offset
                    val jetTangent: Offset
                    val jetAlpha: Float
                    when {
                        t < 0.55f -> {
                            val d = waveMeasure.length * waveProg
                            jetPos = waveMeasure.getPosition(d)
                            jetTangent = waveMeasure.getTangent(d)
                            jetAlpha = ((t - 0.32f) / 0.04f).coerceIn(0f, 1f)
                        }
                        t < 0.76f -> {
                            val d = boltMeasure.length * boltProg
                            jetPos = boltMeasure.getPosition(d)
                            jetTangent = boltMeasure.getTangent(d)
                            jetAlpha = 1f
                        }
                        else -> {
                            val exitP = ((t - 0.76f) / 0.08f).coerceIn(0f, 1f)
                            val endPt = boltMeasure.getPosition(boltMeasure.length)
                            jetPos = Offset(endPt.x + exitP * w * 0.42f, endPt.y - exitP * h * 0.24f)
                            jetTangent = Offset(0.86f, -0.5f)
                            jetAlpha = (1f - exitP).coerceIn(0f, 1f)
                        }
                    }
                    val angleDeg = (atan2(jetTangent.y.toDouble(), jetTangent.x.toDouble()) * 180.0 / PI).toFloat()
                    drawFighterJet(
                        cx = jetPos.x,
                        cy = jetPos.y,
                        scaleFactor = 1.65f * density,
                        headingDeg = angleDeg,
                        flicker = 0.75f + 0.25f * sin(t * 140f),
                        alpha = jetAlpha
                    )
                }
            }

            // ── ACT 3: Beneath the drawn logo: "موج البرق" + "تم النشر" ──
            if (labelProgress > 0f) {
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(top = 240.dp)
                        .alpha(labelAlpha)
                        .scale(labelScale),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "موج البرق",
                        color = Color.White,
                        fontFamily = Cairo,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 26.sp,
                        style = androidx.compose.ui.text.TextStyle(
                            shadow = Shadow(
                                color = primary.copy(alpha = 0.8f),
                                blurRadius = 22f
                            )
                        )
                    )
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xE60B2A22))
                            .border(1.2.dp, Color(0xFF10B981), RoundedCornerShape(50))
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            "تم النشر",
                            color = Color(0xFFD1FAE5),
                            fontFamily = Cairo,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    if (CommentCelebration.snippet.isNotBlank()) {
                        Text(
                            "«${CommentCelebration.snippet}»",
                            color = Color(0xBBE2E8F0),
                            fontFamily = Tajawal,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 28.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawCarrierPigeon(
    cx: Float,
    cy: Float,
    scaleFactor: Float,
    headingDeg: Float,
    flipX: Boolean,
    flap: Float,
    alpha: Float,
    withLetter: Boolean
) {
    val body = Color(0xFFF1F5F9).copy(alpha = alpha)
    val wingDark = Color(0xFF94A3B8).copy(alpha = alpha)
    val accent = Color(0xFFCBD5E1).copy(alpha = alpha)
    val beak = Color(0xFFFF9F1C).copy(alpha = alpha)
    withTransform({
        rotate(headingDeg, Offset(cx, cy))
        if (flipX) scale(1f, -1f, Offset(cx, cy))
    }) {
        val u = scaleFactor
        // Tail feathers
        drawPath(
            Path().apply {
                moveTo(cx - 6 * u, cy)
                lineTo(cx - 13 * u, cy - 3.2f * u)
                lineTo(cx - 12 * u, cy + 0.5f * u)
                lineTo(cx - 13 * u, cy + 3.8f * u)
                close()
            },
            wingDark
        )
        // Lower body
        drawOval(body, Offset(cx - 7.5f * u, cy - 3.6f * u), Size(14.5f * u, 8 * u))
        // Breast highlight
        drawOval(accent, Offset(cx - 2 * u, cy - 2.5f * u), Size(8 * u, 5.5f * u))
        // Head
        drawCircle(body, 3.4f * u, Offset(cx + 7.2f * u, cy - 3.1f * u))
        // Beak
        drawPath(
            Path().apply {
                moveTo(cx + 10.1f * u, cy - 3.8f * u)
                lineTo(cx + 13.6f * u, cy - 2.7f * u)
                lineTo(cx + 10.1f * u, cy - 1.7f * u)
                close()
            },
            beak
        )
        // Eye
        drawCircle(Color(0xFF0F172A).copy(alpha = alpha), 0.75f * u, Offset(cx + 8.1f * u, cy - 3.6f * u))
        // Flapping wings (back + front feather arc)
        val wingHeight = (9.5f * flap) * u
        drawPath(
            Path().apply {
                moveTo(cx - 3.5f * u, cy - 1f * u)
                quadraticBezierTo(cx - 1f * u, cy - 1f * u - wingHeight - 3.5f * u, cx + 5.5f * u, cy - 1f * u)
                quadraticBezierTo(cx + 1f * u, cy + 1.5f * u, cx - 3.5f * u, cy - 1f * u)
                close()
            },
            wingDark
        )
        // Small sealed comment envelope carried in its beak
        if (withLetter) {
            val lx = cx + 11.2f * u
            val ly = cy - 1.4f * u
            drawRoundRect(
                color = Color(0xFFFFFBEB).copy(alpha = alpha),
                topLeft = Offset(lx, ly),
                size = Size(5.6f * u, 4.0f * u),
                cornerRadius = CornerRadius(0.8f * u, 0.8f * u)
            )
            drawPath(
                Path().apply {
                    moveTo(lx, ly)
                    lineTo(lx + 2.8f * u, ly + 2.1f * u)
                    lineTo(lx + 5.6f * u, ly)
                },
                color = Color(0xFF0EA5E9).copy(alpha = alpha),
                style = Stroke(width = 0.7f * u)
            )
        }
    }
}

private fun DrawScope.drawFighterJet(
    cx: Float,
    cy: Float,
    scaleFactor: Float,
    headingDeg: Float,
    flicker: Float,
    alpha: Float
) {
    val u = scaleFactor
    withTransform({
        rotate(headingDeg, Offset(cx, cy))
    }) {
        // Supersonic afterburner exhaust flame
        val flameLen = (10f + 5f * flicker) * u
        drawPath(
            Path().apply {
                moveTo(cx - 10 * u, cy - 1.6f * u)
                lineTo(cx - 10 * u - flameLen, cy)
                lineTo(cx - 10 * u, cy + 1.6f * u)
                close()
            },
            Color(0xFFFF7A1A).copy(alpha = alpha * 0.9f)
        )
        drawPath(
            Path().apply {
                moveTo(cx - 10 * u, cy - 0.9f * u)
                lineTo(cx - 10 * u - flameLen * 0.6f, cy)
                lineTo(cx - 10 * u, cy + 0.9f * u)
                close()
            },
            Color(0xFFFFF3B0).copy(alpha = alpha)
        )

        // Swept delta main wings
        drawPath(
            Path().apply {
                moveTo(cx + 3 * u, cy)
                lineTo(cx - 7.5f * u, cy - 11.5f * u)
                lineTo(cx - 10 * u, cy - 11.5f * u)
                lineTo(cx - 8.5f * u, cy)
                lineTo(cx - 10 * u, cy + 11.5f * u)
                lineTo(cx - 7.5f * u, cy + 11.5f * u)
                close()
            },
            Color(0xFF94A3B8).copy(alpha = alpha)
        )

        // Tail stabilizers
        drawPath(
            Path().apply {
                moveTo(cx - 7 * u, cy)
                lineTo(cx - 12 * u, cy - 5.2f * u)
                lineTo(cx - 13 * u, cy - 5.2f * u)
                lineTo(cx - 10.5f * u, cy)
                lineTo(cx - 13 * u, cy + 5.2f * u)
                lineTo(cx - 12 * u, cy + 5.2f * u)
                close()
            },
            Color(0xFF64748B).copy(alpha = alpha)
        )

        // Sleek supersonic fuselage
        drawPath(
            Path().apply {
                moveTo(cx + 14 * u, cy)
                lineTo(cx + 5 * u, cy - 2.3f * u)
                lineTo(cx - 10.5f * u, cy - 1.9f * u)
                lineTo(cx - 10.5f * u, cy + 1.9f * u)
                lineTo(cx + 5 * u, cy + 2.3f * u)
                close()
            },
            Color(0xFFF1F5F9).copy(alpha = alpha)
        )

        // Cyan-gold cockpit canopy
        drawOval(
            color = Color(0xFF38BDF8).copy(alpha = alpha),
            topLeft = Offset(cx + 2 * u, cy - 1.3f * u),
            size = Size(6.2f * u, 2.6f * u)
        )
    }
}
