package com.example.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@androidx.media3.common.util.UnstableApi
@Composable
fun SharedCachedVideo(
    ownerId: String,
    videoUrl: String,
    thumbnailUrl: String = "",
    active: Boolean,
    playWhenReady: Boolean = active,
    sound: Boolean = true,
    repeat: Boolean = true,
    blurEnabled: Boolean = true,
    resumeNonce: Int = 0,
    restartNonce: Int = 0,
    onEnded: () -> Unit = {},
    onPlayingChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var buffering by remember(ownerId, videoUrl) { mutableStateOf(active) }
    var failed by remember(ownerId, videoUrl) { mutableStateOf(false) }
    // Intrinsic video aspect (w/h), 0 until the player reports its size.
    var videoAspect by remember(ownerId, videoUrl) { mutableFloatStateOf(0f) }
    val onEndedState = rememberUpdatedState(onEnded)
    val onPlayingState = rememberUpdatedState(onPlayingChanged)
    val player = remember(ownerId, videoUrl, active, playWhenReady, sound) {
        if (active) VideoPlayerManager.acquire(context, ownerId, videoUrl, playWhenReady, sound, repeat) else null
    }
    DisposableEffect(player, active) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
                if (state == Player.STATE_READY) failed = false
                if (state == Player.STATE_ENDED) onEndedState.value()
            }
            override fun onRenderedFirstFrame() { buffering = false; failed = false }
            override fun onPlayerError(error: PlaybackException) { failed = true; buffering = false }
            override fun onIsPlayingChanged(isPlaying: Boolean) { onPlayingState.value(isPlaying) }
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                if (videoSize.height > 0) {
                    val ratio = videoSize.width.toFloat() / videoSize.height.toFloat() *
                        videoSize.pixelWidthHeightRatio
                    if (ratio > 0f) videoAspect = ratio
                }
            }
        }
        player?.addListener(listener)
        player?.let { current ->
            buffering = current.playbackState == Player.STATE_BUFFERING || current.playbackState == Player.STATE_IDLE
            if (current.playbackState == Player.STATE_READY) failed = false
        }
        onDispose {
            player?.removeListener(listener)
            if (active) VideoPlayerManager.detach(ownerId)
        }
    }
    // Watchdog/restart nudges from the reel page (v7.3): native reels used
    // to ignore resumeNonce entirely, so an errored/ended player stayed stuck.
    LaunchedEffect(resumeNonce) {
        if (resumeNonce > 0 && active && playWhenReady) {
            VideoPlayerManager.acquire(context, ownerId, videoUrl, true, sound, repeat)
        }
    }
    LaunchedEffect(restartNonce) {
        if (restartNonce > 0 && active && playWhenReady) {
            VideoPlayerManager.restart(ownerId)
        }
    }
    LaunchedEffect(active, playWhenReady, videoUrl, repeat) {
        if (active) VideoPlayerManager.acquire(context, ownerId, videoUrl, playWhenReady, sound, repeat)
        else VideoPlayerManager.pause(ownerId)
    }
    // Coming back from background must resume a reel the user did not pause
    // (ExoPlayer pauses itself when the app leaves the foreground).
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val activeState = rememberUpdatedState(active)
    val playState = rememberUpdatedState(playWhenReady)
    DisposableEffect(lifecycleOwner, ownerId, videoUrl) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME &&
                activeState.value && playState.value
            ) {
                VideoPlayerManager.acquire(context, ownerId, videoUrl, true, sound, repeat)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        // Landscape native reel: blurred thumbnail fills the letterbox bars
        // (admin config; off = plain black). API < 31 has no Modifier.blur,
        // so dim the fill instead.
        if (blurEnabled && thumbnailUrl.isNotBlank() && videoAspect > 1f) {
            AsyncImage(
                thumbnailUrl, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().then(
                    if (Build.VERSION.SDK_INT >= 31) Modifier.blur(28.dp) else Modifier
                )
            )
            Box(
                Modifier.fillMaxSize().background(
                    Color.Black.copy(alpha = if (Build.VERSION.SDK_INT >= 31) .35f else .72f)
                )
            )
        }
        if (buffering || !active || failed) {
            AsyncImage(thumbnailUrl.takeIf { it.isNotBlank() } ?: com.example.R.drawable.img_app_logo, "Video thumbnail", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (thumbnailUrl.isBlank()) .58f else .22f)))
        }
        if (active && player != null) {
            AndroidView(
                factory = { ctx ->
                    (android.view.LayoutInflater.from(ctx).inflate(com.example.R.layout.convo_player_view, null, false) as PlayerView).apply {
                        useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT; this.player = player
                    }
                },
                update = { it.player = player },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize()
            )
        }
        if (buffering && active && !failed) CircularProgressIndicator(color = Color.White)
    }
}
