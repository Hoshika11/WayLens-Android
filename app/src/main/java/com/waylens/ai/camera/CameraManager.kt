package com.waylens.ai.camera

import android.content.Context
import android.util.Log
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.waylens.ai.detection.ObjectDetector
import com.waylens.ai.ocr.TextRecognizer
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * CameraManager — manages the full CameraX lifecycle for WayLens AI.
 *
 * Milestone 4: Wires both [ObjectDetector] (real ML Kit object detection) and
 * [TextRecognizer] (real ML Kit OCR) into the [WayLensImageAnalyzer] pipeline.
 *
 * Design decisions:
 * - Uses a single-thread [ExecutorService] for [ImageAnalysis] so analysis
 *   never blocks the main thread.
 * - Prefers [CameraSelector.DEFAULT_BACK_CAMERA] for environmental understanding.
 * - Uses [ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST] so slow analyzers drop frames
 *   rather than accumulating a backlog.
 * - [bindCamera] is idempotent — safe to call multiple times; it unbinds first.
 * - [stopCamera] unbinds all use cases without shutting down the executor,
 *   allowing the camera to be restarted without recreating this object.
 * - [shutdown] fully releases all resources — call from the owning scope's
 *   onCleared / onDestroy. Do not use after calling [shutdown].
 */
class CameraManager(private val context: Context) {

    // Background executor for ImageAnalysis — one thread is enough
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var analyzer: WayLensImageAnalyzer? = null

    @Volatile private var _isCameraRunning = false

    /**
     * Bind CameraX [Preview] and [ImageAnalysis] use cases to the given [lifecycleOwner].
     * The camera starts immediately and streams to [previewView].
     *
     * @param lifecycleOwner Owner that controls the camera lifecycle
     * @param previewView Surface that receives the camera preview stream
     * @param objectDetector Initialised [ObjectDetector] for on-device inference (nullable)
     * @param textRecognizer Initialised [TextRecognizer] for on-device OCR (nullable)
     * @param onFrameCount Callback for periodic frame-count updates (on analysis thread)
     * @param onError Called on the main thread if the camera fails to bind
     */
    fun bindCamera(
        lifecycleOwner: LifecycleOwner,
        previewView: PreviewView,
        objectDetector: ObjectDetector? = null,
        textRecognizer: TextRecognizer? = null,
        onFrameCount: ((Long) -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider

                // Build Preview use case — streams to PreviewView surface
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                // Build WayLensImageAnalyzer with ObjectDetector and TextRecognizer
                analyzer = WayLensImageAnalyzer(
                    objectDetector = objectDetector,
                    textRecognizer = textRecognizer,
                    onFrameCount = onFrameCount
                )

                // Build ImageAnalysis use case
                // - KEEP_ONLY_LATEST: drop queued frames if the executor is busy
                // - YUV_420_888 is the standard format for ML Kit InputImage.fromMediaImage()
                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()
                    .also { it.setAnalyzer(analysisExecutor, analyzer!!) }

                // Prefer rear camera — WayLens is for environmental understanding
                val cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA

                // Unbind any existing use cases before rebinding
                provider.unbindAll()

                // Bind all use cases to the lifecycle owner
                camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    cameraSelector,
                    preview,
                    imageAnalysis
                )
                _isCameraRunning = true

                Log.d(TAG, "Camera bound — rear camera active, " +
                        "objectDetector=${objectDetector != null}, textRecognizer=${textRecognizer != null}")

            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind camera use cases", e)
                val message = when {
                    e.message?.contains("No cameras") == true ->
                        "No rear camera available on this device."
                    else ->
                        "Camera failed to start: ${e.localizedMessage}"
                }
                onError?.invoke(message)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    /**
     * Trigger OCR analysis on the next frame received by the analyzer.
     */
    fun requestOcr() {
        analyzer?.requestOcr()
    }

    /**
     * Stop the camera by unbinding all use cases.
     * Resources (executor, provider) are kept alive so [bindCamera] can be called again.
     * Frames will stop immediately.
     */
    fun stopCamera() {
        cameraProvider?.unbindAll()
        analyzer?.resetFrameCount()
        camera = null
        _isCameraRunning = false
        Log.d(TAG, "Camera unbound — all use cases released")
    }

    /**
     * Fully release all camera resources.
     * Call from ViewModel.onCleared() or Activity.onDestroy().
     * Do not call [bindCamera] or [stopCamera] after this.
     */
    fun shutdown() {
        stopCamera()
        analysisExecutor.shutdown()
        cameraProvider = null
        Log.d(TAG, "CameraManager shut down")
    }

    /** True if use cases are currently bound to a lifecycle. */
    val isCameraRunning: Boolean
        get() = _isCameraRunning

    companion object {
        private const val TAG = "WayLens_Camera"
    }
}
