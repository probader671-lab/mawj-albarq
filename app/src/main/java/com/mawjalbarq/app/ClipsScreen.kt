package com.mawjalbarq.app

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.LayoutInflater
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private class ClipSlotState(val player: ExoPlayer) {
    var assignedId by mutableStateOf<String?>(null)
    var renderedId by mutableStateOf<String?>(null)
    var isBuffering by mutableStateOf(false)
    var isPlaying by mutableStateOf(false)
    var loadErr by mutableStateOf(false)
    var retriedId by mutableStateOf<String?>(null)
    var retryGen by mutableIntStateOf(0)
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ClipsScreen(
    onNeedLogin: () -> Unit,
    onExit: () -> Unit = {},
    onSuggestions: () -> Unit = {},
    onGoUpload: () -> Unit = {}
) {
    DarkLock()
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val videos = Feed.clips
    if (videos.isEmpty()) {
        if (Feed.loading) {
            ClipStageSkeleton()
        } else {
            val primaryCol = MaterialTheme.colorScheme.primary
            val secondaryCol = MaterialTheme.colorScheme.secondary
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xFF101B33), Color(0xFF0A1124))
                        )
                    )
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                val cardShape = RoundedCornerShape(24.dp)
                Column(
                    Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(Color(0xFF192848))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    primaryCol.copy(alpha = 0.14f),
                                    Color.Transparent,
                                    secondaryCol.copy(alpha = 0.12f)
                                )
                            )
                        )
                        .border(
                            1.dp,
                            Brush.linearGradient(listOf(primaryCol.copy(alpha = 0.45f), secondaryCol.copy(alpha = 0.38f))),
                            cardShape
                        )
                        .padding(horizontal = 24.dp, vertical = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(primaryCol, secondaryCol))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            if (Feed.error) Icons.Filled.WifiOff else Icons.Filled.PlayCircle,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    Text(
                        if (Feed.error) "تعذر تحميل المقاطع" else "لا توجد مقاطع قصيرة بعد",
                        color = Color(0xFFF4F7FD),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = Cairo,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        if (Feed.error) "تحقق من اتصالك بالإنترنت ثم حاول مرة أخرى" else "ارفع أول مقطع قصير ليظهر هنا ويشاهده الجميع فوراً",
                        color = Color(0xFFB5C5E0),
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        fontFamily = Tajawal,
                        textAlign = TextAlign.Center
                    )
                    if (!Feed.error) {
                        Box(
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Brush.horizontalGradient(listOf(primaryCol, secondaryCol)))
                                .clickable { onGoUpload() }
                                .padding(horizontal = 24.dp, vertical = 12.dp)
                                .testTag("clips_empty_upload_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.ArrowUpward, null, tint = Color.White, modifier = Modifier.size(19.dp))
                                Text("ارفع أول مقطع", color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { scope.launch { Feed.load() } },
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, Color(0x455E84C4)),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.Refresh, null, tint = Color(0xFFF4F7FD), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("إعادة المحاولة", color = Color(0xFFF4F7FD), fontFamily = Cairo)
                    }
                }
            }
        }
        return
    }

    // Entering from a Home tap: Feed.jumpTo holds an index into Feed.videos. Map it into Feed.clips
    // so the pager lands directly on the tapped clip without an out-of-range page or double load.
    val startPage = remember {
        val j = Feed.jumpTo
        val tv = if (j != null) Feed.videos.getOrNull(j) else null
        val mapped = if (tv != null) videos.indexOfFirst { it.id == tv.id } else -1
        if (mapped >= 0) {
            Feed.jumpTo = null
            mapped
        } else 0
    }
    val pager = rememberPagerState(initialPage = startPage) { videos.size }
    val slots = remember {
        Array(2) {
            ClipSlotState(
                ExoPlayer.Builder(ctx)
                    .setLoadControl(Media.clipsLoadControl())
                    .setTrackSelector(Media.adaptiveTrackSelector(ctx))
                    .setMediaSourceFactory(DefaultMediaSourceFactory(MediaCache.factory(ctx)))
                    .build()
                    .apply {
                        setAudioAttributes(Media.mediaAudioAttributes(), true)
                        setHandleAudioBecomingNoisy(true)
                        repeatMode = Player.REPEAT_MODE_ONE
                        playWhenReady = false
                    }
            )
        }
    }

    val cur = pager.currentPage.coerceIn(0, (videos.size - 1).coerceAtLeast(0))
    val settled = pager.settledPage.coerceIn(0, (videos.size - 1).coerceAtLeast(0))
    val curId = videos[cur].id
    val curState = rememberUpdatedState(cur)
    val activeSlot = slots[cur and 1]
    val activePlayer = activeSlot.player

    DisposableEffect(Unit) {
        val listeners = Array(2) { idx ->
            val s = slots[idx]
            val p = s.player
            val listener = object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (mediaItem?.mediaId != s.renderedId) {
                        s.renderedId = null
                    }
                }
                override fun onRenderedFirstFrame() {
                    val mid = p.currentMediaItem?.mediaId
                    if (mid != null && mid == s.assignedId) {
                        s.renderedId = mid
                        s.loadErr = false
                        s.isBuffering = false
                    }
                }
                override fun onIsPlayingChanged(playing: Boolean) {
                    s.isPlaying = playing
                    val mid = p.currentMediaItem?.mediaId
                    if (playing && mid != null && mid == s.assignedId && p.currentPosition > 0L) {
                        s.renderedId = mid
                        s.loadErr = false
                    }
                }
                override fun onPlaybackStateChanged(state: Int) {
                    s.isBuffering = state == Player.STATE_BUFFERING
                    if (idx == (curState.value and 1)) {
                        val activeUrl = p.currentMediaItem?.localConfiguration?.uri?.toString()
                        val bufAhead = (p.bufferedPosition - p.currentPosition).coerceAtLeast(0L)
                        MediaCache.setActivePlayback(
                            activeUrl,
                            ready = s.renderedId == s.assignedId && state != Player.STATE_BUFFERING,
                            needsBandwidth = state == Player.STATE_BUFFERING || bufAhead < 8_000L
                        )
                    }
                }
                override fun onPlayerError(error: PlaybackException) {
                    val isActive = idx == (curState.value and 1)
                    val curMi = p.currentMediaItem
                    val uri = curMi?.localConfiguration?.uri?.toString()
                    val fallback = uri?.let { Media.mp4Url(it) }
                    if (isActive && fallback != null && fallback != uri) {
                        p.setMediaItem(
                            MediaItem.Builder().setMediaId(curMi.mediaId).setUri(fallback).build()
                        )
                        p.prepare()
                        return
                    }
                    if (isActive) {
                        val cid = curMi?.mediaId ?: s.assignedId
                        if (s.retriedId != cid) {
                            s.retriedId = cid
                            s.loadErr = false
                            if (curMi != null) p.setMediaItem(curMi, true)
                            p.prepare()
                        } else {
                            s.loadErr = true
                            s.isBuffering = false
                        }
                    } else {
                        // Standby pre-decode failure stays silent; primary activation will prepare cleanly if visited
                        s.isBuffering = false
                        s.assignedId = null
                        s.renderedId = null
                    }
                }
            }
            p.addListener(listener)
            listener
        }
        onDispose {
            MediaCache.setActivePlayback(null, true)
            for (idx in 0..1) {
                val p = slots[idx].player
                p.removeListener(listeners[idx])
                p.clearVideoSurface()
                QuranBg.release(ctx, p)
                p.release()
            }
        }
    }

    var userPaused by remember(curId) { mutableStateOf(false) }
    var pausedByLife by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            val p = slots[curState.value and 1].player
            if (e == Lifecycle.Event.ON_PAUSE && !(videos.getOrNull(curState.value)?.isQuran == true && QuranPrefs.enabled(ctx))) {
                pausedByLife = p.playWhenReady
                p.playWhenReady = false
                slots[1 - (curState.value and 1)].player.playWhenReady = false
            }
            if (e == Lifecycle.Event.ON_RESUME && pausedByLife) {
                pausedByLife = false
                if (Feed.activeVideo == null && !userPaused) p.playWhenReady = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(Feed.activeVideo) {
        if (Feed.activeVideo != null) {
            slots[0].player.playWhenReady = false
            slots[1].player.playWhenReady = false
        } else {
            val p = slots[curState.value and 1].player
            p.playWhenReady = !userPaused
        }
    }

    LaunchedEffect(Feed.jumpTo) {
        Feed.jumpTo?.let { j ->
            val tv = Feed.videos.getOrNull(j)
            Feed.jumpTo = null
            if (tv != null) {
                val k = videos.indexOfFirst { it.id == tv.id }
                if (k >= 0) pager.scrollToPage(k) else Feed.activeVideo = tv
            }
        }
    }

    var speed by remember { mutableFloatStateOf(1f) }
    var uiStyle by remember { mutableStateOf(ClipStylePrefs.load(ctx)) }
    var hidden by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var fillZoom by remember { mutableStateOf(true) }

    val clipsStageActive = Feed.activeVideo == null
    DisposableEffect(clipsStageActive) {
        if (clipsStageActive) {
            VolumeHud.activePlayers++
            onDispose { VolumeHud.activePlayers = (VolumeHud.activePlayers - 1).coerceAtLeast(0) }
        } else onDispose {}
    }
    LaunchedEffect(VolumeHud.unmutePulse) {
        if (VolumeHud.unmutePulse > 0 && muted && Feed.activeVideo == null) {
            muted = false
            slots[curState.value and 1].player.volume = 1f
        }
    }
    LaunchedEffect(VolumeHud.toggleMutePulse) {
        if (VolumeHud.toggleMutePulse > 0 && Feed.activeVideo == null) {
            muted = !muted
            slots[curState.value and 1].player.volume = if (muted) 0f else 1f
        }
    }

    fun cycleStyle() {
        val next = uiStyle.next()
        uiStyle = next
        hidden = false
        ClipStylePrefs.save(ctx, next)
    }

    val tracker = remember { Reco.Tracker() }
    DisposableEffect(Unit) { onDispose { tracker.stop() } }
    LaunchedEffect(curId) { Watch.save(ctx, curId); tracker.switchTo(videos.getOrNull(cur)) }

    // Activate the current clip on its slot immediately (reusing pre-decoded standby whenever already prepared)
    LaunchedEffect(curId) {
        val v = videos[cur]
        val other = slots[1 - (cur and 1)]
        other.player.playWhenReady = false
        other.player.volume = 0f

        val curItem = Media.buildItem(v)
        MediaCache.setActivePlayback(Media.playUrl(v.url, v.duration), activeSlot.renderedId == v.id)
        if (activeSlot.assignedId != v.id) {
            activeSlot.assignedId = v.id
            activeSlot.renderedId = null
            activeSlot.loadErr = false
            activeSlot.retriedId = null
            activeSlot.isBuffering = true
            activeSlot.player.setMediaItem(curItem)
            activeSlot.player.prepare()
        } else if (activeSlot.player.playbackState == Player.STATE_IDLE) {
            activeSlot.loadErr = false
            activeSlot.isBuffering = true
            activeSlot.player.setMediaItem(curItem)
            activeSlot.player.prepare()
        }

        QuranBg.sync(ctx, activeSlot.player, v.isQuran)
        activeSlot.player.setPlaybackSpeed(speed)
        activeSlot.player.volume = if (muted) 0f else 1f
        activeSlot.player.playWhenReady = Feed.activeVideo == null && !userPaused

        if (cur >= videos.size - 10 && Feed.hasMore && !Feed.loadingMore) {
            Feed.loadMore(ensureWide = false)
        }
    }

    // Fast safety-net watcher: lifts cover on first rendered frame/position and only errors on genuine zero-progress stall
    LaunchedEffect(curId, activeSlot.assignedId, activeSlot.retryGen) {
        val activeUrl = videos.getOrNull(cur)?.let { Media.playUrl(it.url, it.duration) }
        activeSlot.loadErr = false
        var stalledMs = 0L
        var lastBufPos = activeSlot.player.bufferedPosition
        var lastPlayPos = activeSlot.player.currentPosition
        while (activeSlot.renderedId != curId) {
            val curPos = activeSlot.player.currentPosition
            val bufPos = activeSlot.player.bufferedPosition
            val pState = activeSlot.player.playbackState
            if (activeSlot.player.currentMediaItem?.mediaId == curId &&
                (curPos > 25L || (activeSlot.player.isPlaying && pState == Player.STATE_READY))) {
                activeSlot.renderedId = curId
                activeSlot.loadErr = false
                activeSlot.isBuffering = false
                MediaCache.setActivePlayback(activeUrl, true)
                break
            } else {
                MediaCache.setActivePlayback(activeUrl, false)
                delay(40)
                if (!userPaused && Feed.activeVideo == null && !activeSlot.loadErr) {
                    if (bufPos > lastBufPos + 100L || curPos > lastPlayPos) {
                        lastBufPos = bufPos
                        lastPlayPos = curPos
                        stalledMs = 0L
                    } else {
                        stalledMs += 40
                    }
                    if (stalledMs > 22_000L) {
                        activeSlot.loadErr = true
                        activeSlot.isBuffering = false
                    }
                }
            }
        }
        MediaCache.setActivePlayback(
            activeUrl,
            ready = true,
            needsBandwidth = (activeSlot.player.bufferedPosition - activeSlot.player.currentPosition) < 8_000L
        )
    }

    // Once settled on current page, pre-prepare the next clip only after current clip has smooth audio/video buffer
    LaunchedEffect(settled, curId, videos.size, Feed.activeVideo) {
        if (settled != cur || Feed.activeVideo != null) return@LaunchedEffect
        val nextV = videos.getOrNull(cur + 1)
        val standby = slots[1 - (cur and 1)]
        var waited = 0L
        while (waited < 2500L && (activeSlot.renderedId != curId || (activeSlot.player.bufferedPosition - activeSlot.player.currentPosition) < 2_000L)) {
            if (userPaused) break
            delay(150)
            waited += 150
        }
        if (nextV == null) {
            standby.assignedId = null
            standby.renderedId = null
            standby.player.stop()
            standby.player.clearMediaItems()
        } else if (standby.assignedId != nextV.id) {
            standby.assignedId = nextV.id
            standby.renderedId = null
            standby.loadErr = false
            standby.retriedId = null
            standby.isBuffering = false
            standby.player.playWhenReady = false
            standby.player.volume = 0f
            standby.player.setMediaItem(Media.buildItem(nextV))
            standby.player.prepare()
        }
    }

    // Start local pre-saving of upcoming clips & thumbnails only after active clip renders its first frame
    LaunchedEffect(curId, activeSlot.renderedId == curId, videos.size) {
        if (activeSlot.renderedId != curId) {
            delay(1500)
            if (activeSlot.renderedId != curId && !userPaused) return@LaunchedEffect
        }
        MediaCache.launchSmartPrefetch(ctx, videos, cur, lookahead = 6)
    }

    LaunchedEffect(curId) {
        val activeUrl = videos.getOrNull(cur)?.let { Media.playUrl(it.url, it.duration) }
        while (true) {
            delay(1000)
            val d = activePlayer.duration
            val bufAhead = (activePlayer.bufferedPosition - activePlayer.currentPosition).coerceAtLeast(0L)
            MediaCache.setActivePlayback(
                activeUrl,
                ready = !activeSlot.isBuffering && activeSlot.renderedId == curId,
                needsBandwidth = activeSlot.isBuffering || bufAhead < 8_000L
            )
            if (d > 0) Watch.savePos(ctx, curId, (activePlayer.currentPosition.toFloat() / d).coerceIn(0f, 1f))
        }
    }
    var hapticPageArmed by remember { mutableStateOf(false) }
    LaunchedEffect(cur) {
        if (hapticPageArmed) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        else hapticPageArmed = true
    }
    LaunchedEffect(cur, uiStyle) {
        Ui.deep = cur >= 5 || uiStyle == ClipUiStyle.X_PILL
    }
    DisposableEffect(Unit) { onDispose { Ui.deep = false } }
    LaunchedEffect(speed, curId) { activePlayer.setPlaybackSpeed(speed) }

    val saveAnim = remember { Animatable(0f) }
    var saveTick by remember { mutableIntStateOf(0) }
    var saveRev by remember { mutableStateOf(false) }
    LaunchedEffect(saveTick) {
        if (saveTick > 0) {
            saveAnim.snapTo(0f)
            saveAnim.animateTo(1f, tween(1350, easing = LinearEasing))
        }
    }

    var commentsFor by remember { mutableStateOf<Video?>(null) }
    var reportFor by remember { mutableStateOf<Video?>(null) }
    var creatorId by remember { mutableStateOf<String?>(null) }

    val barShown = Ui.barVisible && !Ui.deep
    // Keep the video viewport full-width, cleanly above the docked 56dp bar when shown and flush to bottom when hidden
    val stageBottomPad by animateDpAsState(if (barShown) 56.dp else 0.dp, tween(100), label = "stageBottom")

    val pagerFling = PagerDefaults.flingBehavior(
        state = pager,
        pagerSnapDistance = PagerSnapDistance.atMost(1),
        snapPositionalThreshold = 0.16f,
        lowVelocityAnimationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        snapAnimationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f)
    )
    val swipeGuard = remember(pager) {
        object : NestedScrollConnection {
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (kotlin.math.abs(available.y) > 5200f) {
                    val capped = available.y.coerceIn(-5200f, 5200f)
                    return Velocity(0f, available.y - capped)
                }
                return Velocity.Zero
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .navigationBarsPadding()
            .padding(top = if (barShown) 4.dp else 0.dp, bottom = stageBottomPad)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(if (barShown) 16.dp else 0.dp))
                .background(Color.Black)
                .nestedScroll(swipeGuard)
        ) {
            VerticalPager(
                state = pager,
                beyondBoundsPageCount = 1,
                modifier = Modifier.fillMaxSize(),
                flingBehavior = pagerFling
            ) { page ->
                val v = videos[page]
                val slot = slots[page and 1]
                val isCurrentPage = page == cur
                val isLivePage = isCurrentPage || (page == cur + 1 && settled == cur) || (page == cur - 1 && settled == page)
                val showPlayerOnPage = isLivePage && slot.assignedId == v.id
                val liked = Feed.liked[v.id] == true
                val saved = Feed.saved[v.id] == true
                var burst by remember { mutableIntStateOf(0) }
                var burstRev by remember { mutableStateOf(false) }
                val burstAnim = remember { Animatable(0f) }
                LaunchedEffect(burst) {
                    if (burst > 0) {
                        burstAnim.snapTo(0f)
                        burstAnim.animateTo(1f, tween(1350, easing = LinearEasing))
                    }
                }

                Box(
                    Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .background(Color(0xFF0A0D13))
                        .pointerInput(v.id, hidden, isCurrentPage) {
                            detectTapGestures(
                                onTap = {
                                    if (hidden) hidden = false
                                    else if (isCurrentPage) {
                                        userPaused = !userPaused
                                        activeSlot.player.playWhenReady = !userPaused && Feed.activeVideo == null
                                    }
                                },
                                onDoubleTap = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    burstRev = false; burst++
                                    if (!App.loggedIn) {
                                        Toast.makeText(ctx, "سجّل الدخول لحفظ الإعجاب", Toast.LENGTH_SHORT).show()
                                    } else if (Feed.liked[v.id] != true) {
                                        scope.launch { Feed.toggleLike(v.id) }
                                    }
                                }
                            )
                        }
                ) {
                    val thumbScale = if (fillZoom) ContentScale.Crop else ContentScale.Fit
                    if (showPlayerOnPage) {
                        val targetMode = if (fillZoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                        AndroidView(
                            factory = { c ->
                                (LayoutInflater.from(c).inflate(R.layout.player_texture_view, null, false) as PlayerView).apply {
                                    useController = false
                                    keepScreenOn = true
                                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                                    resizeMode = targetMode
                                    this.player = slot.player
                                }
                            },
                            modifier = Modifier.fillMaxSize().clipToBounds(),
                            update = { pv ->
                                if (pv.player !== slot.player) pv.player = slot.player
                                if (pv.resizeMode != targetMode) pv.resizeMode = targetMode
                            },
                            onRelease = { pv ->
                                pv.player = null
                            }
                        )
                    }
                    // Midnight slate cover (no thumbnail in Clips) until the genuine first frame of this clip is painted
                    if (!showPlayerOnPage || slot.renderedId != v.id) {
                        Box(Modifier.fillMaxSize().background(Color(0xFF0E172E)))
                    }

                    if (isCurrentPage && Feed.activeVideo == null) {
                        if (slot.loadErr) {
                            Box(Modifier.fillMaxSize().background(Color(0x88000000)))
                            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("تعذر تشغيل المقطع", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = {
                                    slot.loadErr = false
                                    slot.retriedId = null
                                    slot.renderedId = null
                                    slot.isBuffering = true
                                    slot.retryGen++
                                    slot.player.setMediaItem(Media.buildItem(v), true)
                                    slot.player.prepare()
                                    slot.player.playWhenReady = !userPaused && Feed.activeVideo == null
                                }) { Text("إعادة المحاولة", color = MaterialTheme.colorScheme.primary) }
                            }
                        } else if ((slot.renderedId != v.id || slot.isBuffering) && !userPaused) {
                            var showBufSpin by remember(v.id, slot.renderedId != v.id) { mutableStateOf(false) }
                            LaunchedEffect(v.id, slot.renderedId != v.id) { delay(350); showBufSpin = true }
                            if (showBufSpin) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.Center).size(38.dp),
                                    strokeWidth = 3.dp
                                )
                            }
                        } else if (userPaused) {
                            Box(
                                Modifier
                                    .align(Alignment.Center)
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x990E131B))
                                    .border(1.dp, Color(0x44FFFFFF), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.PlayArrow, "تشغيل", tint = Color.White, modifier = Modifier.size(38.dp))
                            }
                        }
                    }

                    // Arabic auto-captions from the AI transcript (clips only)
                    if (isCurrentPage && v.captions.isNotEmpty() && slot.renderedId == v.id) {
                        var capPos by remember { mutableLongStateOf(-1L) }
                        LaunchedEffect(curId) {
                            while (true) { capPos = activeSlot.player.currentPosition; delay(200) }
                        }
                        val cap = v.captions.firstOrNull { capPos >= it.startMs && capPos < it.endMs }
                        if (cap != null) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(start = 56.dp, end = 72.dp, bottom = if (barShown) 170.dp else 110.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x990D131E))
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    cap.text,
                                    color = Color.White,
                                    fontSize = 17.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Top & bottom subtle gradient scrims so text & actions stay crisp and comfortable
                    if (!hidden) {
                        Box(
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(64.dp)
                                .background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent)))
                        )
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(155.dp)
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000))))
                        )
                    }

                    // Custom water-filling glowing heart + dual wrapping light beams + glowing circles
                    if (burstAnim.value > 0f && burstAnim.value < 1f) {
                        WaterHeartBurst(
                            progress = if (burstRev) 1f - burstAnim.value else burstAnim.value,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    // Overlay layout based on selected style (Classic, Reels, TikTok, or X-Pill)
                    if (!hidden) {
                        val following = Feed.following[v.userId] == true
                        val doLike: () -> Unit = {
                            if (!App.loggedIn) {
                                onNeedLogin()
                            } else {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                burstRev = liked; burst++
                                scope.launch { Feed.toggleLike(v.id) }
                            }
                        }
                        val doSave: () -> Unit = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            saveRev = saved; saveTick++
                            scope.launch { Feed.toggleSave(v.id) }
                        }
                        val doShare: () -> Unit = {
                            ShareVideo.share(ctx, v)
                        }
                        val doFollow: () -> Unit = {
                            if (!App.loggedIn) onNeedLogin() else scope.launch { Feed.toggleFollow(v.userId) }
                        }
                        val settingsInStack: (@Composable () -> Unit)? = if (!barShown) {
                            {
                                ClipSettingsControl(
                                    v = v,
                                    saved = saved,
                                    uiStyle = uiStyle,
                                    fillZoom = fillZoom,
                                    speed = speed,
                                    muted = muted,
                                    inStack = uiStyle != ClipUiStyle.X_PILL,
                                    compactChip = uiStyle == ClipUiStyle.X_PILL,
                                    onCycleStyle = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        cycleStyle()
                                    },
                                    onToggleZoom = { fillZoom = !fillZoom },
                                    onCycleSpeed = { speed = when (speed) { 1f -> 1.5f; 1.5f -> 2f; 2f -> 0.5f; else -> 1f } },
                                    onToggleMute = {
                                        muted = !muted
                                        activePlayer.volume = if (muted) 0f else 1f
                                        VolumeHud.showMuteState(ctx, muted)
                                    },
                                    onToggleSave = doSave,
                                    onReport = { reportFor = v },
                                    onSuggestions = onSuggestions
                                )
                            }
                        } else null

                        when (uiStyle) {
                            ClipUiStyle.CLASSIC -> {
                                var descOpen by remember(v.id) { mutableStateOf(false) }
                                val bPad = if (barShown) 14.dp else 6.dp
                                Column(
                                    Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 14.dp, bottom = bPad, end = 82.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.clickable { creatorId = v.userId }) { Avatar(v.avatar, v.author, 34) }
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            v.author,
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontFamily = Cairo,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0xAA000000), blurRadius = 6f)),
                                            modifier = Modifier.clickable { creatorId = v.userId }.weight(1f, false)
                                        )
                                        if (v.userId.isNotBlank() && v.userId != App.userId) {
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                if (following) "تتابعه" else "متابعة",
                                                color = if (following) Color.White else Color.Black,
                                                fontSize = 11.sp,
                                                fontFamily = Cairo,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .background(if (following) Color(0x44FFFFFF) else MaterialTheme.colorScheme.primary)
                                                    .clickable(onClick = doFollow)
                                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(5.dp))
                                    val shownTitle = v.title.trim().let { if (it.isEmpty() || it == "فيديو") "" else it }
                                    if (shownTitle.isNotEmpty() || v.desc.isNotBlank()) {
                                    Row(
                                        Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { descOpen = !descOpen }
                                            .padding(vertical = 2.dp)
                                            .testTag("clip_title_toggle"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (shownTitle.isNotEmpty()) {
                                        Text(
                                            shownTitle,
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontFamily = Cairo,
                                            maxLines = if (descOpen) 4 else 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0xAA000000), blurRadius = 5f)),
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        }
                                        if (v.desc.isNotBlank()) {
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                if (descOpen) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                                                contentDescription = "عرض الوصف",
                                                tint = Color(0xFFCCCCCC),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    }
                                    androidx.compose.animation.AnimatedVisibility(visible = descOpen && v.desc.isNotBlank()) {
                                        Text(
                                            v.desc,
                                            color = Color(0xFFE0E4EC),
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .padding(top = 4.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0x990E131B))
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                                Column(
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(end = 8.dp, bottom = if (barShown) 14.dp else 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Action(
                                        icon = Icons.Filled.Favorite,
                                        label = v.likes.toString(),
                                        tint = if (liked) Color(0xFFFF2D55) else Color.White,
                                        modifier = Modifier.testTag("clip_like_button"),
                                        onClick = doLike
                                    )
                                    Action(
                                        icon = Icons.Filled.Comment,
                                        label = v.comments.toString(),
                                        tint = Color.White,
                                        modifier = Modifier.testTag("clip_comment_button")
                                    ) { commentsFor = v }
                                    Action(
                                        icon = Icons.Filled.Bookmark,
                                        label = "حفظ",
                                        tint = if (saved) Color(0xFFFFD21F) else Color.White,
                                        modifier = Modifier.testTag("clip_save_button"),
                                        onClick = doSave
                                    )
                                    Action(
                                        icon = Icons.Filled.Share,
                                        label = "مشاركة",
                                        tint = Color.White,
                                        modifier = Modifier.testTag("clip_share_button"),
                                        onClick = doShare
                                    )
                                    settingsInStack?.invoke()
                                }
                            }
                            ClipUiStyle.REELS -> {
                                ReelsClipOverlay(
                                    v = v,
                                    liked = liked,
                                    saved = saved,
                                    following = following,
                                    tightBottom = !barShown,
                                    extraAction = settingsInStack,
                                    onLike = doLike,
                                    onComment = { commentsFor = v },
                                    onSave = doSave,
                                    onShare = doShare,
                                    onReport = { reportFor = v },
                                    onFollow = doFollow,
                                    onCreator = { creatorId = v.userId }
                                )
                            }
                            ClipUiStyle.TIKTOK -> {
                                TikTokClipOverlay(
                                    v = v,
                                    liked = liked,
                                    saved = saved,
                                    following = following,
                                    isPlaying = slot.isPlaying && isCurrentPage,
                                    tightBottom = !barShown,
                                    extraAction = settingsInStack,
                                    onLike = doLike,
                                    onComment = { commentsFor = v },
                                    onSave = doSave,
                                    onShare = doShare,
                                    onFollow = doFollow,
                                    onCreator = { creatorId = v.userId }
                                )
                            }
                            ClipUiStyle.X_PILL -> {
                                var posMs by remember { mutableLongStateOf(0L) }
                                var durMs by remember { mutableLongStateOf(0L) }
                                LaunchedEffect(curId, isCurrentPage) {
                                    if (isCurrentPage) {
                                        while (true) {
                                            val d = activePlayer.duration
                                            if (d > 0) {
                                                durMs = d
                                                posMs = activePlayer.currentPosition.coerceIn(0L, d)
                                            }
                                            delay(250)
                                        }
                                    }
                                }
                                XPillClipOverlay(
                                    v = v,
                                    liked = liked,
                                    saved = saved,
                                    following = following,
                                    isPlaying = slot.isPlaying && isCurrentPage,
                                    posMs = posMs,
                                    durMs = durMs,
                                    speed = speed,
                                    muted = muted,
                                    fillZoom = fillZoom,
                                    extraAction = settingsInStack,
                                    onLike = doLike,
                                    onComment = { commentsFor = v },
                                    onSave = doSave,
                                    onShare = doShare,
                                    onReport = { reportFor = v },
                                    onFollow = doFollow,
                                    onCreator = { creatorId = v.userId },
                                    onPlayPause = {
                                        userPaused = !userPaused
                                        activePlayer.playWhenReady = !userPaused && Feed.activeVideo == null
                                    },
                                    onSeek = { target -> activePlayer.seekTo(target); posMs = target },
                                    onCycleSpeed = { speed = when (speed) { 1f -> 1.5f; 1.5f -> 2f; 2f -> 0.5f; else -> 1f } },
                                    onToggleMute = {
                                        muted = !muted
                                        activePlayer.volume = if (muted) 0f else 1f
                                        VolumeHud.showMuteState(ctx, muted)
                                    },
                                    onToggleZoom = { fillZoom = !fillZoom }
                                )
                            }
                        }
                    }

                    // Thin bottom progress line for Classic, Reels, and TikTok styles
                    if (isCurrentPage && uiStyle != ClipUiStyle.X_PILL) {
                        var prog by remember { mutableFloatStateOf(0f) }
                        LaunchedEffect(curId) {
                            while (true) {
                                delay(250)
                                val d = activePlayer.duration
                                prog = if (d > 0) (activePlayer.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
                            }
                        }
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(3.dp)
                                .background(Color(0x33FFFFFF))
                        ) {
                            Box(Modifier.fillMaxWidth(prog).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                        }
                    }

                    // Top-Start (physical top-right in RTL):
                    // - When bar is shown: App Logo style-cycler
                    // - When bar is hidden: Screen icon to show the bar (in the App Logo's spot) + Exit button beside it
                    if (!hidden) {
                        if (barShown) {
                            Box(
                                Modifier
                                    .align(Alignment.TopStart)
                                    .padding(12.dp)
                                    .minimumInteractiveComponentSize()
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x990D131E))
                                    .border(
                                        width = if (uiStyle != ClipUiStyle.CLASSIC) 1.75.dp else 1.dp,
                                        color = if (uiStyle != ClipUiStyle.CLASSIC) MaterialTheme.colorScheme.primary else Color(0x55FFFFFF),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        cycleStyle()
                                    }
                                    .testTag("clip_style_logo_toggle"),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.logo_mark),
                                    contentDescription = "تغيير شكل العرض (${uiStyle.label})",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(28.dp).clip(CircleShape)
                                )
                            }
                        } else {
                            // Screen button to restore the bottom bar (placed where the App Logo sits)
                            Box(
                                Modifier
                                    .align(Alignment.TopStart)
                                    .padding(12.dp)
                                    .minimumInteractiveComponentSize()
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x990D131E))
                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), CircleShape)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        Ui.deep = false
                                        Ui.barVisible = true
                                    }
                                    .testTag("clip_show_bar_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.CallToAction, "إظهار الشريط السفلي", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            // Exit button beside it
                            Box(
                                Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 66.dp, top = 12.dp, end = 12.dp, bottom = 12.dp)
                                    .minimumInteractiveComponentSize()
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x990D131E))
                                    .border(1.dp, Color(0x55FFFFFF), CircleShape)
                                    .clickable { onExit() }
                                    .testTag("clip_exit_button"),
                                contentAlignment = Alignment.Center
                            ) { Icon(Icons.Filled.Close, "خروج", tint = Color.White, modifier = Modifier.size(20.dp)) }
                        }
                    }

                    if (!hidden && Feed.isOffline) {
                        Row(
                            Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 16.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xB30D131E))
                                .border(0.75.dp, Color(0x33FFFFFF), RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("clip_offline_chip"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Filled.CloudOff, "وضع عدم الاتصال", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(13.dp))
                            Text("محفوظ مؤقتاً", color = Color.White, fontSize = 11.sp, fontFamily = Cairo)
                        }
                    }

                    // Top-End (physical top-left in RTL):
                    // - When bar is shown: Settings button & menu
                    // - When bar is hidden: App Logo style-cycler moves here (while Settings moves to end of side icons)
                    if (!hidden) {
                        if (barShown) {
                            Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                                ClipSettingsControl(
                                    v = v,
                                    saved = saved,
                                    uiStyle = uiStyle,
                                    fillZoom = fillZoom,
                                    speed = speed,
                                    muted = muted,
                                    inStack = false,
                                    onCycleStyle = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        cycleStyle()
                                    },
                                    onToggleZoom = { fillZoom = !fillZoom },
                                    onCycleSpeed = { speed = when (speed) { 1f -> 1.5f; 1.5f -> 2f; 2f -> 0.5f; else -> 1f } },
                                    onToggleMute = {
                                        muted = !muted
                                        activePlayer.volume = if (muted) 0f else 1f
                                        VolumeHud.showMuteState(ctx, muted)
                                    },
                                    onToggleSave = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        saveRev = saved; saveTick++
                                        scope.launch { Feed.toggleSave(v.id) }
                                    },
                                    onReport = { reportFor = v },
                                    onSuggestions = onSuggestions
                                )
                            }
                        } else {
                            Box(
                                Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(12.dp)
                                    .minimumInteractiveComponentSize()
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x990D131E))
                                    .border(
                                        width = if (uiStyle != ClipUiStyle.CLASSIC) 1.75.dp else 1.dp,
                                        color = if (uiStyle != ClipUiStyle.CLASSIC) MaterialTheme.colorScheme.primary else Color(0x55FFFFFF),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        cycleStyle()
                                    }
                                    .testTag("clip_style_logo_toggle"),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.logo_mark),
                                    contentDescription = "تغيير شكل العرض (${uiStyle.label})",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(28.dp).clip(CircleShape)
                                )
                            }
                        }
                    }

                    // Custom yellow water-filling bookmark + two glowing expanding rings
                    if (saveAnim.value > 0f && saveAnim.value < 1f) {
                        WaterSaveBurst(
                            progress = if (saveRev) 1f - saveAnim.value else saveAnim.value,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }
            }

            if (Feed.activeVideo == null) {
                SideVolumeIndicator(
                    modifier = Modifier
                        .align(AbsoluteAlignment.CenterRight)
                        .absolutePadding(right = 12.dp),
                    onToggleMuteClick = {
                        muted = !muted
                        activePlayer.volume = if (muted) 0f else 1f
                        VolumeHud.showMuteState(ctx, muted)
                    }
                )
            }
        }
    }

    creatorId?.let { id ->
        if (id.isNotBlank()) CreatorSheet(id, onPlay = { vid ->
            creatorId = null
            Feed.videos.firstOrNull { it.id == vid }?.let { tv ->
                Feed.open(tv) { val k = videos.indexOfFirst { it.id == tv.id }; if (k >= 0) scope.launch { pager.scrollToPage(k) } }
            }
        }) { creatorId = null }
    }
    reportFor?.let { v -> ReportSheet("video", v.id) { reportFor = null } }
    commentsFor?.let { v ->
        ModalBottomSheet(
            sheetState = fullSheet(),
            onDismissRequest = { commentsFor = null },
            containerColor = Color(0xFF141A24),
            dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0x55FFFFFF)) }
        ) {
            CommentsSheet(v, onNeedLogin = { commentsFor = null; onNeedLogin() }, onClose = { commentsFor = null })
        }
    }
}

