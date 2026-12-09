package com.mawjalbarq.app

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeMute
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Shared state and hardware-key / gesture controller for the sleek side volume indicator.
 * Keeps volume feedback anchored neatly to the screen edge instead of blocking the center of the video.
 */
object VolumeHud {
    var activePlayers by mutableIntStateOf(0)
    var level by mutableFloatStateOf(0.7f)
    var appMuted by mutableStateOf(false)
    var visible by mutableStateOf(false)
    var tick by mutableIntStateOf(0)
    var unmutePulse by mutableIntStateOf(0)
    var toggleMutePulse by mutableIntStateOf(0)

    private var lastAppliedStep = -1

    fun readSystemFraction(ctx: Context): Float = try {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
            cur.toFloat() / max.toFloat()
        } else level
    } catch (_: Exception) {
        level
    }

    fun syncFromSystem(ctx: Context, playerMuted: Boolean = appMuted) {
        val frac = readSystemFraction(ctx)
        level = frac
        appMuted = playerMuted || frac <= 0f
        visible = true
        tick++
    }

    fun showMuteState(ctx: Context, isMuted: Boolean) {
        val frac = readSystemFraction(ctx)
        level = if (isMuted) frac else frac.coerceAtLeast(0.05f)
        appMuted = isMuted || frac <= 0f
        visible = true
        tick++
    }

    fun setFraction(ctx: Context, fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val targetStep = (clamped * max).roundToInt().coerceIn(0, max)
                if (targetStep != lastAppliedStep || am.getStreamVolume(AudioManager.STREAM_MUSIC) != targetStep) {
                    lastAppliedStep = targetStep
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, targetStep, 0)
                }
            }
        } catch (_: Exception) {}
        level = clamped
        if (clamped > 0.01f) {
            if (appMuted) unmutePulse++
            appMuted = false
        } else {
            appMuted = true
        }
        visible = true
        tick++
    }

    fun adjustByDelta(ctx: Context, deltaFraction: Float) {
        val base = if (appMuted) 0f else level
        setFraction(ctx, base + deltaFraction)
    }

    fun handleKeyEvent(ctx: Context, event: KeyEvent): Boolean {
        if (activePlayers <= 0) return false
        val code = event.keyCode
        if (code != KeyEvent.KEYCODE_VOLUME_UP &&
            code != KeyEvent.KEYCODE_VOLUME_DOWN &&
            code != KeyEvent.KEYCODE_VOLUME_MUTE
        ) {
            return false
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            try {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                if (am != null) {
                    val dir = when (code) {
                        KeyEvent.KEYCODE_VOLUME_UP -> AudioManager.ADJUST_RAISE
                        KeyEvent.KEYCODE_VOLUME_DOWN -> AudioManager.ADJUST_LOWER
                        else -> AudioManager.ADJUST_TOGGLE_MUTE
                    }
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, 0)
                    lastAppliedStep = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                }
            } catch (_: Exception) {}
            val sysFrac = readSystemFraction(ctx)
            if (code == KeyEvent.KEYCODE_VOLUME_UP && appMuted) {
                appMuted = false
                unmutePulse++
            }
            if (code == KeyEvent.KEYCODE_VOLUME_MUTE) {
                toggleMutePulse++
            }
            syncFromSystem(ctx, playerMuted = if (code == KeyEvent.KEYCODE_VOLUME_MUTE) !appMuted else (appMuted || sysFrac <= 0f))
        }
        return true
    }
}

/**
 * Edge-drag vertical gesture modifier for full-screen / portrait video surfaces.
 * Responds only when touching the physical right 24% edge of the surface so center taps and swipes stay unaffected.
 */
fun Modifier.rightEdgeVolumeDrag(
    ctx: Context,
    enabled: Boolean
): Modifier = if (!enabled) this else this.pointerInput(ctx, enabled) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val w = size.width.toFloat().coerceAtLeast(1f)
        if (down.position.x < w * 0.76f) return@awaitEachGesture
        val h = size.height.toFloat().coerceAtLeast(200f)
        var totalDy = 0f
        var started = false
        val touchSlop = viewConfiguration.touchSlop
        verticalDrag(down.id) { change ->
            val dy = change.positionChange().y
            totalDy += dy
            if (!started && abs(totalDy) > touchSlop) {
                started = true
                VolumeHud.syncFromSystem(ctx, VolumeHud.appMuted)
            }
            if (started) {
                change.consume()
                val sensitivity = (h * 0.55f).coerceAtLeast(180f)
                VolumeHud.adjustByDelta(ctx, -dy / sensitivity)
            }
        }
    }
}

