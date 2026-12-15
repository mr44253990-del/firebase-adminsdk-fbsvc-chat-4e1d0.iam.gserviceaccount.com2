package com.example.call

import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.util.Log
import android.view.Surface
import org.webrtc.JavaI420Buffer
import org.webrtc.VideoFrame
import org.webrtc.VideoProcessor
import org.webrtc.VideoSink
import java.nio.ByteBuffer

/**
 * Live camera filters applied to the outgoing video (and therefore the local preview too).
 *
 * v6.5: trimmed from 33 near-duplicate looks to 12 that are visibly different from each
 * other, each pushed stronger so the change is obvious on a phone screen. [swatchA]/[swatchB]
 * are ARGB preview colours for the filter chips (a cheap stand-in for a live preview).
 * Removed names are mapped in [fromName] so any older saved selection still resolves.
 */
enum class CallFilter(val label: String, val emoji: String, val swatchA: Long, val swatchB: Long) {
    NONE("Normal", "✨", 0xFF8E9AAF, 0xFFDDE3EA),
    BEAUTY("Soft glow", "🌸", 0xFFFFC7D6, 0xFFFFF1E6),
    GOLDEN("Golden hour", "🌇", 0xFFFF9E4F, 0xFFFFD98A),
    VIVID("Vivid pop", "🌈", 0xFF00C2FF, 0xFF7C4DFF),
    MONO("Mono", "🖤", 0xFF3A3A3A, 0xFFBDBDBD),
    NOIR("Noir", "🎬", 0xFF000000, 0xFF5A5A5A),
    SEPIA("Vintage", "📜", 0xFF8D5A2B, 0xFFE3C188),
    OCEAN("Ocean", "🌊", 0xFF0077B6, 0xFF48CAE4),
    SUNSET("Sunset", "🔥", 0xFFFF512F, 0xFFDD2476),
    CYBER("Neon night", "🪩", 0xFF00F5D4, 0xFFF15BB5),
    PASTEL("Pastel", "🍬", 0xFFFBC2EB, 0xFFA6C1EE),
    NIGHT("Night boost", "🌙", 0xFF1B2A6B, 0xFF6C8CFF);

    companion object {
        /** Resolve a stored/legacy filter name; unknown or removed looks map to the closest kept one. */
        fun fromName(name: String?): CallFilter = when (name?.uppercase()) {
            null, "", "NONE" -> NONE
            "WARM", "GOLDEN", "PEACH", "CHAMPAGNE", "COCOA" -> GOLDEN
            "COOL", "ARCTIC", "MINT", "LAGOON" -> OCEAN
            "PORTRAIT", "ROSE", "FADE" -> BEAUTY
            "FILM", "RETRO" -> SEPIA
            "DRAMA", "MOODY" -> NOIR
            "EMERALD" -> OCEAN
            "CRISP", "HDR", "CANDY" -> VIVID
            "LAVENDER" -> PASTEL
            "RUBY" -> SUNSET
            else -> entries.firstOrNull { it.name == name.uppercase() } ?: NONE
        }
    }
}

/**
 * Pass-through when [filter] is NONE or [bypass] is on (screen sharing: the shared screen
 * must stay true to life) — zero cost. Otherwise converts the frame to I420 once and remaps
 * each plane through a precomputed 256-entry lookup table, so per-frame work is table reads
 * only. Tables are built once per filter and cached for the life of the process.
 *
 * Failure handling: a frame that fails to process is passed through unfiltered and logged;
 * after [MAX_FAILURES] in a row the filter turns itself off and [onFailure] fires so the UI
 * can tell the user and clear its selection instead of silently showing "Normal".
 */
class CallFilterProcessor : VideoProcessor {
    @Volatile var filter: CallFilter = CallFilter.NONE
        set(value) { field = value; tables = tablesFor(value); failures = 0 }
    /** True while screen sharing: frames pass through untouched, [filter] is kept for later. */
    @Volatile var bypass: Boolean = false
    /** Called once (on the capturer thread) when processing keeps failing and the filter auto-disables. */
    @Volatile var onFailure: ((CallFilter, Throwable) -> Unit)? = null

