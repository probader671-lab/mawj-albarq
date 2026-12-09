package com.mawjalbarq.app

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Small text button + confirm dialog. Only ever composed for admins. */
@Composable
fun AdminConfirmButton(label: String, question: String, onConfirm: suspend () -> Boolean, onDone: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    TextButton(onClick = { ask = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
        Text(label, fontSize = 12.sp, fontFamily = Cairo, color = MaterialTheme.colorScheme.error)
    }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text(label, fontFamily = Cairo) },
        text = { Text(question, fontFamily = Cairo) },
        confirmButton = { TextButton(onClick = { ask = false; scope.launch { if (onConfirm()) onDone() else msg = "فشل التنفيذ" } }) { Text("تأكيد", fontFamily = Cairo) } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("إلغاء", fontFamily = Cairo) } }
    )
    msg?.let { m -> AlertDialog(onDismissRequest = { msg = null }, confirmButton = { TextButton(onClick = { msg = null }) { Text("حسناً") } }, text = { Text(m, fontFamily = Cairo) }) }
}

/** Confirm dialog for an admin action (no trigger button: opened from a menu or icon). */
@Composable
fun AdminConfirmDialog(label: String, question: String, onConfirm: suspend () -> Boolean, onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf<String?>(null) }
    if (msg == null) AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(label, fontFamily = Cairo) },
        text = { Text(question, fontFamily = Cairo) },
        confirmButton = { TextButton(onClick = { scope.launch { if (onConfirm()) { onDismiss(); onDone() } else msg = "فشل التنفيذ" } }) { Text("تأكيد", fontFamily = Cairo) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء", fontFamily = Cairo) } }
    )
    msg?.let { m -> AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onClick = onDismiss) { Text("حسناً") } }, text = { Text(m, fontFamily = Cairo) }) }
}

/** Ban dialog with a duration chosen by the admin (no trigger button). */
@Composable
fun AdminBanDialog(name: String, userId: String, reason: String, onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var days by remember { mutableIntStateOf(1) }
    var msg by remember { mutableStateOf<String?>(null) }
    if (msg == null) AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("حظر $name", fontFamily = Cairo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("اختر مدة الحظر (يشمل أجهزته):", fontFamily = Cairo)
                listOf(1 to "يوم واحد", 3 to "3 أيام", 7 to "أسبوع", 30 to "30 يوم", 0 to "دائم").forEach { (d, l) ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = days == d, onClick = { days = d })
                        Text(l, fontFamily = Cairo, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { scope.launch { if (AdminApi.banUser(userId, reason, days)) { onDismiss(); onDone() } else msg = "فشل التنفيذ" } }) { Text("حظر", fontFamily = Cairo, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء", fontFamily = Cairo) } }
    )
    msg?.let { m -> AlertDialog(onDismissRequest = onDismiss, confirmButton = { TextButton(onClick = onDismiss) { Text("حسناً") } }, text = { Text(m, fontFamily = Cairo) }) }
}

/** Admin actions for one video, grouped in one small shield icon with a menu. */
@Composable
fun AdminVideoBar(v: Video, onRemoved: () -> Unit) {
    if (!Notifs.isAdmin) return
    var menu by remember { mutableStateOf(false) }
    var action by remember { mutableIntStateOf(0) }
    val err = MaterialTheme.colorScheme.error
    Box {
        IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.AdminPanelSettings, "إدارة", tint = err)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("حظر الفيديو", fontFamily = Cairo, color = err) }, onClick = { menu = false; action = 1 })
            DropdownMenuItem(text = { Text("تقييد + إشعار", fontFamily = Cairo, color = err) }, onClick = { menu = false; action = 2 })
            if (v.userId.isNotBlank() && v.userId != App.userId)
                DropdownMenuItem(text = { Text("حظر الحساب", fontFamily = Cairo, color = err) }, onClick = { menu = false; action = 3 })
        }
    }
    when (action) {
        1 -> AdminConfirmDialog("حظر الفيديو", "إخفاء هذا الفيديو من التطبيق؟", { AdminApi.removeVideo(v.id, "admin") }, onRemoved) { action = 0 }
        2 -> AdminConfirmDialog("تقييد + إشعار", "تقييد هذا الفيديو وإبلاغ صاحبه (تم تقييد منشورك)؟", { AdminApi.restrictVideo(v.id, "مخالفة قواعد المحتوى") }, onRemoved) { action = 0 }
        3 -> AdminBanDialog(v.author, v.userId, "admin", onRemoved) { action = 0 }
    }
}

/** Actions for one comment: report flag (everyone, not on own comments) plus small delete and ban icons for admins. */
@Composable
fun AdminCommentBar(c: Comment, onDeleted: () -> Unit) {
    var action by remember { mutableIntStateOf(0) }
    val err = MaterialTheme.colorScheme.error
    val isAdmin = Notifs.isAdmin
    val canReport = c.userId != App.userId
    if (!isAdmin && !canReport) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        if (canReport) IconButton(onClick = { action = 3 }, modifier = Modifier.size(30.dp)) {
            Icon(Icons.Filled.Flag, "إبلاغ عن التعليق", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(17.dp))
        }
        if (isAdmin) {
            IconButton(onClick = { action = 1 }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Filled.DeleteOutline, "حذف التعليق", tint = err, modifier = Modifier.size(18.dp))
            }
            if (c.userId.isNotBlank() && c.userId != App.userId)
                IconButton(onClick = { action = 2 }, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Filled.Block, "حظر المعلّق", tint = err, modifier = Modifier.size(18.dp))
                }
        }
    }
    when (action) {
        1 -> AdminConfirmDialog("حذف التعليق", "حذف هذا التعليق؟", { AdminApi.deleteComment(c.id) }, onDeleted) { action = 0 }
        2 -> AdminBanDialog(c.author, c.userId, "admin: comment", onDeleted) { action = 0 }
        3 -> ReportSheet("comment", c.id) { action = 0 }
    }
}

/** Ban with a duration chosen by the admin. The banned person is shown the ban and how long it lasts. */
@Composable
fun AdminBanButton(label: String, name: String, userId: String, reason: String, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf(false) }
    var days by remember { mutableIntStateOf(1) }
    var msg by remember { mutableStateOf<String?>(null) }
    TextButton(onClick = { ask = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
        Text(label, fontSize = 12.sp, fontFamily = Cairo, color = MaterialTheme.colorScheme.error)
    }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false },
        title = { Text("حظر $name", fontFamily = Cairo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("اختر مدة الحظر (يشمل أجهزته):", fontFamily = Cairo)
                listOf(1 to "يوم واحد", 3 to "3 أيام", 7 to "أسبوع", 30 to "30 يوم", 0 to "دائم").forEach { (d, l) ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = days == d, onClick = { days = d })
                        Text(l, fontFamily = Cairo, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { ask = false; scope.launch { if (AdminApi.banUser(userId, reason, days)) onDone() else msg = "فشل التنفيذ" } }) { Text("حظر", fontFamily = Cairo, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { ask = false }) { Text("إلغاء", fontFamily = Cairo) } }
    )
    msg?.let { m -> AlertDialog(onDismissRequest = { msg = null }, confirmButton = { TextButton(onClick = { msg = null }) { Text("حسناً") } }, text = { Text(m, fontFamily = Cairo) }) }
}