@Composable
fun SideVolumeIndicator(
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onToggleMuteClick: (() -> Unit)? = null
) {
    val ctx = LocalContext.current
    LaunchedEffect(VolumeHud.tick) {
        if (VolumeHud.visible) {
            delay(1750)
            VolumeHud.visible = false
        }
    }

    val isMuted = VolumeHud.appMuted || VolumeHud.level <= 0.005f
    val targetFrac = if (isMuted) 0f else VolumeHud.level.coerceIn(0f, 1f)
    val animatedFrac by animateFloatAsState(
        targetValue = targetFrac,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 560f),
        label = "volumeBarFrac"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (VolumeHud.visible) 1f else 0.85f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = 500f),
        label = "volumeIconScale"
    )

    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val mutedColor = Color(0xFFFF5C7A)
    val activeTopColor by animateColorAsState(
        targetValue = if (isMuted) mutedColor else primary,
        animationSpec = tween(180),
        label = "volTopColor"
    )
    val activeBottomColor by animateColorAsState(
        targetValue = if (isMuted) mutedColor.copy(alpha = 0.7f) else secondary,
        animationSpec = tween(180),
        label = "volBottomColor"
    )

    val trackHeight: Dp = if (compact) 82.dp else 118.dp
    val pct = (targetFrac * 100f).roundToInt().coerceIn(0, 100)

    AnimatedVisibility(
        visible = VolumeHud.visible,
        enter = fadeIn(tween(140)) +
            slideInHorizontally(spring(dampingRatio = 0.78f, stiffness = 520f)) { it / 2 } +
            scaleIn(initialScale = 0.92f, animationSpec = tween(140)),
        exit = fadeOut(tween(240)) +
            slideOutHorizontally(tween(220)) { it / 3 } +
            scaleOut(targetScale = 0.94f, animationSpec = tween(220)),
        modifier = modifier.testTag("side_volume_indicator")
    ) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .width(46.dp)
                .shadow(14.dp, shape, ambientColor = primary.copy(alpha = 0.25f), spotColor = primary.copy(alpha = 0.35f))
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xDF141C29), Color(0xD60A0E16))
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            activeTopColor.copy(alpha = 0.65f),
                            Color(0x28FFFFFF),
                            activeBottomColor.copy(alpha = 0.35f)
                        )
                    ),
                    shape = shape
                )
                .pointerInput(ctx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val h = size.height.toFloat().coerceAtLeast(120f)
                        verticalDrag(down.id) { change ->
                            change.consume()
                            val dy = change.positionChange().y
                            VolumeHud.adjustByDelta(ctx, -dy / (h * 0.78f))
                        }
                    }
                }
                .padding(vertical = if (compact) 8.dp else 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = if (isMuted) "0%" else "$pct%",
                    color = if (isMuted) mutedColor else Color.White,
                    fontSize = if (compact) 9.5.sp else 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = Cairo,
                    maxLines = 1
                )
            }

            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(trackHeight),
                contentAlignment = Alignment.BottomCenter
            ) {
                Canvas(modifier = Modifier.fillMaxHeight().fillMaxWidth()) {
                    val barW = 6.dp.toPx()
                    val left = (size.width - barW) / 2f
                    val radius = CornerRadius(barW / 2f, barW / 2f)

                    // Base track
                    drawRoundRect(
                        color = Color(0x2BFFFFFF),
                        topLeft = Offset(left, 0f),
                        size = Size(barW, size.height),
                        cornerRadius = radius
                    )

                    // Subtle quarter tick marks on the track
                    for (i in 1..3) {
                        val ty = size.height * (i / 4f)
                        drawLine(
                            color = Color(0x33FFFFFF),
                            start = Offset(left + 1.dp.toPx(), ty),
                            end = Offset(left + barW - 1.dp.toPx(), ty),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    // Active gradient fill + glowing tip
                    val fillH = (size.height * animatedFrac).coerceIn(0f, size.height)
                    if (fillH > 1f) {
                        val topY = size.height - fillH
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(activeTopColor, activeBottomColor),
                                startY = topY,
                                endY = size.height
                            ),
                            topLeft = Offset(left, topY),
                            size = Size(barW, fillH),
                            cornerRadius = radius
                        )
                        val tipCenter = Offset(size.width / 2f, (topY + barW / 2f).coerceAtMost(size.height - barW / 2f))
                        drawCircle(
                            color = activeTopColor.copy(alpha = 0.45f),
                            radius = 6.5.dp.toPx(),
                            center = tipCenter
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 3.2.dp.toPx(),
                            center = tipCenter
                        )
                    }
                }
            }

            val icon = when {
                isMuted -> Icons.Filled.VolumeOff
                targetFrac < 0.28f -> Icons.Filled.VolumeMute
                targetFrac < 0.65f -> Icons.Filled.VolumeDown
                else -> Icons.Filled.VolumeUp
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(activeTopColor.copy(alpha = 0.16f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = onToggleMuteClick != null
                    ) { onToggleMuteClick?.invoke() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = if (isMuted) "صوت مكتوم" else "مستوى الصوت $pct%",
                    tint = if (isMuted) mutedColor else Color.White,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer {
                            scaleX = iconScale
                            scaleY = iconScale
                        }
                )
            }
        }
    }
}