    @Volatile private var tables: Tables? = null
    @Volatile private var failures = 0
    private var sink: VideoSink? = null
    private val rowBuffer = ThreadLocal<ByteArray>()

    override fun setSink(sink: VideoSink?) { this.sink = sink }
    override fun onCapturerStarted(success: Boolean) {}
    override fun onCapturerStopped() {}

    override fun onFrameCaptured(frame: VideoFrame) {
        val out = sink ?: return
        val current = filter
        val currentTables = tables
        if (bypass || current == CallFilter.NONE || currentTables == null) { out.onFrame(frame); return }
        val processed = try {
            apply(frame, currentTables)
        } catch (error: Throwable) {
            failures++
            Log.w("CALL_FILTER", "Filter $current failed ($failures/$MAX_FAILURES)", error)
            if (failures >= MAX_FAILURES) {
                filter = CallFilter.NONE
                runCatching { onFailure?.invoke(current, error) }
            }
            null
        }
        if (processed == null) { out.onFrame(frame); return }
        failures = 0
        out.onFrame(processed)
        processed.release()
    }

    private fun apply(frame: VideoFrame, tables: Tables): VideoFrame {
        val src = frame.buffer.toI420() ?: error("no i420")
        try {
            val w = src.width; val h = src.height
            val dst = JavaI420Buffer.allocate(w, h)
            copyPlane(src.dataY, src.strideY, dst.dataY, dst.strideY, w, h, tables.y)
            val cw = (w + 1) / 2; val ch = (h + 1) / 2
            copyPlane(src.dataU, src.strideU, dst.dataU, dst.strideU, cw, ch, tables.u)
            copyPlane(src.dataV, src.strideV, dst.dataV, dst.strideV, cw, ch, tables.v)
            return VideoFrame(dst, frame.rotation, frame.timestampNs)
        } finally { src.release() }
    }

    private fun copyPlane(src: ByteBuffer, srcStride: Int, dst: ByteBuffer, dstStride: Int, width: Int, height: Int, table: ByteArray) {
        var row = rowBuffer.get()
        if (row == null || row.size < width) { row = ByteArray(width); rowBuffer.set(row) }
        for (y in 0 until height) {
            src.position(y * srcStride); src.get(row, 0, width)
            for (x in 0 until width) row[x] = table[row[x].toInt() and 0xFF]
            dst.position(y * dstStride); dst.put(row, 0, width)
        }
        src.rewind(); dst.rewind()
    }

    private class Tables(val y: ByteArray, val u: ByteArray, val v: ByteArray)

