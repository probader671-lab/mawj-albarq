package com.mawjalbarq.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

enum class AppPermissionKind {
    NOTIFICATIONS,
    CAMERA,
    MEDIA_LIBRARY
}

internal data class PendingPrompt(
    val kind: AppPermissionKind,
    val onProceed: () -> Unit
)

/**
 * Coordinates realistic native pre-permission prompts across notifications, camera capture, and media selection
 * so the user always sees a crisp, intentional "السماح" sheet before OS permission/intents fire.
 */
object PermissionHub {
    private const val PREFS = "mawj_permissions_ui"
    private const val KEY_NOTIF_SEEN = "notif_prompt_seen"
    private const val KEY_NOTIF_OS_ASKED = "notif_os_asked"
    private const val KEY_CAM_ACK = "cam_prompt_ack"
    private const val KEY_MEDIA_ACK = "media_prompt_ack"

    private var activePrompt by mutableStateOf<PendingPrompt?>(null)
    var notifGrantVersion by mutableIntStateOf(0)
        private set

    fun hasNotificationPermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun shouldAutoPromptNotifications(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33 || hasNotificationPermission(ctx)) return false
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return !sp.getBoolean(KEY_NOTIF_SEEN, false)
    }

    fun markNotificationsPromptSeen(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_NOTIF_SEEN, true).apply()
    }

    fun wasOsNotifAsked(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_NOTIF_OS_ASKED, false)

    fun markOsNotifAsked(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_NOTIF_OS_ASKED, true).apply()
    }

    fun notifyPermissionUpdated() {
        notifGrantVersion++
    }

    fun requestNotifications(ctx: Context, forcePrompt: Boolean = false, onGranted: () -> Unit = {}) {
        if (hasNotificationPermission(ctx)) {
            onGranted()
            return
        }
        if (!forcePrompt && !shouldAutoPromptNotifications(ctx)) return
        markNotificationsPromptSeen(ctx)
        activePrompt = PendingPrompt(AppPermissionKind.NOTIFICATIONS, onGranted)
    }

    fun requestCamera(ctx: Context, onProceed: () -> Unit) {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (sp.getBoolean(KEY_CAM_ACK, false)) {
            onProceed()
            return
        }
        activePrompt = PendingPrompt(AppPermissionKind.CAMERA) {
            sp.edit().putBoolean(KEY_CAM_ACK, true).apply()
            onProceed()
        }
    }

    fun requestMediaLibrary(ctx: Context, onProceed: () -> Unit) {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (sp.getBoolean(KEY_MEDIA_ACK, false)) {
            onProceed()
            return
        }
        activePrompt = PendingPrompt(AppPermissionKind.MEDIA_LIBRARY) {
            sp.edit().putBoolean(KEY_MEDIA_ACK, true).apply()
            onProceed()
        }
    }

    fun dismiss() {
        activePrompt = null
    }

    internal fun current(): PendingPrompt? = activePrompt
}

@Composable
fun PermissionPromptHost() {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val pending = PermissionHub.current() ?: return

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        PermissionHub.markOsNotifAsked(ctx)
        PermissionHub.notifyPermissionUpdated()
        val cb = pending.onProceed
        PermissionHub.dismiss()
        if (granted) cb()
    }

    BackHandler { PermissionHub.dismiss() }
    val scrimInteraction = remember { MutableInteractionSource() }
    val cardInteraction = remember { MutableInteractionSource() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0x9E05070B))
            .clickable(interactionSource = scrimInteraction, indication = null) { PermissionHub.dismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .clickable(interactionSource = cardInteraction, indication = null) {}
        ) {
            RealisticPermissionSheet(
                kind = pending.kind,
                onAllow = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    when (pending.kind) {
                        AppPermissionKind.NOTIFICATIONS -> {
                            if (Build.VERSION.SDK_INT >= 33 && !PermissionHub.hasNotificationPermission(ctx)) {
                                val act = ctx as? android.app.Activity
                                val permanentlyDenied = PermissionHub.wasOsNotifAsked(ctx) &&
                                    act != null &&
                                    !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(
                                        act,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    )
                                if (permanentlyDenied) {
                                    PermissionHub.dismiss()
                                    openAppNotificationSettings(ctx)
                                } else {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            } else {
                                PermissionHub.notifyPermissionUpdated()
                                val cb = pending.onProceed
                                PermissionHub.dismiss()
                                cb()
                            }
                        }
                        AppPermissionKind.CAMERA,
                        AppPermissionKind.MEDIA_LIBRARY -> {
                            val cb = pending.onProceed
                            PermissionHub.dismiss()
                            cb()
                        }
                    }
                },
                onDismiss = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    PermissionHub.dismiss()
                }
            )
        }
    }
}