@Composable
private fun ClipSettingsControl(
    v: Video,
    saved: Boolean,
    uiStyle: ClipUiStyle,
    fillZoom: Boolean,
    speed: Float,
    muted: Boolean,
    inStack: Boolean,
    compactChip: Boolean = false,
    onCycleStyle: () -> Unit,
    onToggleZoom: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleSave: () -> Unit,
    onReport: () -> Unit,
    onSuggestions: (() -> Unit)? = null
) {
    var menu by remember { mutableStateOf(false) }
    var speedHoldTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(speedHoldTick, menu) {
        if (menu && speedHoldTick > 0) {
            delay(2000)
            menu = false
            speedHoldTick = 0
        }
    }
    Box {
        if (inStack) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { speedHoldTick = 0; menu = true }
                    .padding(horizontal = 3.dp, vertical = 1.dp)
                    .testTag("clip_settings_button")
            ) {
                Box(
                    Modifier
                        .size(35.dp)
                        .clip(CircleShape)
                        .background(Color(0x7A0B0F17))
                        .border(0.85.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Tune, "خيارات العرض", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.height(1.5.dp))
                Text(
                    "الإعدادات",
                    color = Color.White,
                    fontSize = 9.5.sp,
                    fontFamily = Cairo,
                    style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0xCC000000), blurRadius = 5f))
                )
            }
        } else if (compactChip) {
            Box(
                Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0x9E1E242E))
                    .border(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(50))
                    .clickable { speedHoldTick = 0; menu = true }
                    .padding(horizontal = 9.dp)
                    .testTag("clip_settings_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Tune, "خيارات العرض", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        } else {
            Box(
                Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0x990D131E))
                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), CircleShape)
                    .clickable { speedHoldTick = 0; menu = true }
                    .testTag("clip_settings_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Tune, "خيارات العرض", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
        DropdownMenu(
            expanded = menu,
            onDismissRequest = { menu = false; speedHoldTick = 0 },
            modifier = Modifier.background(Color(0xFF151C28))
        ) {
            DropdownMenuItem(
                leadingIcon = {
                    Icon(Icons.Filled.DashboardCustomize, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                },
                text = { Text("تغيير شكل العرض", color = Color.White, fontFamily = Cairo) },
                trailingIcon = {
                    Text(
                        uiStyle.label,
                        color = Color.Black,
                        fontSize = 10.sp,
                        fontFamily = Cairo,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primary)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                },
                onClick = { onCycleStyle(); menu = false }
            )
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        if (fillZoom) Icons.Filled.FitScreen else Icons.Filled.Fullscreen,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                },
                text = { Text(if (fillZoom) "عرض الإطار كاملاً" else "ملء الشاشة", color = Color.White, fontFamily = Cairo) },
                onClick = { onToggleZoom(); menu = false }
            )
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Filled.Speed, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp)) },
                text = { Text("سرعة التشغيل", color = Color.White, fontFamily = Cairo) },
                trailingIcon = {
                    Text(
                        if (speed == 1f) "1x" else "${speed}x",
                        color = Color.Black,
                        fontSize = 11.sp,
                        fontFamily = Cairo,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.secondary)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                },
                onClick = { onCycleSpeed(); speedHoldTick++ }
            )
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                        null,
                        tint = if (muted) Color(0xFFFF6B6B) else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                },
                text = { Text(if (muted) "تشغيل الصوت" else "كتم الصوت", color = Color.White, fontFamily = Cairo) },
                onClick = { onToggleMute(); menu = false }
            )
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        if (saved) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        null,
                        tint = if (saved) Color(0xFFFFD21F) else Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                },
                text = { Text(if (saved) "إزالة من المحفوظات" else "حفظ المقطع", color = Color.White, fontFamily = Cairo) },
                onClick = { onToggleSave(); menu = false }
            )
            if (onSuggestions != null) {
                DropdownMenuItem(
                    leadingIcon = { Icon(Icons.Filled.Lightbulb, null, tint = LampYellow, modifier = Modifier.size(20.dp)) },
                    text = { Text("الاقتراحات", color = Color.White, fontFamily = Cairo) },
                    onClick = { onSuggestions.invoke(); menu = false }
                )
            }
            HorizontalDivider(color = Color(0x22FFFFFF), thickness = 0.5.dp)
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Filled.Flag, null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(20.dp)) },
                text = { Text("إبلاغ عن المقطع", color = Color(0xFFFF8A8A), fontFamily = Cairo) },
                onClick = { onReport(); menu = false }
            )
        }
    }
}