    private companion object {
        const val MAX_FAILURES = 3
        private val cache = java.util.concurrent.ConcurrentHashMap<CallFilter, Tables>()

        fun tablesFor(f: CallFilter): Tables? =
            if (f == CallFilter.NONE) null else cache.getOrPut(f) { buildTables(f) }

        fun clamp(v: Int): Byte = v.coerceIn(0, 255).toByte()
        fun identity(): ByteArray = ByteArray(256) { it.toByte() }

        /** Chroma table: saturation scale (tenths around neutral 128) plus a colour-axis shift. */
        fun chroma(tenths: Int, shift: Int): ByteArray =
            ByteArray(256) { i -> clamp(128 + ((i - 128) * tenths) / 10 + shift) }

        /** Smooth S-curve contrast (strength 0..1) with an optional lift for faded looks. */
        fun curve(strength: Double, lift: Int = 0, gamma: Double = 1.0): ByteArray = ByteArray(256) { i ->
            val x = Math.pow(i / 255.0, gamma)
            val s = x * x * (3 - 2 * x)
            clamp(((x + (s - x) * strength) * (255 - lift) + lift).toInt())
        }

        fun buildTables(f: CallFilter): Tables = when (f) {
            // Lifts shadows hard and softens contrast for a flattering "glow", warm skin push.
            CallFilter.BEAUTY -> Tables(
                ByteArray(256) { i -> clamp((i * 0.78 + 44).toInt()) },
                chroma(9, -4), chroma(10, 10)
            )
            CallFilter.GOLDEN -> Tables(curve(.35, lift = 10, gamma = .88), chroma(12, -26), chroma(12, 24))
            CallFilter.VIVID -> Tables(curve(.45, gamma = .95), chroma(17, 0), chroma(17, 0))
            CallFilter.MONO -> Tables(curve(.35), chroma(0, 0), chroma(0, 0))
            CallFilter.NOIR -> Tables(curve(.95, gamma = 1.12), chroma(0, 0), chroma(0, 0))
            CallFilter.SEPIA -> Tables(curve(.4, lift = 16, gamma = .95), ByteArray(256) { 104.toByte() }, ByteArray(256) { 158.toByte() })
            CallFilter.OCEAN -> Tables(curve(.4, gamma = .96), chroma(14, 30), chroma(14, -22))
            CallFilter.SUNSET -> Tables(curve(.55, gamma = 1.04), chroma(15, -20), chroma(15, 30))
            CallFilter.CYBER -> Tables(curve(.85, gamma = .92), chroma(19, 20), chroma(19, 14))
            CallFilter.PASTEL -> Tables(curve(-.35, lift = 44, gamma = .85), chroma(6, 6), chroma(6, 8))
            // Gamma brighten for dark rooms, slight cool push so faces don't go orange.
            CallFilter.NIGHT -> Tables(
                ByteArray(256) { i -> clamp((Math.pow(i / 255.0, 0.52) * 255).toInt()) },
                chroma(11, 8), chroma(11, -4)
            )
            CallFilter.NONE -> Tables(identity(), identity(), identity())
        }
    }
}

/**
 * Best-effort torch for the WebRTC Camera2 capturer. WebRTC does not expose its capture
 * request, so this re-issues the repeating request of the live Camera2Session with
 * FLASH_MODE_TORCH. Returns false when the phone/session doesn't allow it.
 */
object CallTorch {
    fun set(capturer: Any?, on: Boolean): Boolean = runCatching {
        val session = findField(capturer, "currentSession") ?: return false
        if (session.javaClass.simpleName != "Camera2Session") return false
        val captureSession = findField(session, "captureSession") as? CameraCaptureSession ?: return false
        val device = findField(session, "cameraDevice") as? CameraDevice ?: return false
        val surface = findField(session, "surface") as? Surface ?: return false
        val handler = findField(session, "cameraThreadHandler") as? Handler
        // Rebuild the same request WebRTC uses (template, frame-rate range, exposure, focus) and
        // only add the torch. The earlier version left out the frame-rate range, and on many
        // phones the stream then went black as soon as the light was switched on.
        val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
        builder.addTarget(surface)
        runCatching {
            val format = findField(session, "captureFormat")
            val framerate = findField(format, "framerate")
            val factor = (findField(session, "fpsUnitFactor") as? Int)?.takeIf { it > 0 } ?: 1
            val min = (findField(framerate, "min") as? Int) ?: 0
            val max = (findField(framerate, "max") as? Int) ?: 0
            if (max > 0) builder.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, android.util.Range(min / factor, max / factor))
        }
        builder.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
        builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
        builder.set(CaptureRequest.CONTROL_AE_LOCK, false)
        builder.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
        builder.set(CaptureRequest.FLASH_MODE, if (on) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF)
        val run = Runnable { runCatching { captureSession.setRepeatingRequest(builder.build(), null, handler) }.onFailure { Log.w("CALL_TORCH", "torch failed", it) } }
        if (handler != null) handler.post(run) else run.run()
        true
    }.onFailure { Log.w("CALL_TORCH", "Torch unavailable", it) }.getOrDefault(false)

    private fun findField(target: Any?, name: String): Any? {
        var cls: Class<*>? = target?.javaClass ?: return null
        while (cls != null) {
            runCatching { return cls!!.getDeclaredField(name).apply { isAccessible = true }.get(target) }
            cls = cls.superclass
        }
        return null
    }
}
