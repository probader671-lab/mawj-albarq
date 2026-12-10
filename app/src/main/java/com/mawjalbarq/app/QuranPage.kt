package com.mawjalbarq.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Plain page with the Quran recitation videos the app can already load (the Quran-flagged ones).
 * Tapping a video calls [onPlay]; the caller closes this page and opens the existing player.
 */
@Composable
fun QuranPage(onClose: () -> Unit, onPlay: (Video) -> Unit) {
    var videos by remember { mutableStateOf<List<Video>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        videos = null
        failed = false
        val res = Feed.fetchQuranVideos()
        failed = res == null
        videos = res.orEmpty()
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().testTag("quran_page")) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع", tint = Ink) }
                Text("تلاوة من القرآن", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = Cairo, modifier = Modifier.weight(1f))
            }
            val list = videos
            when {
                failed -> QuranEmpty(
                    title = "تعذر تحميل التلاوات الآن",
                    sub = "تحقق من الاتصال ثم حاول مرة أخرى",
                    action = "إعادة المحاولة",
                    onAction = { attempt++ }
                )
                list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
                list.isEmpty() -> QuranEmpty(
                    title = "لا توجد تلاوات حالياً",
                    sub = "ستظهر هنا مقاطع التلاوة عند توفرها في التطبيق"
                )
                else -> LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(list, key = { it.id }) { v ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                .clickable { onPlay(v) }.padding(8.dp)
                                .testTag("quran_item_${v.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.width(112.dp).aspectRatio(0.8f).clip(RoundedCornerShape(10.dp)).background(Color.Black)) {
                                VideoThumb(v, Modifier.fillMaxSize(), ContentScale.Crop)
                                Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(30.dp).clip(CircleShape).background(Color(0x66000000)))
                                if (v.duration > 0) Text(formatDuration(v.duration), color = Color.White, fontSize = 10.sp,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xB3000000)).padding(horizontal = 5.dp, vertical = 1.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(v.title.ifBlank { "تلاوة" }, color = Ink, fontFamily = Cairo, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Text(v.author, color = MaterialTheme.colorScheme.primary, fontFamily = Cairo, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${formatCount(v.views)} مشاهدة", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = Tajawal, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuranEmpty(title: String, sub: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.PlayCircle, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, color = Ink, fontFamily = Cairo, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = Tajawal, fontSize = 13.sp)
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onAction) { Text(action, color = MaterialTheme.colorScheme.primary, fontFamily = Cairo, fontWeight = FontWeight.SemiBold) }
        }
    }
}
