package com.example.call

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import org.webrtc.EglBase
import org.webrtc.EglRenderer
import org.webrtc.GlRectDrawer
import org.webrtc.RendererCommon
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Video renderer backed by a [TextureView] instead of a SurfaceView.
 *
 * A SurfaceView's surface is composited outside the normal view hierarchy, so Compose
 * clipping (rounded corners, borders, shadows, alpha, scale) does NOT apply to the video
 * itself — the picture spills past its rounded frame as square corners. A TextureView is
 * a regular view: it clips, rounds and animates with its container. That is why every
 * small / rounded / animated call tile uses this renderer; only the PiP window (whose
 * corners the system clips) still uses [SurfaceViewRenderer].
 *
 * Mirrors the small slice of the SurfaceViewRenderer API the call engines use:
 * [initRenderer] once, [setMirror], [setScalingType], [releaseRenderer].
 */
class TextureVideoRenderer(context: Context) : TextureView(context), TextureView.SurfaceTextureListener, VideoSink {

    private val eglRenderer = EglRenderer("ConvoTexture${counter.incrementAndGet()}")
    private val layoutMeasure = RendererCommon.VideoLayoutMeasure()

    @Volatile private var initialized = false
    @Volatile private var released = false
    private var pendingSurface: SurfaceTexture? = null
    @Volatile private var rotatedFrameWidth = 0
    @Volatile private var rotatedFrameHeight = 0

    init {
        surfaceTextureListener = this
        // Transparent corners: without this the TextureView paints an opaque black
        // rectangle behind the video and rounded clipping shows black corners.
        isOpaque = false
    }

    /** Safe to call more than once (engines re-attach on recomposition); only the first call inits EGL. */
    fun initRenderer(sharedContext: EglBase.Context?) {
        if (initialized) return
        initialized = true
        released = false
        eglRenderer.init(sharedContext, EglBase.CONFIG_PLAIN, GlRectDrawer())
        val surface = pendingSurface ?: surfaceTexture?.takeIf { isAvailable }
        surface?.let { eglRenderer.createEglSurface(it) }
        if (width > 0 && height > 0) eglRenderer.setLayoutAspectRatio(width.toFloat() / height.toFloat())
    }

    fun releaseRenderer() {
        if (released) return
        released = true
        initialized = false
        pendingSurface = null
        runCatching { eglRenderer.release() }
    }

    fun setMirror(mirror: Boolean) = eglRenderer.setMirror(mirror)

    fun setScalingType(scalingType: RendererCommon.ScalingType) {
        layoutMeasure.setScalingType(scalingType)
        requestLayout()
    }

    override fun onFrame(frame: VideoFrame) {
        val rotated = frame.rotation % 180 != 0
        val w = if (rotated) frame.buffer.height else frame.buffer.width
        val h = if (rotated) frame.buffer.width else frame.buffer.height
        if (w != rotatedFrameWidth || h != rotatedFrameHeight) {
            rotatedFrameWidth = w
            rotatedFrameHeight = h
            post { requestLayout() }
        }
        eglRenderer.onFrame(frame)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val size = layoutMeasure.measure(widthMeasureSpec, heightMeasureSpec, rotatedFrameWidth, rotatedFrameHeight)
        setMeasuredDimension(size.x, size.y)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val w = right - left
        val h = bottom - top
        if (w > 0 && h > 0) eglRenderer.setLayoutAspectRatio(w.toFloat() / h.toFloat())
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        pendingSurface = surface
        if (initialized && !released) eglRenderer.createEglSurface(surface)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        if (width > 0 && height > 0) eglRenderer.setLayoutAspectRatio(width.toFloat() / height.toFloat())
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        pendingSurface = null
        if (!initialized || released) return true
        // Block until the render thread has dropped the EGL surface, otherwise the
        // SurfaceTexture can be freed while EGL still draws into it (native crash).
        val latch = CountDownLatch(1)
        runCatching { eglRenderer.releaseEglSurface { latch.countDown() } }
            .onFailure { latch.countDown() }
        runCatching { latch.await(500, TimeUnit.MILLISECONDS) }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}

    private companion object {
        val counter = AtomicInteger(0)
    }
}

/** Engines hold renderers as plain [VideoSink]s; these helpers cover both renderer kinds. */
fun VideoSink.initCallRenderer(sharedContext: EglBase.Context?) {
    when (this) {
        is TextureVideoRenderer -> initRenderer(sharedContext)
        is SurfaceViewRenderer -> init(sharedContext, null)
    }
}

fun VideoSink.setCallMirror(mirror: Boolean) {
    when (this) {
        is TextureVideoRenderer -> setMirror(mirror)
        is SurfaceViewRenderer -> setMirror(mirror)
    }
}

fun VideoSink.setCallScalingType(scalingType: RendererCommon.ScalingType) {
    when (this) {
        is TextureVideoRenderer -> setScalingType(scalingType)
        is SurfaceViewRenderer -> setScalingType(scalingType)
    }
}

fun VideoSink.releaseCallRenderer() {
    when (this) {
        is TextureVideoRenderer -> releaseRenderer()
        is SurfaceViewRenderer -> release()
    }
}
