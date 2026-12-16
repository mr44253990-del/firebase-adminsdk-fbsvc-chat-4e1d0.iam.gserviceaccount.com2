package com.example.video

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import java.io.File
import java.util.Collections
import java.util.concurrent.Executors

@androidx.media3.common.util.UnstableApi
object VideoPlayerManager {
    private const val CACHE_BYTES = 512L * 1024L * 1024L
    private const val PRELOAD_BYTES = 3L * 1024L * 1024L
    private var cache: SimpleCache? = null
    private var cacheFactory: CacheDataSource.Factory? = null
    private var player: ExoPlayer? = null
    private var owner: String? = null
    private var currentUrl: String? = null
    private val executor = Executors.newSingleThreadExecutor()
    private val preloading = Collections.synchronizedSet(mutableSetOf<String>())

    @Synchronized
    private fun ensure(context: Context): ExoPlayer {
        player?.let { return it }
        val app = context.applicationContext
        val database = StandaloneDatabaseProvider(app)
        val simpleCache = SimpleCache(File(app.cacheDir, "media3_reel_cache"), LeastRecentlyUsedCacheEvictor(CACHE_BYTES), database)
        cache = simpleCache
        val upstream = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(15_000).setReadTimeoutMs(25_000)
        val factory = CacheDataSource.Factory().setCache(simpleCache).setUpstreamDataSourceFactory(upstream).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        cacheFactory = factory
        return ExoPlayer.Builder(app).setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            // v7.3: ExoPlayer owns audio focus (the reel UI no longer fights
            // the embed WebView for it); transient loss ducks/pauses and
            // focus gain resumes automatically.
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true
            ).build().also {
            it.repeatMode = Player.REPEAT_MODE_ONE
            player = it
        }
    }

    @Synchronized
    fun acquire(context: Context, ownerId: String, url: String, play: Boolean, sound: Boolean = true, repeat: Boolean = true): ExoPlayer {
        val exo = ensure(context)
        owner = ownerId
        if (currentUrl != url) {
            currentUrl = url
            val uri = if (url.startsWith("/")) Uri.fromFile(File(url)) else Uri.parse(url)
            exo.setMediaItem(MediaItem.fromUri(uri))
            exo.prepare()
        } else if (exo.playerError != null || exo.playbackState == Player.STATE_IDLE) {
            // A previous network error leaves the player idle; retry instead of staying blank.
            exo.prepare()
        }
        // Auto-scroll (v6.9): repeat off so STATE_ENDED can advance the feed.
        exo.repeatMode = if (repeat) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        exo.volume = if (sound) 1f else 0f
        exo.playWhenReady = play
        return exo
    }

    /** Real audio session for LoudnessEnhancer (0 = output mix fallback). */
    @Synchronized
    fun audioSessionId(): Int = player?.audioSessionId?.takeIf { it != 0 } ?: 0

    /** Restart the current native reel from 0 and play (ended safety-net). */
    @Synchronized
    fun restart(ownerId: String) {
        if (owner != ownerId) return
        player?.let {
            if (it.playerError != null || it.playbackState == Player.STATE_IDLE) it.prepare()
            it.seekTo(0)
            it.playWhenReady = true
        }
    }

    @Synchronized
    fun pause(ownerId: String? = null) {
        if (ownerId == null || owner == ownerId) player?.playWhenReady = false
    }

    @Synchronized
    fun detach(ownerId: String) {
        if (owner == ownerId) {
            player?.playWhenReady = false
            owner = null
        }
    }

    fun preload(context: Context, urls: List<String>) {
        // Preload the next reels so a weak network still plays smoothly.
        // Unmetered: up to 3 reels x 3 MB. Metered (mobile data): only the
        // very next reel, first 1.5 MB — enough to start instantly without
        // eating the user's data bundle.
        val metered = runCatching {
            (context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager)
                .isActiveNetworkMetered
        }.getOrDefault(false)
        ensure(context)
        val wanted = urls.filter { it.startsWith("http") }.distinct()
            .let { if (metered) it.take(1) else it.take(3) }
        val bytes = if (metered) PRELOAD_BYTES / 2 else PRELOAD_BYTES
        wanted.forEach { url ->
            if (!preloading.add(url)) return@forEach
            executor.execute {
                try {
                    val dataSource = cacheFactory?.createDataSource() ?: return@execute
                    val spec = DataSpec.Builder().setUri(url).setPosition(0).setLength(bytes).build()
                    CacheWriter(dataSource, spec, null, null).cache()
                } catch (_: Exception) {
                } finally {
                    preloading.remove(url)
                }
            }
        }
    }

    @Synchronized
    fun release() {
        player?.release(); player = null; currentUrl = null; owner = null
        cache?.release(); cache = null; cacheFactory = null
    }
}