@Composable
private fun Action(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val sc = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable {
                scope.launch { sc.animateTo(1.26f, tween(100)); sc.animateTo(1f, spring()) }
                onClick()
            }
            .padding(horizontal = 3.dp, vertical = 1.dp)
    ) {
        Box(
            Modifier
                .size(35.dp)
                .clip(CircleShape)
                .background(Color(0x88000000))
                .border(0.75.dp, Color(0x38FFFFFF), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color(0xB3000000), modifier = Modifier.size(19.dp).scale(sc.value).offset(x = 0.dp, y = 1.dp))
                Icon(icon, label, tint = tint, modifier = Modifier.size(19.dp).scale(sc.value))
            }
        }
        Spacer(Modifier.height(1.5.dp))
        Text(
            label,
            color = Color.White,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = Cairo,
            style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0xCC000000), blurRadius = 5f))
        )
    }
}

@Composable
private fun CommentsSheet(v: Video, onNeedLogin: () -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var list by remember { mutableStateOf<List<Comment>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }

    var moreC by remember { mutableStateOf(false) }

    suspend fun reload() {
        failed = false
        val r = Feed.comments(v.id)
        if (r == null) failed = true else { list = r; moreC = r.size >= Feed.COMMENTS_PAGE }
    }

    suspend fun loadMoreC() {
        val cur = list ?: return
        val r = Feed.comments(v.id, cur.lastOrNull())
        if (r == null) return
        val seen = cur.mapTo(HashSet()) { it.id }
        list = cur + r.filter { seen.add(it.id) }
        moreC = r.size >= Feed.COMMENTS_PAGE
    }

    LaunchedEffect(v.id) { reload() }

    fun sendComment() {
        val t = text.trim()
        if (t.isBlank() || sending) return
        sending = true
        scope.launch {
            if (Feed.addComment(v.id, t)) {
                text = ""
                CommentCelebration.trigger(t)
                reload()
            } else {
                android.widget.Toast.makeText(ctx, "تعذر نشر التعليق", android.widget.Toast.LENGTH_SHORT).show()
            }
            sending = false
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 360.dp, max = 600.dp)
            .padding(horizontal = 16.dp)
            .navigationBarsPadding()
            .imePadding()
    ) {
        CommentsHeaderBar(
            count = list?.size ?: v.comments,
            darkSurface = true,
            onClose = onClose,
            adminSlot = { AdminVideoBar(v) { onClose() } }
        )

        Box(Modifier.weight(1f, fill = true).fillMaxWidth()) {
            val l = list
            when {
                failed -> CommentsErrorState(darkSurface = true, onRetry = { scope.launch { reload() } }, modifier = Modifier.align(Alignment.Center))
                l == null -> ListSkeleton(5, Modifier.padding(16.dp))
                l.isEmpty() -> CommentsEmptyState(darkSurface = true, modifier = Modifier.align(Alignment.Center))
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
                    items(l, key = { it.id }) { c ->
                        FormattedCommentCard(
                            c = c,
                            darkSurface = true,
                            adminBar = { AdminCommentBar(c) { list = list?.filter { it.id != c.id } } }
                        )
                    }
                    if (moreC) item(key = "more_comments") {
                        LaunchedEffect(l.size) { loadMoreC() }
                        Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))
        FormattedCommentComposer(
            text = text,
            onTextChange = { text = it },
            sending = sending,
            loggedIn = App.loggedIn,
            darkSurface = true,
            inputTag = "clip_comment_input",
            sendTag = "clip_comment_send",
            onNeedLogin = onNeedLogin,
            onSend = { sendComment() }
        )
    }
}
