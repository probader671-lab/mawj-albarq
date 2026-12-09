package com.mawjalbarq.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import java.io.File

/** Thumbnail that never renders as a black box: uses the saved thumbnail, else a frame
 *  grabbed from the video, and while loading or on failure shows a colored placeholder. */
@Composable
fun VideoThumb(
    v: Video,
    modifier: Modifier = Modifier,
    scale: ContentScale = ContentScale.Crop,
    showFallbackIcon: Boolean = true
) {
    val ctx = LocalContext.current
    val loader = remember { ThumbLoader.get(ctx) }
    val hasThumb = !v.thumb.isNullOrBlank()
    val model = remember(v.id, v.thumb) {
        ImageRequest.Builder(ctx)
            .data(if (hasThumb) Media.thumb(v.thumb!!) else v.url)
            .apply { if (!hasThumb) videoFrameMillis(1000) }
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .build()
    }
    SubcomposeAsyncImage(
        model = model, imageLoader = loader, contentDescription = v.title,
        modifier = modifier, contentScale = scale,
        loading = { ThumbPlaceholder(showIcon = showFallbackIcon) },
        error = { ThumbPlaceholder(showIcon = showFallbackIcon) }
    )
}

/** One shared loader so every thumbnail shares the same memory and disk cache. */
object ThumbLoader {
    @Volatile private var l: ImageLoader? = null
    fun get(ctx: android.content.Context): ImageLoader = l ?: synchronized(this) {
        val app = ctx.applicationContext
        l ?: ImageLoader.Builder(app)
            .components { add(VideoFrameDecoder.Factory()) }
            .memoryCache { MemoryCache.Builder(app).maxSizePercent(0.18).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(app.cacheDir, "thumb_cache"))
                    .maxSizeBytes(150L * 1024 * 1024)
                    .build()
            }
            .crossfade(false)
            .build()
            .also { l = it }
    }

    fun preload(ctx: android.content.Context, videos: List<Video>) {
        if (videos.isEmpty()) return
        val app = ctx.applicationContext
        val loader = get(app)
        for (v in videos) {
            val u = v.thumb
            if (!u.isNullOrBlank()) {
                val req = ImageRequest.Builder(app)
                    .data(Media.thumb(u))
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build()
                loader.enqueue(req)
            }
        }
    }
}

@Composable
fun ThumbPlaceholder(showIcon: Boolean = true) {
    Box(
        Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF18202E), Color(0xFF282238)))),
        contentAlignment = Alignment.Center
    ) {
        if (showIcon) {
            Icon(Icons.Filled.PlayArrow, null, tint = Color(0x99FFFFFF), modifier = Modifier)
        }
    }
}
