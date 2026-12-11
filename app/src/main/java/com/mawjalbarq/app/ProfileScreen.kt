package com.mawjalbarq.app
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(prefs: ThemePrefs, onOpenFeed: () -> Unit = {}, onSuggestions: () -> Unit = {}, onGoUpload: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    if (!App.loggedIn) {
        AuthPortalScreen(prefs = prefs, onSuggestions = onSuggestions)
        return
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 6.dp).padding(top = 12.dp).padding(bottom = 100.dp)) {
        var settings by remember { mutableStateOf(false) }
        var quranOpen by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("حسابي", color = Ink, fontSize = 24.sp, fontFamily = Cairo, modifier = Modifier.weight(1f))
            IconButton(onClick = { settings = true }) { Icon(Icons.Filled.Settings, "الإعدادات", tint = Ink) }
        }
        if (settings) SettingsSheet(prefs) { settings = false }
        Spacer(Modifier.height(16.dp))
        var me by remember { mutableStateOf<ProfileData?>(App.userId?.let { ProfileCache.load(it) }) }
        var edit by remember { mutableStateOf(false) }
        val ctx0 = androidx.compose.ui.platform.LocalContext.current
        LaunchedEffect(App.userId) { me = App.userId?.let { loadProfile(it) } ?: me }
        me?.let { d ->
            ProfileHeader(d, isMe = true, onUpload = onGoUpload, onPlay = { vid ->
                val target = d.videos.firstOrNull { it.id == vid } ?: Feed.videos.firstOrNull { it.id == vid }
                if (target != null) Feed.open(target, onOpenFeed)
            }) {
                var savedOpen by remember { mutableStateOf(false) }
                var savedPosts by remember { mutableStateOf<List<Post>?>(null) }
                val savedIds = remember { mutableStateListOf<String>().apply { addAll(ctx0.getSharedPreferences("posts", android.content.Context.MODE_PRIVATE).getStringSet("saved", emptySet())!!) } }
                if (savedOpen) {
                    LaunchedEffect(Unit) { savedPosts = loadPosts() ?: emptyList() }
                    SavedPage(savedPosts, savedIds, { id ->
                        if (savedIds.contains(id)) savedIds.remove(id) else savedIds.add(id)
                        ctx0.getSharedPreferences("posts", android.content.Context.MODE_PRIVATE).edit().putStringSet("saved", savedIds.toSet()).apply()
                    }, { savedOpen = false }, { v -> savedOpen = false; Feed.minimizedVideo = null; Feed.activeVideo = v }, { savedOpen = false })
                }
                val isDark = Pal.isDark
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactProfileAction(
                        label = "تعديل الملف",
                        icon = Icons.Filled.Edit,
                        bg = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.10f),
                        border = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        iconTint = MaterialTheme.colorScheme.primary,
                        textColor = Ink,
                        testTagName = "profile_edit_button",
                        modifier = Modifier.weight(1f),
                        onClick = { edit = true }
                    )
                    CompactProfileAction(
                        label = "المحفوظات",
                        icon = Icons.Filled.Bookmark,
                        bg = MaterialTheme.colorScheme.secondary.copy(alpha = if (isDark) 0.14f else 0.10f),
                        border = MaterialTheme.colorScheme.secondary.copy(alpha = 0.36f),
                        iconTint = MaterialTheme.colorScheme.secondary,
                        textColor = Ink,
                        testTagName = "profile_saved_button",
                        modifier = Modifier.weight(1f),
                        onClick = { savedOpen = true }
                    )
                }
            }
            if (edit) EditProfileSheet(d) { ok -> edit = false; if (ok) scope.launch { me = App.userId?.let { loadProfile(it) } } }
        } ?: Text(App.name, color = MaterialTheme.colorScheme.primary, fontSize = 20.sp, fontFamily = Cairo)
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CompactProfileAction(
                label = "لوحة الاقتراحات",
                icon = Icons.Filled.Lightbulb,
                bg = LampYellow.copy(alpha = if (Pal.isDark) 0.13f else 0.16f),
                border = LampYellow.copy(alpha = if (Pal.isDark) 0.42f else 0.55f),
                iconTint = LampYellowInk,
                textColor = Ink,
                testTagName = "profile_suggestions_button",
                modifier = Modifier.weight(1f),
                onClick = onSuggestions
            )
            CompactProfileAction(
                label = "الدليل الشامل",
                icon = Icons.Filled.MenuBook,
                bg = MaterialTheme.colorScheme.primary.copy(alpha = if (Pal.isDark) 0.14f else 0.10f),
                border = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f),
                iconTint = MaterialTheme.colorScheme.primary,
                textColor = Ink,
                testTagName = "profile_complete_guide_button",
                modifier = Modifier.weight(1f),
                onClick = { OnboardingGuide.fullGuideOpen = true }
            )
        }
        CompactProfileAction(
            label = "تلاوة من القرآن",
            icon = Icons.Filled.PlayCircle,
            bg = MaterialTheme.colorScheme.primary.copy(alpha = if (Pal.isDark) 0.14f else 0.10f),
            border = MaterialTheme.colorScheme.primary.copy(alpha = 0.38f),
            iconTint = MaterialTheme.colorScheme.primary,
            textColor = Ink,
            testTagName = "profile_quran_button",
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(top = 7.dp),
            onClick = { quranOpen = true }
        )
        if (quranOpen) QuranPage(onClose = { quranOpen = false }, onPlay = { v ->
            quranOpen = false
            Feed.minimizedVideo = null
            Feed.activeVideo = v
        })
    }
}

@Composable
private fun CompactProfileAction(
    label: String,
    icon: ImageVector,
    bg: Color,
    border: Color,
    iconTint: Color,
    textColor: Color,
    testTagName: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(35.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(bg)
                .border(1.dp, border, RoundedCornerShape(10.dp))
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(icon, null, tint = iconTint, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                color = textColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = Cairo,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

object GoogleAuth {
    var enabled = false
    var start: (() -> Unit)? = null
}
