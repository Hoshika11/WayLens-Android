package com.waylens.ai.detection

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.waylens.ai.data.DetectionResult
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.FloatBuffer
import java.util.Collections

/**
 * ObjectDetector — wraps official YOLO11n on-device inference using ONNX Runtime for WayLens AI.
 *
 * Milestone 3: REAL on-device YOLO11n object detection.
 *
 * Model characteristics:
 * - Runtime:  ONNX Runtime Android (`onnxruntime-android:1.20.0`)
 * - Model:    Official lightweight YOLO11n (`yolo11n.onnx`, 640×640 input, 80 COCO classes)
 * - Input:    [1, 3, 640, 640] float32 normalized [0.0, 1.0] in CHW planar format
 * - Output:   [1, 84, 8400] float32 (4 bbox coords [cx, cy, w, h] + 80 class confidence scores)
 * - Postproc: Confidence thresholding, coordinate scaling to source aspect ratio, and NMS (IoU 0.45)
 * - Contract: Produces [DetectionResult] with genuine COCO labels (Person, Chair, Laptop, etc.)
 */
class ObjectDetector(
    private val context: Context,
    private val depthEstimator: com.waylens.ai.depth.DepthEstimator? = null,
    private val objectTracker: com.waylens.ai.tracking.ObjectTracker? = null
) {

    private var ortEnvironment: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var inputName: String? = null
    private val labels = mutableListOf<String>()

    @Volatile
    private var isInitialized = false
    private var confidenceThreshold = 0.35f
    private val nmsIouThreshold = 0.45f

    private val mainHandler = Handler(Looper.getMainLooper())

    // Callback invoked on the Main UI Thread with genuine detection results
    var onResults: ((List<DetectionResult>) -> Unit)? = null

    /**
     * Initialize the ONNX Runtime environment, load the YOLO11n model and COCO labels.
     */
    fun initialize() {
        if (isInitialized) return
        try {
            Log.d(TAG, "Initializing ONNX Runtime for YOLO11n...")
            ortEnvironment = OrtEnvironment.getEnvironment()

            val sessionOptions = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }

            // Load official YOLO11n ONNX model from assets
            val modelBytes = context.assets.open(MODEL_FILE_NAME).use { it.readBytes() }
            ortSession = ortEnvironment?.createSession(modelBytes, sessionOptions)

            inputName = ortSession?.inputNames?.iterator()?.next()
            Log.d(TAG, "YOLO11n model loaded successfully. Input name: $inputName")

            // Load COCO 80 class labels
            labels.clear()
            context.assets.open(LABELS_FILE_NAME).use { stream ->
                BufferedReader(InputStreamReader(stream)).forEachLine { line ->
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty()) {
                        labels.add(trimmed)
                    }
                }
            }
            Log.d(TAG, "Loaded ${labels.size} COCO labels for YOLO11n")

            isInitialized = true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize YOLO11n ONNX Runtime detector", e)
            isInitialized = false
        }
    }

    /**
     * Process an incoming CameraX [ImageProxy] frame on the analysis thread.
     * Guaranteed to invoke [onComplete] upon finishing so the [ImageProxy] is closed.
     */
    fun processFrame(
        imageProxy: ImageProxy,
        onComplete: (() -> Unit)? = null
    ) {
        val session = ortSession
        val env = ortEnvironment
        val inName = inputName

        if (!isInitialized || session == null || env == null || inName == null) {
            onComplete?.invoke()
            return
        }

        try {
            val rotationDegrees = imageProxy.imageInfo.rotationDegrees
            val bitmap = imageProxy.toBitmap()

            // Handle rotation if needed
            val rotatedBitmap = if (rotationDegrees != 0) {
                val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            } else {
                bitmap
            }

            val origWidth = rotatedBitmap.width.toFloat()
            val origHeight = rotatedBitmap.height.toFloat()

            // Preprocessing: Resize to 640x640
            val resizedBitmap = Bitmap.createScaledBitmap(rotatedBitmap, INPUT_SIZE, INPUT_SIZE, true)

            // Extract pixels and create planar CHW FloatBuffer
            val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            resizedBitmap.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

            val floatBuffer = FloatBuffer.allocate(1 * 3 * INPUT_SIZE * INPUT_SIZE)
            val numPixels = INPUT_SIZE * INPUT_SIZE

            // R channel
            for (i in 0 until numPixels) {
                floatBuffer.put(((pixels[i] shr 16) and 0xFF) / 255.0f)
            }
            // G channel
            for (i in 0 until numPixels) {
                floatBuffer.put(((pixels[i] shr 8) and 0xFF) / 255.0f)
            }
            // B channel
            for (i in 0 until numPixels) {
                floatBuffer.put((pixels[i] and 0xFF) / 255.0f)
            }
            floatBuffer.flip()

            // Run YOLO11n Inference
            val inputTensor = OnnxTensor.createTensor(env, floatBuffer, longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))
            inputTensor.use { tensor ->
                val output = session.run(Collections.singletonMap(inName, tensor))
                output.use { result ->
                    val rawOutput = result[0].value
                    val detections = parseYoloOutput(rawOutput, origWidth, origHeight)
                    val depthEnriched = if (depthEstimator != null && detections.isNotEmpty()) {
                        depthEstimator.processFrame(rotatedBitmap, detections)
                    } else {
                        detections
                    }
                    val finalDetections = if (objectTracker != null) {
                        objectTracker.update(depthEnriched)
                    } else {
                        depthEnriched
                    }
                    mainHandler.post {
                        onResults?.invoke(finalDetections)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "YOLO11n inference error", e)
            mainHandler.post {
                onResults?.invoke(emptyList())
            }
        } finally {
            onComplete?.invoke()
        }
    }

    /**
     * Backward-compatible bridge for analyzers passing [InputImage] or [ImageProxy].
     */
    fun processImage(
        inputImage: InputImage,
        onComplete: (() -> Unit)? = null
    ) {
        val mediaImage = inputImage.mediaImage
        val bitmap = inputImage.bitmapInternal
        if (bitmap != null) {
            processBitmap(bitmap, inputImage.rotationDegrees, onComplete)
        } else {
            onComplete?.invoke()
        }
    }

    /**
     * Process a raw Bitmap with given rotation.
     */
    fun processBitmap(
        bitmap: Bitmap,
        rotationDegrees: Int,
        onComplete: (() -> Unit)? = null
    ) {
        val session = ortSession
        val env = ortEnvironment
        val inName = inputName

        if (!isInitialized || session == null || env == null || inName == null) {
            onComplete?.invoke()
            return
        }

        try {
            val rotatedBitmap = if (rotationDegrees != 0) {
                val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            } else {
                bitmap
            }

            val origWidth = rotatedBitmap.width.toFloat()
            val origHeight = rotatedBitmap.height.toFloat()

            val resizedBitmap = Bitmap.createScaledBitmap(rotatedBitmap, INPUT_SIZE, INPUT_SIZE, true)
            val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            resizedBitmap.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

            val floatBuffer = FloatBuffer.allocate(1 * 3 * INPUT_SIZE * INPUT_SIZE)
            val numPixels = INPUT_SIZE * INPUT_SIZE

            for (i in 0 until numPixels) {
                floatBuffer.put(((pixels[i] shr 16) and 0xFF) / 255.0f)
            }
            for (i in 0 until numPixels) {
                floatBuffer.put(((pixels[i] shr 8) and 0xFF) / 255.0f)
            }
            for (i in 0 until numPixels) {
                floatBuffer.put((pixels[i] and 0xFF) / 255.0f)
            }
            floatBuffer.flip()

            val inputTensor = OnnxTensor.createTensor(env, floatBuffer, longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))
            inputTensor.use { tensor ->
                val output = session.run(Collections.singletonMap(inName, tensor))
                output.use { result ->
                    val rawOutput = result[0].value
                    val detections = parseYoloOutput(rawOutput, origWidth, origHeight)
                    mainHandler.post {
                        onResults?.invoke(detections)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "YOLO11n bitmap inference error", e)
            mainHandler.post {
                onResults?.invoke(emptyList())
            }
        } finally {
            onComplete?.invoke()
        }
    }

    /**
     * Parse YOLO11 output tensor `[1, 84, 8400]` into [DetectionResult] items with NMS.
     */
    private fun parseYoloOutput(
        rawOutput: Any?,
        origWidth: Float,
        origHeight: Float
    ): List<DetectionResult> {
        if (rawOutput !is Array<*>) return emptyList()

        @Suppress("UNCHECKED_CAST")
        val array3D = rawOutput as? Array<Array<FloatArray>> ?: return emptyList()
        val data = array3D[0] // shape [84, 8400]

        val numChannels = data.size // 84
        if (numChannels < 5) return emptyList()
        val numPredictions = data[0].size // 8400
        val numClasses = numChannels - 4 // 80

        val candidates = mutableListOf<RawDetection>()
        val scaleX = origWidth / INPUT_SIZE.toFloat()
        val scaleY = origHeight / INPUT_SIZE.toFloat()

        for (i in 0 until numPredictions) {
            var maxScore = 0f
            var maxClassId = -1

            for (c in 0 until numClasses) {
                val score = data[4 + c][i]
                if (score > maxScore) {
                    maxScore = score
                    maxClassId = c
                }
            }

            if (maxScore >= confidenceThreshold && maxClassId >= 0) {
                val cx = data[0][i]
                val cy = data[1][i]
                val w = data[2][i]
                val h = data[3][i]

                val leftScaled = cx - w / 2f
                val topScaled = cy - h / 2f
                val rightScaled = cx + w / 2f
                val bottomScaled = cy + h / 2f

                val left = (leftScaled * scaleX).coerceIn(0f, origWidth)
                val top = (topScaled * scaleY).coerceIn(0f, origHeight)
                val right = (rightScaled * scaleX).coerceIn(0f, origWidth)
                val bottom = (bottomScaled * scaleY).coerceIn(0f, origHeight)

                candidates.add(
                    RawDetection(
                        rect = RectF(left, top, right, bottom),
                        confidence = maxScore,
                        classId = maxClassId
                    )
                )
            }
        }

        // Apply Non-Maximum Suppression (NMS)
        val nmsResults = applyNms(candidates, nmsIouThreshold)

        // Convert to DetectionResult objects with normalized [0.0..1.0] coordinates & real COCO class labels
        return nmsResults.map { raw ->
            val rawLabel = labels.getOrElse(raw.classId) { "Object" }
            val formattedLabel = rawLabel.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

            // Normalize coordinates to [0.0, 1.0] relative to rotated frame dimensions
            val normLeft = (raw.rect.left / origWidth).coerceIn(0f, 1f)
            val normTop = (raw.rect.top / origHeight).coerceIn(0f, 1f)
            val normRight = (raw.rect.right / origWidth).coerceIn(0f, 1f)
            val normBottom = (raw.rect.bottom / origHeight).coerceIn(0f, 1f)
            val normalizedBox = RectF(normLeft, normTop, normRight, normBottom)

            val spatialPos = com.waylens.ai.data.SpatialPosition.fromBoundingBox(normalizedBox.centerX(), 1.0f)
            DetectionResult(
                label = formattedLabel,
                confidence = raw.confidence,
                boundingBox = normalizedBox,
                spatialPosition = spatialPos,
                trackingId = null,
                timestamp = System.currentTimeMillis()
            )
        }
    }

    /**
     * Non-Maximum Suppression (NMS) algorithm.
     */
    private fun applyNms(
        detections: List<RawDetection>,
        iouThreshold: Float
    ): List<RawDetection> {
        val sorted = detections.sortedByDescending { it.confidence }
        val selected = mutableListOf<RawDetection>()

        for (current in sorted) {
            var shouldKeep = true
            for (chosen in selected) {
                if (calculateIoU(current.rect, chosen.rect) > iouThreshold) {
                    shouldKeep = false
                    break
                }
            }
            if (shouldKeep) {
                selected.add(current)
            }
        }
        return selected
    }

    private fun calculateIoU(a: RectF, b: RectF): Float {
        val intersectionLeft = maxOf(a.left, b.left)
        val intersectionTop = maxOf(a.top, b.top)
        val intersectionRight = minOf(a.right, b.right)
        val intersectionBottom = minOf(a.bottom, b.bottom)

        val intersectionArea = maxOf(0f, intersectionRight - intersectionLeft) * maxOf(0f, intersectionBottom - intersectionTop)
        val areaA = (a.right - a.left) * (a.bottom - a.top)
        val areaB = (b.right - b.left) * (b.bottom - b.top)
        val unionArea = areaA + areaB - intersectionArea

        return if (unionArea > 0f) intersectionArea / unionArea else 0f
    }

    fun setConfidenceThreshold(threshold: Float) {
        confidenceThreshold = threshold.coerceIn(0.1f, 1.0f)
    }

    fun close() {
        try {
            ortSession?.close()
            ortEnvironment?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing YOLO11n ONNX session", e)
        } finally {
            ortSession = null
            ortEnvironment = null
            isInitialized = false
            onResults = null
            Log.d(TAG, "ObjectDetector closed")
        }
    }

    private data class RawDetection(
        val rect: RectF,
        val confidence: Float,
        val classId: Int
    )

    companion object {
        private const val TAG = "WayLens_YOLO11n"
        private const val MODEL_FILE_NAME = "yolo11n.onnx"
        private const val LABELS_FILE_NAME = "coco_labels.txt"
        private const val INPUT_SIZE = 640
    }
}
