package com.mawjalbarq.app
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File

private const val REL = "https://api.github.com/repos/probader671-lab/mawj-albarq/releases/tags/demo"
private const val APK = "https://github.com/probader671-lab/mawj-albarq/releases/download/demo/mawj-albarq.apk"

private suspend fun latest(): Pair<Int, String>? = withContext(Dispatchers.IO) {
    try {
        http.newCall(Request.Builder().url(REL).build()).execute().use {
            if (it.code != 200) return@use null
            val j = JSONObject(it.body!!.string())
            val code = Regex("versionCode=(\\d+)").find(j.optString("body"))?.groupValues?.get(1)?.toIntOrNull() ?: return@use null
            code to APK
        }
    } catch (e: Exception) { null }
}

private suspend fun download(ctx: android.content.Context, url: String, onProgress: (Float) -> Unit): File? = withContext(Dispatchers.IO) {
    try {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = File(dir, "mawj-albarq.apk")
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (r.code != 200) return@use null
            val total = r.body!!.contentLength()
            r.body!!.byteStream().use { i -> f.outputStream().use { o ->
                val buf = ByteArray(65536); var done = 0L
                while (true) { val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); done += n
                    if (total > 0) onProgress(done.toFloat() / total) }
            } }
            // integrity: a cut-off download must never reach the installer (Android also checks the signing key on install)
            if (total > 0 && f.length() != total) { f.delete(); return@use null }
            f
        }
    } catch (e: Exception) { null }
}

@Suppress("DEPRECATION")
private fun isDebugSigned(ctx: android.content.Context): Boolean = try {
    val pkg = if (Build.VERSION.SDK_INT >= 28) {
        ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
            .signingInfo?.apkContentsSigners?.firstOrNull()
    } else {
        ctx.packageManager.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SIGNATURES)
            .signatures?.firstOrNull()
    }
    val cert = pkg?.let {
        java.security.cert.CertificateFactory.getInstance("X.509")
            .generateCertificate(it.toByteArray().inputStream()) as? java.security.cert.X509Certificate
    }
    cert?.subjectX500Principal?.name?.contains("Android Debug", ignoreCase = true) == true
} catch (_: Exception) { BuildConfig.DEBUG }

object UpdateState {
    val infoState = mutableStateOf<Pair<Int, String>?>(null)
    val latestState = mutableIntStateOf(0)
    var skipped by mutableStateOf(false)
    var fails by mutableIntStateOf(0)
    /** True while the forced update page is up: the app behind it is not composed, so nothing plays sound. */
    val blocking: Boolean get() = latestState.intValue > BuildConfig.VERSION_CODE && !skipped
}

/** Small line for the profile page: current version, and an update button when a newer one is published. */
@Composable
fun VersionLine() {
    val cur = BuildConfig.VERSION_CODE
    val lat = UpdateState.latestState.intValue
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        if (lat > cur) {
            Text("يتوفر تحديث: v$lat (نسختك v$cur)", fontSize = 12.sp, fontFamily = Cairo, color = MaterialTheme.colorScheme.primary)
            TextButton(onClick = { UpdateState.infoState.value = lat to APK }) { Text("تحديث", fontFamily = Cairo, fontSize = 12.sp) }
        } else {
            Text("الإصدار v$cur" + if (lat == cur) " - محدّث" else "", fontSize = 12.sp, fontFamily = Cairo, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun UpdatePrompt() {
    val ctx = LocalContext.current
    if (remember { isDebugSigned(ctx) }) return
    val scope = rememberCoroutineScope()
    var info by UpdateState.infoState
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var err by remember { mutableStateOf(false) }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME && !busy) scope.launch { latest()?.let { UpdateState.latestState.intValue = it.first; if (it.first > BuildConfig.VERSION_CODE) info = it } }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    // Forced update page: shown only when the live check succeeded and a newer build exists.
    // If the check fails or the network is down, nothing is shown and the app opens normally.
    // After two failed downloads the user gets a way in, so a full phone or a bad link never locks anyone out.
    val newCode = UpdateState.latestState.intValue
    if (newCode > BuildConfig.VERSION_CODE && !UpdateState.skipped) {
        val url = info?.second ?: APK
        androidx.compose.ui.window.Dialog(
            onDismissRequest = {},
            properties = androidx.compose.ui.window.DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    Modifier.fillMaxSize().padding(28.dp),
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("يتوفر تحديث جديد", fontFamily = Cairo, fontSize = 24.sp, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(10.dp))
                    Text("نسختك الحالية v${BuildConfig.VERSION_CODE} والنسخة الجديدة v$newCode", fontFamily = Cairo, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (err) "تعذر التنزيل، حاول مرة أخرى." else "يجب التحديث لمتابعة استخدام التطبيق. اضغط تحديث وسيبدأ التنزيل ثم التثبيت.",
                        fontFamily = Cairo, fontSize = 14.sp, color = if (err) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                    if (busy) { Spacer(Modifier.height(16.dp)); LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth()) }
                    Spacer(Modifier.height(22.dp))
                    Button(enabled = !busy, onClick = {
                        if (Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
                            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName)))
                            return@Button
                        }
                        busy = true; err = false
                        scope.launch {
                            val fresh = latest()
                            val f = download(ctx, fresh?.second ?: url) { progress = it }
                            busy = false
                            if (f == null) { err = true; UpdateState.fails++; return@launch }
                            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
                            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                            UpdateState.fails++
                        }
                    }) { Text("تحديث", fontFamily = Cairo) }
                    if (UpdateState.fails >= 2 && !busy) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { UpdateState.skipped = true }) { Text("المتابعة بدون تحديث الآن", fontFamily = Cairo) }
                    }
                }
            }
        }
    }
}
