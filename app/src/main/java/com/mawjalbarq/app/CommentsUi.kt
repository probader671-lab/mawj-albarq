package com.mawjalbarq.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Login
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Coordinated header used across Clips, Posts, and Video Player comment sections. */
@Composable
fun CommentsHeaderBar(
    count: Int,
    darkSurface: Boolean,
    onClose: (() -> Unit)? = null,
    adminSlot: @Composable () -> Unit = {}
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val titleColor = if (darkSurface) Color.White else Ink
    val muted = if (darkSurface) Color(0xFFAAB4C4) else MaterialTheme.colorScheme.onSurfaceVariant

    Column {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(primary.copy(alpha = 0.24f), secondary.copy(alpha = 0.14f))
                        )
                    )
                    .border(0.9.dp, primary.copy(alpha = 0.40f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Forum, null, tint = primary, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "التعليقات",
                color = titleColor,
                fontSize = 17.5.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Cairo
            )
            Spacer(Modifier.width(8.dp))
            Text(
                count.toString(),
                color = primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = Cairo,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(primary.copy(alpha = 0.15f))
                    .border(0.75.dp, primary.copy(alpha = 0.30f), RoundedCornerShape(50))
                    .padding(horizontal = 10.dp, vertical = 2.dp)
            )
            Spacer(Modifier.weight(1f))
            adminSlot()
            if (onClose != null) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Filled.Close, "إغلاق", tint = muted)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            primary.copy(alpha = 0.45f),
                            secondary.copy(alpha = 0.35f),
                            Color.Transparent
                        )
                    )
                )
        )
    }
}

/** Coordinated comment card used uniformly across Clips, Posts, and FullPlayer. */
@Composable
fun FormattedCommentCard(
    c: Comment,
    darkSurface: Boolean,
    adminBar: @Composable () -> Unit = {}
) {
    val primary = MaterialTheme.colorScheme.primary
    val cardBg = if (darkSurface) Color(0xFF161F2D) else Color(0xFFF6F8FC)
    val cardBorder = if (darkSurface) Color(0x24FFFFFF) else Color(0x200F172A)
    val authorColor = if (darkSurface) Color(0xFFF8FAFC) else Ink
    val bodyColor = if (darkSurface) Color(0xFFE2E8F0) else Color(0xFF1E293B)
    val timeColor = if (darkSurface) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant
    val timeBg = if (darkSurface) Color(0x14FFFFFF) else Color(0x0D0F172A)

    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(0.85.dp, cardBorder, RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            Modifier
                .clip(CircleShape)
                .border(1.2.dp, primary.copy(alpha = 0.35f), CircleShape)
                .padding(1.5.dp)
        ) {
            Avatar(c.avatar, c.author, 36)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        c.author,
                        color = authorColor,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = Cairo,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (c.verified) VerifiedBadge(13)
                }
                if (c.at.isNotBlank()) {
                    Text(
                        c.at,
                        color = timeColor,
                        fontSize = 10.5.sp,
                        fontFamily = Tajawal,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(timeBg)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                c.text,
                color = bodyColor,
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
                fontFamily = Tajawal
            )
            adminBar()
        }
    }
}

/** Coordinated comment composer with current user avatar + pill field + PigeonSend button. */
@Composable
fun FormattedCommentComposer(
    text: String,
    onTextChange: (String) -> Unit,
    sending: Boolean,
    loggedIn: Boolean,
    darkSurface: Boolean,
    inputTag: String,
    sendTag: String,
    onNeedLogin: () -> Unit,
    onSend: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val fieldBg = if (darkSurface) Color(0xFF141C28) else Color(0xFFF3F6FB)
    val fieldBorder = if (text.isNotBlank()) primary.copy(alpha = 0.60f)
    else if (darkSurface) Color(0x28FFFFFF) else Color(0x260F172A)
    val textColor = if (darkSurface) Color.White else Ink
    val hintColor = if (darkSurface) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant

    if (!loggedIn) {
        OutlinedButton(
            onClick = onNeedLogin,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, primary.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).heightIn(min = 48.dp)
        ) {
            Icon(Icons.Filled.Login, null, tint = primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("سجّل الدخول للتعليق والمشاركة", color = textColor, fontFamily = Cairo, fontWeight = FontWeight.SemiBold)
        }
        return
    }

    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Avatar(App.avatar, App.name.ifBlank { "م" }, 34)
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(26.dp))
                .background(fieldBg)
                .border(1.dp, fieldBorder, RoundedCornerShape(26.dp))
                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f).padding(vertical = 7.dp)) {
                if (text.isEmpty()) {
                    Text(
                        "اكتب تعليقاً جميلاً...",
                        color = hintColor,
                        fontSize = 13.5.sp,
                        fontFamily = Cairo
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    maxLines = 3,
                    textStyle = TextStyle(color = textColor, fontSize = 13.5.sp, fontFamily = Cairo),
                    cursorBrush = SolidColor(primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (text.isNotBlank() && !sending) onSend() }),
                    modifier = Modifier.fillMaxWidth().testTag(inputTag)
                )
            }
            Spacer(Modifier.width(6.dp))
            val canSend = text.isNotBlank() && !sending
            IconButton(
                enabled = canSend,
                onClick = onSend,
                modifier = Modifier
                    .size(44.dp)
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(if (canSend) primary else if (darkSurface) Color(0x1CFFFFFF) else Color(0xFFE2E8F0))
                    .testTag(sendTag)
            ) {
                PigeonSend(
                    sending = sending,
                    tint = if (canSend) Color.Black else hintColor
                )
            }
        }
    }
}

@Composable
fun CommentsEmptyState(darkSurface: Boolean, modifier: Modifier = Modifier) {
    val titleColor = if (darkSurface) Color.White else Ink
    val subColor = if (darkSurface) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.fillMaxWidth().padding(vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.ChatBubbleOutline, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
        }
        Text("لا توجد تعليقات بعد", color = titleColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, fontFamily = Cairo)
        Text("كن أول من يشارك رأيه!", color = subColor, fontSize = 12.5.sp, fontFamily = Tajawal)
    }
}

@Composable
fun CommentsErrorState(darkSurface: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val subColor = if (darkSurface) Color(0xFF94A3B8) else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("تعذر تحميل التعليقات", color = subColor, fontFamily = Cairo)
        OutlinedButton(onClick = onRetry, shape = RoundedCornerShape(50)) {
            Text("إعادة المحاولة", fontFamily = Cairo)
        }
    }
}
