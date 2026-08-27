package com.waylens.ai.depth

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.waylens.ai.data.DetectionResult
import com.waylens.ai.data.ProximityBand
import java.io.File
import java.io.FileOutputStream
import java.nio.FloatBuffer
import java.util.concurrent.ConcurrentHashMap

/**
 * DepthEstimator — executes on-device monocular relative depth estimation using MiDaS v2.1 Small ONNX.
 *
 * Milestone 8.2: Stability Refinement:
 * 1. Temporal smoothing (Exponential Moving Average) to eliminate frame-to-frame jitter.
 * 2. Hysteresis thresholding on band transitions to prevent boundary flickering.
 * 3. Rejection of tiny / degenerate bounding boxes (< 4% of frame dimension) where depth sampling is noisy.
 * 4. Safe fallback on flat / zero-variance depth maps.
 *
 * NOTE: Monocular depth models produce relative scene depth/disparity, not metric distances.
 */
class DepthEstimator(private val context: Context) {

    private var ortEnv: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var isInitialized = false

    // Tracked proximity history for temporal smoothing & hysteresis per spatial location
    private val historyMap = ConcurrentHashMap<String, TrackedProximity>()

    private data class TrackedProximity(
        var smoothedScore: Float,
        var currentBand: ProximityBand,
        var lastUpdatedMs: Long
    )

    companion object {
        private const val TAG = "WayLens_Depth"
        private const val MODEL_ASSET = "midas_v21_small.onnx"
        private const val INPUT_SIZE = 256

        // Minimum box size to sample depth (avoids tiny noise artifacts)
        private const val MIN_BOX_WIDTH = 0.04f
        private const val MIN_BOX_HEIGHT = 0.04f
        private const val MIN_BOX_AREA = 0.002f

        // Exponential smoothing factor: 0.45 balances fast response with jitter suppression
        private const val EMA_ALPHA = 0.45f

        // Prune tracked history older than 1.5 seconds
        private const val TRACK_EXPIRY_MS = 1500L

        // ImageNet normalization constants for MiDaS
        private const val MEAN_R = 0.485f
        private const val MEAN_G = 0.456f
        private const val MEAN_B = 0.406f
        private const val STD_R = 0.229f
        private const val STD_G = 0.224f
        private const val STD_B = 0.225f
    }

