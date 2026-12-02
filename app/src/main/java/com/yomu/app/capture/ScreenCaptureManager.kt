package com.yomu.app.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.DisplayMetrics
import android.util.Size
import android.view.WindowManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ScreenCaptureManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    companion object {
        private const val TAG = "ScreenCapture"
        private const val CAPTURE_TIMEOUT_MS = 4_000L
        private const val CAPTURE_POLL_INTERVAL_MS = 80L
        private const val FRESH_FRAME_WAIT_MS = 300L
        private const val READER_MAX_IMAGES = 2
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var densityDpi = 0
    private var projectionManager: MediaProjectionManager? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    /** The newest frame the screen drew, held open so a still screen can still be captured (#402). */
    private var latest: Image? = null
    // Counted on the main thread; a capture asked for off it reads the count to tell a fresh frame (#573).
    @Volatile private var framesDrawn = 0L

    /** Called on the main thread for every frame the screen draws; nothing runs while the screen is still (#573). */
    var onFrame: (() -> Unit)? = null

    var isProjectionActive: Boolean = false
        private set

    fun getProjectionManager(): MediaProjectionManager {
        if (projectionManager == null) {
            projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE)
                    as MediaProjectionManager
        }
        return projectionManager!!
    }

    /** Starts capturing from [projection]; [onEnded] runs when Android ends it, such as on screen lock. */
    fun startProjection(projection: MediaProjection, onEnded: () -> Unit) {
        mediaProjection?.stop()
        mediaProjection = projection

        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                // Yomu's own stop also lands here, after this projection was already let go or replaced.
                if (mediaProjection !== projection) return
                stopProjection()
                onEnded()
            }
        }, mainHandler)

        val metrics = DisplayMetrics()
        val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        val display = windowManager.defaultDisplay
        display.getRealMetrics(metrics)

        densityDpi = metrics.densityDpi
        val width = metrics.widthPixels
        val height = metrics.heightPixels

        imageReader = newReader(width, height)

        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "YomuScreenCapture",
            width, height, densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            mainHandler
        )

        isProjectionActive = true
    }

    /**
     * Captures the screen at [size] from now on, as the display reports after the screen turns, and returns true when
     * it did: a page captured before then no longer has the screen's shape. Returns false and changes nothing when no
     * capture is running, or when the capture already has that size, so its reader keeps the frame a still screen is
     * captured from.
     */
    fun resizeTo(size: Size): Boolean {
        val display = virtualDisplay ?: return false
        val oldReader = imageReader ?: return false
        if (oldReader.width == size.width && oldReader.height == size.height) return false

        val reader = newReader(size.width, size.height)
        // The system fits the mirrored screen into the surface the display holds when it is resized.
        display.surface = reader.surface
        display.resize(size.width, size.height, densityDpi)
        dropLatest()
        oldReader.close()
        imageReader = reader
        Log.i(TAG, "capture now ${size.width}x${size.height} to match the display")
        return true
    }

    private fun newReader(width: Int, height: Int): ImageReader =
        ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, READER_MAX_IMAGES).apply {
            setOnImageAvailableListener(::keepNewest, mainHandler)
        }

    /** Holds the frame just drawn in place of the one before, so the reader keeps taking frames, and reports it. */
    private fun keepNewest(reader: ImageReader) {
        // One frame is held, so this takes the next of at most one more, and never fails for having too many.
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return
        latest?.close()
        latest = image
        framesDrawn++
        onFrame?.invoke()
    }

    /**
     * Hands [read] the newest frame's pixels where they lie, with no copy, and returns its answer, or null while no
     * frame is held. Call it on the main thread, where the frame is replaced, and keep nothing of the pixels: auto mode
     * checks every settled screen this way, and copies a frame only once it shows a new page (#573).
     */
    fun <T> readNewest(read: (FramePixels) -> T): T? {
        val image = latest ?: return null
        val plane = image.planes[0]
        return read(RgbaPlane(image.width, image.height, plane.buffer, plane.rowStride, plane.pixelStride))
    }

    private fun dropLatest() {
        latest?.close()
        latest = null
    }

    /**
     * Hands [onBitmapReady] a frame drawn after this call when [fresh], else the newest frame at once. The newest
     * frame from before the call can show an overlay removed just now, such as the reading panel closed by
     * "Translate again" (#402). If nothing is drawn within [FRESH_FRAME_WAIT_MS] the screen has not changed, so that
     * frame is current. Auto mode asks for a frame once the screen has been still, so the newest one is current.
     */
    fun captureScreen(fresh: Boolean = true, onBitmapReady: (Bitmap?) -> Unit) {
        if (!isProjectionActive || imageReader == null) {
            Log.i(TAG, "capture projectionActive=$isProjectionActive attempts=0 gotFrame=false width=0 height=0 timeoutFired=false")
            onBitmapReady(null)
            return
        }

        var attempts = 0
        val startTimeMs = System.currentTimeMillis()
        val framesBefore = framesDrawn

        fun finish(bitmap: Bitmap?, timeoutFired: Boolean) {
            Log.i(
                TAG,
                "capture projectionActive=$isProjectionActive attempts=$attempts gotFrame=${bitmap != null} " +
                    "width=${bitmap?.width ?: 0} height=${bitmap?.height ?: 0} timeoutFired=$timeoutFired"
            )
            onBitmapReady(bitmap)
        }

        val pollRunnable = object : Runnable {
            override fun run() {
                attempts += 1
                if (!isProjectionActive) {
                    finish(bitmap = null, timeoutFired = false)
                    return
                }
                val frame = latest
                val elapsedMs = System.currentTimeMillis() - startTimeMs
                when {
                    frame != null && (!fresh || framesDrawn > framesBefore) -> finish(toBitmap(frame), timeoutFired = false)
                    frame != null && elapsedMs >= FRESH_FRAME_WAIT_MS -> {
                        Log.i(TAG, "capture screen unchanged, using the frame drawn before the request")
                        finish(toBitmap(frame), timeoutFired = false)
                    }
                    elapsedMs >= CAPTURE_TIMEOUT_MS -> finish(bitmap = null, timeoutFired = true)
                    else -> mainHandler.postDelayed(this, CAPTURE_POLL_INTERVAL_MS)
                }
            }
        }

        if (fresh) mainHandler.postDelayed(pollRunnable, CAPTURE_POLL_INTERVAL_MS) else mainHandler.post(pollRunnable)
    }

    /** Copies [image] into a bitmap of its size; the image stays open, as the newest frame. */
    private fun toBitmap(image: Image): Bitmap? = try {
        val plane = image.planes[0]
        val rowPadding = plane.rowStride - plane.pixelStride * image.width
        val bitmap = Bitmap.createBitmap(image.width + rowPadding / plane.pixelStride, image.height, Bitmap.Config.ARGB_8888)
        // The buffer is shared by every copy of this frame, so read it from its start each time.
        bitmap.copyPixelsFromBuffer(plane.buffer.rewind())
        val cropped = Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height)
        if (cropped !== bitmap) bitmap.recycle()
        cropped
    } catch (_: Exception) {
        // A frame let go when the screen turned or sharing stopped has no pixels left to copy.
        null
    }

    fun stopProjection() {
        virtualDisplay?.release()
        virtualDisplay = null
        dropLatest()
        imageReader?.close()
        imageReader = null
        mediaProjection?.stop()
        mediaProjection = null
        isProjectionActive = false
    }
}