fun openAppNotificationSettings(ctx: Context) {
    val intent = if (Build.VERSION.SDK_INT >= 26) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
        }
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", ctx.packageName, null)
        }
    }
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(intent) }
}

private data class PermissionCopy(
    val eyebrow: String,
    val title: String,
    val subtitle: String,
    val allowLabel: String,
    val icon: ImageVector
)

@Composable
private fun RealisticPermissionSheet(
    kind: AppPermissionKind,
    onAllow: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = Pal.isDark
    val sheetBg = if (isDark) Color(0xFF12161E) else Color(0xFFFFFFFF)
    val panelBg = if (isDark) Color(0xFF1A202C) else Color(0xFFF4F6FA)
    val borderCol = if (isDark) Color(0x26FFFFFF) else Color(0x180F172A)
    val subColor = if (isDark) Color(0xFF9EA9BC) else Color(0xFF475569)
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary

    val copy = remember(kind) {
        when (kind) {
            AppPermissionKind.NOTIFICATIONS -> PermissionCopy(
                eyebrow = "التنبيهات",
                title = "تفعيل الإشعارات",
                subtitle = "توصلك تنبيهات الإعجابات والتعليقات والمقاطع الجديدة فور نشرها.",
                allowLabel = "سماح",
                icon = Icons.Filled.Notifications
            )
            AppPermissionKind.CAMERA -> PermissionCopy(
                eyebrow = "الكاميرا",
                title = "استخدام الكاميرا",
                subtitle = "لتصوير مقاطعك ونشرها مباشرة داخل موج البرق.",
                allowLabel = "فتح الكاميرا",
                icon = Icons.Filled.CameraAlt
            )
            AppPermissionKind.MEDIA_LIBRARY -> PermissionCopy(
                eyebrow = "المعرض",
                title = "اختيار فيديو أو صورة",
                subtitle = "افتح معرض جهازك لاختيار المقطع أو الصورة التي تريد نشرها.",
                allowLabel = "فتح المعرض",
                icon = Icons.Filled.PhotoLibrary
            )
        }
    }

    val allowInteraction = remember { MutableInteractionSource() }
    val allowPressed by allowInteraction.collectIsPressedAsState()
    val allowScale by animateFloatAsState(
        targetValue = if (allowPressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 520f),
        label = "allowScale"
    )

    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderCol, sheetShape),
        shape = sheetShape,
        color = sheetBg,
        shadowElevation = 12.dp
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(top = 12.dp, bottom = 20.dp)
        ) {
            // Standard bottom-sheet grab handle
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(borderCol.copy(alpha = 0.45f))
            )

            Spacer(Modifier.height(18.dp))

            // Native header row with icon + eyebrow + title
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(primary.copy(alpha = 0.14f))
                        .border(1.dp, primary.copy(alpha = 0.28f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(copy.icon, contentDescription = null, tint = primary, modifier = Modifier.size(23.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = copy.eyebrow,
                        color = primary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = Cairo
                    )
                    Text(
                        text = copy.title,
                        color = Ink,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = Cairo
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Clean realistic architectural preview matching the requested capability
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(panelBg)
                    .border(0.75.dp, borderCol, RoundedCornerShape(16.dp))
                    .padding(14.dp)
            ) {
                when (kind) {
                    AppPermissionKind.NOTIFICATIONS -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(R.drawable.logo_mark),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("موج البرق", color = Ink, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                                    Text("الآن", color = subColor, fontSize = 11.sp, fontFamily = Tajawal)
                                }
                                Text(
                                    "أعجب خالد بمقطعك الجديد وعلّق عليه",
                                    color = subColor,
                                    fontSize = 12.sp,
                                    fontFamily = Tajawal,
                                    maxLines = 1
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(primary.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(primary))
                            }
                        }
                    }
                    AppPermissionKind.CAMERA -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ViewfinderMiniSketch(primary = primary, ink = Ink)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("تصوير فيديو مباشر", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                                Text("ابدأ التسجيل وانتقل للنشر فوراً", color = subColor, fontSize = 12.sp, fontFamily = Tajawal)
                            }
                        }
                    }
                    AppPermissionKind.MEDIA_LIBRARY -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MediaStackSketch(primary = primary, ink = Ink)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("معرض الصور والفيديو", color = Ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo)
                                Text("اختر المقطع الذي تود مشاركته", color = subColor, fontSize = 12.sp, fontFamily = Tajawal)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = copy.subtitle,
                color = subColor,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                fontFamily = Tajawal,
                textAlign = TextAlign.Start
            )

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = borderCol)
            Spacer(Modifier.height(14.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("permission_later_button")
                ) {
                    Text("لاحقاً", color = subColor, fontSize = 14.sp, fontWeight = FontWeight.Medium, fontFamily = Cairo)
                }

                Button(
                    onClick = onAllow,
                    interactionSource = allowInteraction,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = primary, contentColor = onPrimary),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .scale(allowScale)
                        .testTag("permission_allow_button")
                ) {
                    Text(
                        text = copy.allowLabel,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = Cairo
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewfinderMiniSketch(primary: Color, ink: Color) {
    Canvas(Modifier.size(44.dp)) {
        val w = size.width
        val h = size.height
        val b = w * 0.24f
        val stroke = 2.2.dp.toPx()
        // Corner viewfinder brackets
        val lineCol = ink.copy(alpha = 0.65f)
        drawLine(lineCol, Offset(4f, 4f), Offset(4f + b, 4f), stroke, StrokeCap.Round)
        drawLine(lineCol, Offset(4f, 4f), Offset(4f, 4f + b), stroke, StrokeCap.Round)
        drawLine(lineCol, Offset(w - 4f, 4f), Offset(w - 4f - b, 4f), stroke, StrokeCap.Round)
        drawLine(lineCol, Offset(w - 4f, 4f), Offset(w - 4f, 4f + b), stroke, StrokeCap.Round)
        drawLine(lineCol, Offset(4f, h - 4f), Offset(4f + b, h - 4f), stroke, StrokeCap.Round)
        drawLine(lineCol, Offset(4f, h - 4f), Offset(4f, h - 4f - b), stroke, StrokeCap.Round)
        drawLine(lineCol, Offset(w - 4f, h - 4f), Offset(w - 4f - b, h - 4f), stroke, StrokeCap.Round)
        drawLine(lineCol, Offset(w - 4f, h - 4f), Offset(w - 4f, h - 4f - b), stroke, StrokeCap.Round)
        drawCircle(primary, radius = w * 0.19f, style = Stroke(width = stroke))
        drawCircle(Color(0xFFFF3B5C), radius = 3.dp.toPx(), center = Offset(w * 0.78f, h * 0.24f))
    }
}

@Composable
private fun MediaStackSketch(primary: Color, ink: Color) {
    Canvas(Modifier.size(44.dp)) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = ink.copy(alpha = 0.22f),
            topLeft = Offset(w * 0.24f, h * 0.12f),
            size = Size(w * 0.64f, h * 0.64f),
            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
            style = Stroke(width = 1.6.dp.toPx())
        )
        drawRoundRect(
            color = primary.copy(alpha = 0.20f),
            topLeft = Offset(w * 0.10f, h * 0.24f),
            size = Size(w * 0.66f, h * 0.64f),
            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx())
        )
        drawRoundRect(
            color = primary,
            topLeft = Offset(w * 0.10f, h * 0.24f),
            size = Size(w * 0.66f, h * 0.64f),
            cornerRadius = CornerRadius(7.dp.toPx(), 7.dp.toPx()),
            style = Stroke(width = 1.8.dp.toPx())
        )
    }
}