    /**
     * Initializes the ONNX Runtime session for MiDaS.
     */
    fun initialize(): Boolean {
        if (isInitialized) return true
        return try {
            val env = OrtEnvironment.getEnvironment()
            ortEnv = env

            val modelFile = copyAssetToFile(MODEL_ASSET)
            val sessionOptions = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            }

            ortSession = env.createSession(modelFile.absolutePath, sessionOptions)
            isInitialized = true
            Log.i(TAG, "MiDaS v2.1 Small DepthEstimator initialized with temporal smoothing & hysteresis")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize DepthEstimator", e)
            isInitialized = false
            false
        }
    }

    /**
     * Estimates relative depth for a list of YOLO11n detection results from a camera frame bitmap.
     * Enriches each DetectionResult with its smoothed relative proximity score and ProximityBand.
     */
    fun processFrame(bitmap: Bitmap, detections: List<DetectionResult>): List<DetectionResult> {
        if (!isInitialized || ortSession == null || ortEnv == null || detections.isEmpty()) {
            return detections
        }

        pruneStaleTracks()

        return try {
            val depthMap = runInference(bitmap) ?: return detections
            enrichDetectionsWithDepth(detections, depthMap)
        } catch (e: Exception) {
            Log.e(TAG, "Error during depth estimation", e)
            detections
        }
    }

    /**
     * Runs forward pass through MiDaS to produce a normalized 256x256 relative depth/disparity map.
     */
    private fun runInference(bitmap: Bitmap): FloatArray? {
        val env = ortEnv ?: return null
        val session = ortSession ?: return null

        val resized = if (bitmap.width != INPUT_SIZE || bitmap.height != INPUT_SIZE) {
            Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true)
        } else {
            bitmap
        }

        val floatBuffer = FloatBuffer.allocate(1 * 3 * INPUT_SIZE * INPUT_SIZE)
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        resized.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)

        // MiDaS expects NCHW planar RGB normalized with ImageNet stats
        val channelStride = INPUT_SIZE * INPUT_SIZE
        for (i in pixels.indices) {
            val pixel = pixels[i]
            val r = ((pixel shr 16) and 0xFF) / 255.0f
            val g = ((pixel shr 8) and 0xFF) / 255.0f
            val b = (pixel and 0xFF) / 255.0f

            floatBuffer.put(i, (r - MEAN_R) / STD_R)
            floatBuffer.put(i + channelStride, (g - MEAN_G) / STD_G)
            floatBuffer.put(i + channelStride * 2, (b - MEAN_B) / STD_B)
        }
        floatBuffer.rewind()

        val tensor = OnnxTensor.createTensor(env, floatBuffer, longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong()))
        val results = session.run(mapOf(session.inputNames.first() to tensor))
        tensor.close()

        val outputTensor = results.get(0).value
        val rawDepth = if (outputTensor is Array<*>) {
            @Suppress("UNCHECKED_CAST")
            val arr3d = outputTensor as Array<Array<FloatArray>>
            val flat = FloatArray(INPUT_SIZE * INPUT_SIZE)
            var idx = 0
            for (y in 0 until INPUT_SIZE) {
                for (x in 0 until INPUT_SIZE) {
                    flat[idx++] = arr3d[0][y][x]
                }
            }
            flat
        } else {
            null
        }

        results.close()
        if (rawDepth == null) return null

        // Min-Max normalize relative inverse-depth (disparity) to [0.0..1.0]
        var minVal = Float.MAX_VALUE
        var maxVal = -Float.MAX_VALUE
        for (v in rawDepth) {
            if (v < minVal) minVal = v
            if (v > maxVal) maxVal = v
        }

        val range = maxVal - minVal
        // If range is extremely flat, return null so we don't produce misleading proximity
        if (range <= 0.001f) return null

        val normalized = FloatArray(rawDepth.size)
        for (i in rawDepth.indices) {
            normalized[i] = ((rawDepth[i] - minVal) / range).coerceIn(0f, 1f)
        }
        return normalized
    }

    /**
     * Extracts a robust ROI statistic (75th percentile), applies temporal smoothing (EMA)
     * and hysteresis to prevent single-frame flickering.
     */
    private fun enrichDetectionsWithDepth(
        detections: List<DetectionResult>,
        depthMap: FloatArray
    ): List<DetectionResult> {
        val now = System.currentTimeMillis()

        return detections.map { detection ->
            val box = detection.boundingBox ?: return@map detection

            // Filter out degenerate/tiny boxes where depth sampling is noisy
            val boxW = box.width()
            val boxH = box.height()
            if (boxW < MIN_BOX_WIDTH || boxH < MIN_BOX_HEIGHT || (boxW * boxH) < MIN_BOX_AREA) {
                return@map detection.copy(proximityBand = ProximityBand.UNKNOWN)
            }

            val xStart = (box.left * INPUT_SIZE).toInt().coerceIn(0, INPUT_SIZE - 1)
            val xEnd = (box.right * INPUT_SIZE).toInt().coerceIn(xStart + 1, INPUT_SIZE)
            val yStart = (box.top * INPUT_SIZE).toInt().coerceIn(0, INPUT_SIZE - 1)
            val yEnd = (box.bottom * INPUT_SIZE).toInt().coerceIn(yStart + 1, INPUT_SIZE)

            val roiValues = mutableListOf<Float>()
            for (y in yStart until yEnd) {
                val rowOffset = y * INPUT_SIZE
                for (x in xStart until xEnd) {
                    roiValues.add(depthMap[rowOffset + x])
                }
            }

            if (roiValues.isEmpty()) {
                detection.copy(proximityBand = ProximityBand.UNKNOWN)
            } else {
                roiValues.sort()
                // 75th percentile isolates the foreground object from background inside the bounding box
                val percentileIndex = (roiValues.size * 0.75f).toInt().coerceIn(0, roiValues.size - 1)
                val rawInstantScore = roiValues[percentileIndex]

                // Construct spatial tracking key for temporal smoothing
                val trackKey = if (detection.trackingId != null) {
                    "track_${detection.trackingId}"
                } else {
                    "${detection.label}_${(box.centerX() * 6).toInt()}_${(box.centerY() * 6).toInt()}"
                }

                val prevTrack = historyMap[trackKey]
                val smoothedScore = if (prevTrack != null) {
                    EMA_ALPHA * rawInstantScore + (1f - EMA_ALPHA) * prevTrack.smoothedScore
                } else {
                    rawInstantScore
                }

                val previousBand = prevTrack?.currentBand ?: ProximityBand.UNKNOWN
                val newBand = ProximityBand.fromRelativeScoreWithHysteresis(smoothedScore, previousBand)

                historyMap[trackKey] = TrackedProximity(
                    smoothedScore = smoothedScore,
                    currentBand = newBand,
                    lastUpdatedMs = now
                )

                detection.copy(
                    relativeProximity = smoothedScore,
                    proximityBand = newBand
                )
            }
        }
    }

    /**
     * Removes tracked proximity history older than TRACK_EXPIRY_MS.
     */
    private fun pruneStaleTracks() {
        val cutoff = System.currentTimeMillis() - TRACK_EXPIRY_MS
        historyMap.entries.removeIf { it.value.lastUpdatedMs < cutoff }
    }

    private fun copyAssetToFile(assetName: String): File {
        val file = File(context.filesDir, assetName)
        if (file.exists() && file.length() > 0) return file
        context.assets.open(assetName).use { input ->
            FileOutputStream(file).use { output ->
                input.copyTo(output)
            }
        }
        return file
    }

    fun close() {
        try {
            historyMap.clear()
            ortSession?.close()
            ortEnv?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing DepthEstimator", e)
        }
    }
}
