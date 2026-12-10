package com.mawjalbarq.app

import android.net.Uri
import android.view.LayoutInflater
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** Single-video player for a vertical (portrait) video opened outside the reels feed (profile, notification, admin preview, link).
 *  Portrait videos never play inside the landscape player; landscape ones keep using [FullPlayer]. */
@Composable
fun PortraitPlayer(v: Video, onClose: () -> Unit) {
    DarkLock()
    val ctx = LocalContext.current
    BackHandler { onClose() }
    var firstFrame by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    // Load failure: auto-retry once, then show an error with a manual retry instead of a black screen
    var failed by remember { mutableStateOf(false) }
    var retriedOnce by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var mp4Tried by remember { mutableStateOf(false) }
    val player = remember {
        MediaCache.setActivePlayback(Media.playUrl(v.url, v.duration), false, needsBandwidth = true)
        ExoPlayer.Builder(ctx)
            .setLoadControl(Media.playerLoadControl())
            .setTrackSelector(Media.adaptiveTrackSelector(ctx))
            .setMediaSourceFactory(DefaultMediaSourceFactory(MediaCache.factory(ctx)))
            .build()
            .apply {
                setAudioAttributes(Media.mediaAudioAttributes(), true)
                setHandleAudioBecomingNoisy(true)
                repeatMode = Player.REPEAT_MODE_ONE; playWhenReady = true
                setMediaItem(Media.buildItem(v)); prepare()
            }
    }
    // Leaving the app pauses the video so it does not keep playing in the background; coming back resumes it
    var pausedByLife by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE && !(v.isQuran && QuranPrefs.enabled(ctx))) {
                pausedByLife = player.playWhenReady
                player.playWhenReady = false
            }
            if (e == Lifecycle.Event.ON_RESUME && pausedByLife) {
                pausedByLife = false
                player.playWhenReady = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrame = true; failed = false; buffering = false
                MediaCache.setActivePlayback(
                    Media.playUrl(v.url, v.duration),
                    ready = true,
                    needsBandwidth = (player.bufferedPosition - player.currentPosition) < 8_000L
                )
            }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                val activeUrl = Media.playUrl(v.url, v.duration)
                val bufAhead = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0L)
                MediaCache.setActivePlayback(
                    activeUrl,
                    ready = firstFrame && state != Player.STATE_BUFFERING,
                    needsBandwidth = state == Player.STATE_BUFFERING || bufAhead < 8_000L
                )
            }
            override fun onPlayerError(error: PlaybackException) {
                val uri = player.currentMediaItem?.localConfiguration?.uri?.toString()
                val fallback = uri?.let { Media.mp4Url(it) }
                if (fallback != null && fallback != uri && !mp4Tried) {
                    mp4Tried = true
                    player.setMediaItem(Media.buildItem(v, fallback), true)
                    player.prepare()
                    player.playWhenReady = true
                } else if (!retriedOnce) {
                    retriedOnce = true
                    player.setMediaItem(Media.buildItem(v), true)
                    player.prepare()
                    player.playWhenReady = true
                } else {
                    failed = true; buffering = false
                    MediaCache.setActivePlayback(null, true)
                }
            }
        }
        player.addListener(l)
        VolumeHud.activePlayers++
        onDispose {
            MediaCache.setActivePlayback(null, true)
            VolumeHud.activePlayers = (VolumeHud.activePlayers - 1).coerceAtLeast(0)
            player.removeListener(l); player.clearVideoSurface(); player.release()
        }
    }
    LaunchedEffect(VolumeHud.unmutePulse) {
        if (VolumeHud.unmutePulse > 0 && muted) {
            muted = false
            player.volume = 1f
        }
    }
    LaunchedEffect(VolumeHud.toggleMutePulse) {
        if (VolumeHud.toggleMutePulse > 0) {
            muted = !muted
            player.volume = if (muted) 0f else 1f
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .rightEdgeVolumeDrag(ctx, enabled = true)
            .pointerInput(Unit) { detectTapGestures(onTap = { player.playWhenReady = !player.playWhenReady }) }
    ) {
        AndroidView(
            factory = { c ->
                (LayoutInflater.from(c).inflate(R.layout.player_texture_view, null, false) as PlayerView).apply {
                    useController = false; keepScreenOn = true
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    this.player = player
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.player = null }
        )
        if (!firstFrame) {
            VideoThumb(
                v = v,
                modifier = Modifier.fillMaxSize(),
                scale = androidx.compose.ui.layout.ContentScale.Fit,
                showFallbackIcon = false
            )
        }
        if (buffering && !failed) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        if (failed) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                androidx.compose.foundation.layout.Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.compose.material3.Text("تعذر تشغيل المقطع", color = Color.White)
                    androidx.compose.material3.TextButton(onClick = {
                        failed = false
                        retriedOnce = false
                        mp4Tried = false
                        buffering = true
                        MediaCache.setActivePlayback(Media.playUrl(v.url, v.duration), false)
                        player.setMediaItem(Media.buildItem(v), true)
                        player.prepare()
                        player.playWhenReady = true
                    }) { androidx.compose.material3.Text("إعادة المحاولة", color = Color.White) }
                }
            }
        }
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)) {
            Icon(Icons.Filled.Close, "إغلاق", tint = Color.White)
        }
        SideVolumeIndicator(
            modifier = Modifier
                .align(AbsoluteAlignment.CenterRight)
                .absolutePadding(right = 12.dp),
            onToggleMuteClick = {
                muted = !muted
                player.volume = if (muted) 0f else 1f
                VolumeHud.showMuteState(ctx, muted)
            }
        )
    }
}
