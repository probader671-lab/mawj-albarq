package com.mawjalbarq.app
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*

import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        syncPhoneStatusBar()
        App.init(applicationContext); Media.init(applicationContext); VcdnMode.init(applicationContext); ProfileCache.init(applicationContext); HomePrefs.init(applicationContext); NavPrefs.init(applicationContext); OnboardingGuide.init(applicationContext); GuideProgress.init(applicationContext)
        Feed.init(applicationContext)
        PushWorker.ensureChannel(applicationContext); PushWorker.schedule(applicationContext)
        handleNotifIntent(intent)
        val prefs = ThemePrefs(applicationContext)
        Theme.prefs = prefs
        setContent {
            MawjTheme(Accents[prefs.index]) {
                LaunchedEffect(Unit) { Feed.load() }
                AppRoot(prefs)
            }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotifIntent(intent)
    }
    private fun handleNotifIntent(i: Intent?) {
        val vid = i?.getStringExtra("open_video_id")?.takeIf { it.isNotBlank() } ?: return
        PendingNotifNav.videoId = vid
        i.removeExtra("open_video_id")
    }
    private fun syncPhoneStatusBar() {
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (Ui.inClips) ctrl.hide(WindowInsetsCompat.Type.statusBars())
        else ctrl.show(WindowInsetsCompat.Type.statusBars())
    }
    override fun onResume() {
        super.onResume()
        syncPhoneStatusBar()
        PermissionHub.notifyPermissionUpdated()
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) syncPhoneStatusBar()
    }
    override fun onStart() { super.onStart(); Fg.on = true }
    override fun onStop() { Fg.on = false; super.onStop() }
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (VolumeHud.handleKeyEvent(this, event)) return true
        return super.dispatchKeyEvent(event)
    }
}
