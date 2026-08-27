package com.waylens.ai.camera

import android.util.Log
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.waylens.ai.detection.ObjectDetector
import com.waylens.ai.ocr.TextRecognizer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * WayLensImageAnalyzer — CameraX ImageAnalysis.Analyzer for WayLens AI.
 *
 * Milestone 4: Dual-pipeline analyzer supporting:
 * 1. Continuous on-device Object Detection ([ObjectDetector])
 * 2. On-demand on-device Text Recognition / OCR ([TextRecognizer])
 *
 * Key design decisions:
 *
 * **ImageProxy lifecycle**: Every single [ImageProxy] is closed exactly once.
 * - On discarded / skipped frames: closed immediately synchronously.
 * - On processed frames: closed inside ML Kit's `addOnCompleteListener` after inference.
 *
 * **Back-pressure**: [ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST] drops stale frames automatically.
 *
 * **On-demand OCR**: [requestOcr] sets a thread-safe atomic flag. The next incoming frame is
 * captured for OCR processing, ensuring fresh visual data with zero lag.
 *
 * **Thread safety**: [analyze] is invoked on the background executor thread. Inference is
 * offloaded to ML Kit worker pools, keeping the UI thread completely unblocked.
 *
 * @param objectDetector Initialised [ObjectDetector] for real inference (nullable)
 * @param textRecognizer Initialised [TextRecognizer] for real OCR inference (nullable)
 * @param onFrameCount Callback called every [FRAME_COUNT_INTERVAL] frames for UI diagnostics
 */
class WayLensImageAnalyzer(
    private val objectDetector: ObjectDetector? = null,
    private val textRecognizer: TextRecognizer? = null,
    private val onFrameCount: ((Long) -> Unit)? = null
) : ImageAnalysis.Analyzer {

    private val frameCounter = AtomicInteger(0)
    private val isOcrRequested = AtomicBoolean(false)

    /**
     * Trigger on-demand OCR analysis on the next available camera frame.
     */
    fun requestOcr() {
        isOcrRequested.set(true)
        Log.d(TAG, "OCR requested on next frame")
    }

    override fun analyze(image: ImageProxy) {
        val count = frameCounter.incrementAndGet()

        // Diagnostic log every 30 frames
        if (count % 30 == 0) {
            Log.d(TAG, "Frame $count — ${image.width}×${image.height} " +
                    "format=${image.format} rotation=${image.imageInfo.rotationDegrees}°")
        }

        // Periodic frame count callback
        if (count % FRAME_COUNT_INTERVAL == 0) {
            onFrameCount?.invoke(count.toLong())
        }

        val mediaImage = image.image
        if (mediaImage == null) {
            Log.w(TAG, "ImageProxy.image was null — closing frame")
            image.close()
            return
        }

        val inputImage = try {
            InputImage.fromMediaImage(mediaImage, image.imageInfo.rotationDegrees)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create InputImage from frame", e)
            image.close()
            return
        }

        // 1. Check if user requested on-demand OCR
        if (isOcrRequested.compareAndSet(true, false)) {
            val ocr = textRecognizer
            if (ocr != null) {
                Log.d(TAG, "Processing frame $count for OCR")
                ocr.processImage(inputImage) {
                    image.close()
                }
                return
            }
        }

        // 2. Continuous Object Detection pipeline
        val detector = objectDetector
        if (detector == null) {
            image.close()
            return
        }

        // Throttle: skip every other frame to keep object detection at ≤15fps
        if (count % 2 != 0) {
            image.close()
            return
        }

        // Process real on-device YOLO11n object detection and close frame upon completion
        detector.processFrame(image) {
            image.close()
        }
    }

    /** Total frames delivered to the analyzer since creation. */
    fun getFrameCount(): Long = frameCounter.get().toLong()

    /** Reset the frame counter. */
    fun resetFrameCount() {
        frameCounter.set(0)
        isOcrRequested.set(false)
    }

    companion object {
        private const val TAG = "WayLens_Analyzer"
        private const val FRAME_COUNT_INTERVAL = 90
    }
}
