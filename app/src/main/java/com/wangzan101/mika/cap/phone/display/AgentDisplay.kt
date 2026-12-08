package com.wangzan101.mika.cap.phone.display

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.wangzan101.mika.shell.IMikaShell
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.ByteArrayOutputStream
import com.wangzan101.mika.core.cap.phone.game.GamePixels
import java.util.concurrent.atomic.AtomicInteger

/**
 * Agent 专用的虚拟屏。画面输出到本进程的 ImageReader,截图不依赖无障碍截图接口。
 * 预览最多10Hz；按需RGB控制最多约30Hz。未采样帧立即获取并关闭，避免限速把渲染队列堵住。
 */
class AgentDisplay(
    private val shell: IMikaShell,
    private val bufferWidth: Int,
    private val bufferHeight: Int,
    dpi: Int,
    private val displayManager: DisplayManager,
) {
    private val thread = HandlerThread("agent-display").apply { start() }
    private val handler = Handler(thread.looper)
    private val reader = ImageReader.newInstance(bufferWidth, bufferHeight, PixelFormat.RGBA_8888, 2)

    val displayId: Int

    // ImageReader 始终是建屏时的物理尺寸;应用的逻辑坐标随虚拟屏旋转,与主屏的方向无关。
    private val geometry get() = DisplayFrameGeometry(bufferWidth, bufferHeight,
        displayManager.getDisplay(displayId)?.rotation ?: Surface.ROTATION_0)
    val width: Int get() = geometry.width
    val height: Int get() = geometry.height

    private val _frames = MutableStateFlow<Bitmap?>(null)
    /** 实时画面:限速 ≤10 帧/秒,缩到短边 ≤360。 */
    val frames: StateFlow<Bitmap?> = _frames.asStateFlow()
    data class RealtimeFrame(val id: Long, val timestampNanos: Long, val readyAtMs: Long,
                             val width: Int, val height: Int, val pixels: GamePixels)
    private val _realtimeFrames = MutableStateFlow<RealtimeFrame?>(null)
    val realtimeFrames: StateFlow<RealtimeFrame?> = _realtimeFrames.asStateFlow()
    private val realtimeReaders = AtomicInteger()
    @Volatile private var realtimeIntervalMs = 33L
    private var lastPreviewAt = 0L
    /** Reference-counted demand; fast copies stop when the bounded game session ends. */
    fun realtime(intervalMs: Int): AutoCloseable {
        realtimeIntervalMs = intervalMs.coerceIn(33, 1000).toLong()
        realtimeReaders.incrementAndGet()
        handler.post {
            handler.removeCallbacks(process); pending = false; schedule()
        }
        val closed = java.util.concurrent.atomic.AtomicBoolean()
        return AutoCloseable { if (closed.compareAndSet(false, true) && realtimeReaders.decrementAndGet() == 0) _realtimeFrames.value = null }
    }

    private val frameLock = Any()
    private var fullFrame: Bitmap? = null // 带行填充的整帧,宽 = rowStride / pixelStride
    private var hasFrame = false
    private var frameGeometry = DisplayFrameGeometry(bufferWidth, bufferHeight, Surface.ROTATION_0)
    private var lastProcessedAt = 0L
    private var pending = false
    /** 虚拟屏生产者的单调时钟纳秒时间戳，与整帧和缩略帧一起在 frameLock 下发布。 */
    private var frameTimestampNanos = 0L
    private var producerFrames = 0L
    private var captureErrors = 0L
    @Volatile private var released = false

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

    private val process = Runnable {
        pending = false
        processLatest()
    }

    init {
        val id = try {
            shell.createDisplay(reader.surface, bufferWidth, bufferHeight, dpi)
        } catch (t: Throwable) {
            closeLocal()
            throw t
        }
        if (id < 0) {
            closeLocal()
            throw IllegalStateException("createDisplay failed")
        }
        displayId = id
        reader.setOnImageAvailableListener({ schedule() }, handler)
        // 建屏期间可能已经有帧排进来;先有正确的屏号,再处理这些帧。
        handler.post { schedule() }
    }

    private fun schedule() {
        if (pending || released) return
        pending = true
        handler.post(process)
    }

    private fun processLatest() {
        if (released) return
        val image = try {
            reader.acquireLatestImage()
        } catch (t: Throwable) {
            // 没拿到新帧时沿用现有null/新鲜度保护;留下取帧失败证据,不把旧帧当新帧。
            Log.w(TAG, "acquireLatestImage failed: ${t.javaClass.simpleName}", t)
            synchronized(frameLock) { captureErrors++ }
            null
        } ?: return
        try {
            val now = SystemClock.uptimeMillis()
            val interval = if (realtimeReaders.get() > 0) realtimeIntervalMs else FRAME_INTERVAL_MS
            // Always drain first. Throttle CPU copies, not the game's Surface producer.
            if (hasFrame && now - lastProcessedAt < interval) return
            lastProcessedAt = now
            val plane = image.planes[0]
            val strideWidth = plane.rowStride / plane.pixelStride
            val capturedGeometry = geometry
            synchronized(frameLock) {
                var bmp = fullFrame
                if (bmp == null || bmp.width != strideWidth) {
                    bmp?.recycle()
                    bmp = Bitmap.createBitmap(strideWidth, bufferHeight, Bitmap.Config.ARGB_8888)
                    fullFrame = bmp
                }
                bmp!!.copyPixelsFromBuffer(plane.buffer.rewind())
                hasFrame = true
                // 限速或线程调度会延后消费，不能把复制位图的时刻记成帧时刻。
                frameTimestampNanos = image.timestamp
                producerFrames++
                frameGeometry = capturedGeometry
                if (realtimeReaders.get() > 0) {
                    val maxWidth = minOf(capturedGeometry.width, (640.0 * capturedGeometry.width /
                        maxOf(capturedGeometry.width, capturedGeometry.height)).toInt())
                    val small = uprightDisplayFrame(bmp, capturedGeometry, maxWidth, paint)
                    try {
                        val rgb = IntArray(small.width * small.height)
                        small.getPixels(rgb, 0, small.width, 0, 0, small.width, small.height)
                        _realtimeFrames.value = RealtimeFrame(producerFrames, image.timestamp, System.nanoTime() / 1_000_000,
                            capturedGeometry.width, capturedGeometry.height, GamePixels(small.width, small.height, rgb))
                    } finally { small.recycle() }
                }
                val previewAt = SystemClock.uptimeMillis()
                if (previewAt - lastPreviewAt >= FRAME_INTERVAL_MS || _frames.value == null) {
                    lastPreviewAt = previewAt
                    _frames.value = uprightDisplayFrame(bmp, capturedGeometry, capturedGeometry.previewWidth(PREVIEW_SHORT_SIDE), paint)
                }
            }
        } catch (t: Exception) {
            synchronized(frameLock) { captureErrors++; hasFrame = false; _frames.value = null }
            Log.w(TAG, "Frame processing failed: ${t.javaClass.simpleName}")
        } finally {
            image.close()
        }
    }

    /** 最新一帧的整幅 PNG;还没收到画面时返回 null。 */
    fun latestFramePng(): ByteArray? {
        val crop = latestFrameBitmap() ?: return null
        return try {
            ByteArrayOutputStream().also { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        } finally {
            crop.recycle()
        }
    }

    /** 最新已发布帧的单调时钟纳秒时间戳。 */
    fun lastFrameAt(): Long? = synchronized(frameLock) {
        frameTimestampNanos.takeIf { !released && hasFrame && it > 0 }
    }
    data class CaptureStats(val frames: Long, val errors: Long, val timestampNanos: Long?, val released: Boolean)
    fun captureStats() = synchronized(frameLock) {
        CaptureStats(producerFrames, captureErrors, frameTimestampNanos.takeIf { it > 0 }, released)
    }

    /** OCR 使用原始尺寸的画面副本，避免 PNG 编码和解码；调用方负责 recycle。 */
    fun latestFrameBitmap(): Bitmap? = synchronized(frameLock) {
        val bmp = fullFrame
        if (!hasFrame || bmp == null) null else uprightDisplayFrame(bmp, frameGeometry, paint = paint)
    }

    fun release() {
        if (released) return
        released = true
        runCatching { shell.releaseDisplay(displayId) }
        closeLocal()
        _frames.value = null
        _realtimeFrames.value = null
    }

    private fun closeLocal() {
        released = true
        handler.removeCallbacksAndMessages(null)
        // 在帧线程上收尾,避免与正在处理的帧并发
        handler.post {
            reader.close()
            synchronized(frameLock) {
                fullFrame?.recycle()
                fullFrame = null
                hasFrame = false
            }
        }
        thread.quitSafely()
    }

    private companion object {
        const val TAG = "AgentDisplay"
        const val PREVIEW_SHORT_SIDE = 360
        const val FRAME_INTERVAL_MS = 100L
    }
}
