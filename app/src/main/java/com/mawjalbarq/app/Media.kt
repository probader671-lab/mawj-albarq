@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.mawjalbarq.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector

/** Test mode (off by default): the app shows and publishes only videos hosted on vcdn.me. */
object VcdnMode {
    var on by mutableStateOf(false)
        private set
    private var sp: android.content.SharedPreferences? = null
    fun init(ctx: Context) {
        sp = ctx.applicationContext.getSharedPreferences("media", Context.MODE_PRIVATE)
        on = sp?.getBoolean("vcdn_test", false) ?: false
    }
    fun set(b: Boolean) { on = b; sp?.edit()?.putBoolean("vcdn_test", b)?.apply() }
    /** Query filter: vcdn videos only in test mode, never in normal mode. vcdn cannot play clips under ~5 s, so those are not listed. */
    fun filter(): String = if (on) "&storage_type=eq.vcdn&duration=gte.6" else "&or=(storage_type.is.null,storage_type.neq.vcdn)"
}

/** Delivery URLs for Cloudinary media. Non-Cloudinary URLs pass through unchanged. */
object Media {
    private var appCtx: Context? = null
    private var sp: android.content.SharedPreferences? = null
    /** Data saver 480p mode removed: always stream standard quality. */
    var dataSaver by mutableStateOf(false)
        private set
    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        sp = ctx.applicationContext.getSharedPreferences("media", Context.MODE_PRIVATE)
        sp?.edit()?.remove("saver")?.apply()
        dataSaver = false
    }
    fun setSaver(b: Boolean) { dataSaver = false }
    fun isVcdn(u: String) = u.startsWith("https://embed.vcdn.me/")
    /** vcdn play address answers with an HLS playlist but has no .m3u8 ending, so say so. */
    fun mime(u: String): String? = if (isVcdn(u)) MimeTypes.APPLICATION_M3U8 else null
    fun buildItem(v: Video, uriOverride: String? = null): MediaItem {
        val raw = uriOverride ?: playUrl(v.url, v.duration)
        return MediaItem.Builder()
            .setMediaId(v.id)
            .setUri(android.net.Uri.parse(raw))
            .apply { mime(raw)?.let { setMimeType(it) } }
            .build()
    }
    private fun width(): Int = 480   // only used when the data saver is on

    private const val VID = "/video/upload/"
    private fun isCld(u: String) = u.contains("res.cloudinary.com/") && u.contains(VID)

    /** Adaptive HLS (Cloudinary sp_auto: several bitrates, the player follows the connection). */
    fun playUrl(u: String, durationSec: Int = 0): String =
        // Original file as uploaded (already compressed on the phone). Cloudinary HLS (sp_auto) costs 8 transformation
        // credits per video second, so it is no longer used. Data saver still asks for a cached 480p copy.
        if (isVcdn(u)) u else if (dataSaver) smallMp4(u) else mp4Url(u)

    /** Cloudinary-made H.264 MP4 at 480p/720p (cached after the first request); non-Cloudinary URLs unchanged. */
    private fun smallMp4(u: String): String {
        val base = mp4Url(u)
        if (!isCld(base) || !base.endsWith(".mp4")) return base
        val w = width()
        val q = if (w <= 480) "q_auto:low" else "q_auto"
        return base.replace(VID, VID + "c_limit,w_$w,h_$w,vc_h264,$q/")
    }

    /** Back to the plain MP4 the file was uploaded as (used if HLS fails to start). */
    fun mp4Url(u: String): String =
        if (u.contains("/sp_auto/") && u.endsWith(".m3u8")) u.replace("/sp_auto/", "/").removeSuffix(".m3u8") + ".mp4"
        else u.replace(Regex("/video/upload/c_limit,w_\\d+,h_\\d+,vc_h264,q_auto(:low)?/"), "/video/upload/")

    /** Small, auto-quality version of a Cloudinary image so lists do not download full-size pictures. */
    fun thumb(u: String, w: Int = 640): String {
        val k = listOf("/image/upload/", VID).firstOrNull { u.contains("res.cloudinary.com/") && u.contains(it) } ?: return u
        if (u.contains("/w_$w,")) return u
        return u.replace(k, k + "w_$w,c_limit,q_auto/")
    }

    /** If an HLS stream errors out, retry the same video as plain MP4 once. */
    fun withMp4Fallback(p: Player): Player {
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val uri = p.currentMediaItem?.localConfiguration?.uri?.toString() ?: return
                val mp4 = mp4Url(uri)
                if (mp4 != uri) {
                    p.setMediaItem(MediaItem.Builder().setMediaId(p.currentMediaItem?.mediaId ?: "").setUri(mp4).build()); p.prepare(); p.playWhenReady = true
                }
            }
        })
        return p
    }

    /** Standard audio attributes so video/audio streams obtain proper audio focus and media routing. */
    fun mediaAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

    /** Fast-starting, stutter-free buffer thresholds for vertical Clips. */
    fun clipsLoadControl(): DefaultLoadControl =
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 45_000, 450, 1_000)
            .setBackBuffer(10_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

    /** Fast-starting, smooth buffer thresholds for FullPlayer and PortraitPlayer. */
    fun playerLoadControl(): DefaultLoadControl =
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(20_000, 60_000, 700, 1_500)
            .setBackBuffer(15_000, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

    /** Adaptive TrackSelector that avoids stalling audio/video when bandwidth fluctuates. */
    fun adaptiveTrackSelector(ctx: Context): DefaultTrackSelector =
        DefaultTrackSelector(ctx).apply {
            setParameters(
                buildUponParameters()
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
            )
        }

    /** TrackSelector configured to always prefer the highest supported video resolution and bitrate. */
    fun highQualityTrackSelector(ctx: Context): DefaultTrackSelector =
        DefaultTrackSelector(ctx).apply {
            setParameters(
                buildUponParameters()
                    .setForceHighestSupportedBitrate(true)
                    .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                    .setMaxVideoBitrate(Int.MAX_VALUE)
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    .setAllowVideoNonSeamlessAdaptiveness(true)
            )
        }
}
