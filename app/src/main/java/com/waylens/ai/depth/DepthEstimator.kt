package com.waylens.ai.depth

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import com.waylens.ai.data.DetectionResult
import com.waylens.ai.data.ProximityBand
import java.io.File
import java.io.FileOutputStream
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * DepthEstimator — executes on-device monocular relative depth estimation using MiDaS v2.1 Small ONNX.
 *
 * Milestone 8.1: Monocular relative depth & proximity estimation.
 *
 * Capabilities:
 * 1. Takes rotated camera frames and generates a 256x256 relative inverse-depth (disparity) map.
 * 2. Associates depth statistics with YOLO11n bounding-box regions of interest (ROI).
 * 3. Classifies detections into ProximityBand (IMMEDIATE, NEAR, MEDIUM, FAR).
 *
 * NOTE: Monocular depth models produce relative scene depth/disparity, not metric distances.
 */
class DepthEstimator(private val context: Context) {

    private var ortEnv: OrtEnvironment? = null
    private var ortSession: OrtSession? = null
    private var isInitialized = false

    companion object {
        private const val TAG = "WayLens_Depth"
        private const val MODEL_ASSET = "midas_v21_small.onnx"
        private const val INPUT_SIZE = 256
        private const val INPUT_NAME = "0"
        private const val OUTPUT_NAME = "797"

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
            Log.i(TAG, "MiDaS v2.1 Small DepthEstimator successfully initialized from $MODEL_ASSET")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize DepthEstimator", e)
            isInitialized = false
            false
        }
    }

    /**
     * Estimates relative depth for a list of YOLO11n detection results from a camera frame bitmap.
     * Enriches each DetectionResult with its relative proximity score [0.0..1.0] and ProximityBand.
     */
    fun processFrame(bitmap: Bitmap, detections: List<DetectionResult>): List<DetectionResult> {
        if (!isInitialized || ortSession == null || ortEnv == null || detections.isEmpty()) {
            return detections
        }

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
            // Shape: [1, 256, 256] -> Array<Array<FloatArray>>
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
        if (range <= 0.0001f) return rawDepth

        val normalized = FloatArray(rawDepth.size)
        for (i in rawDepth.indices) {
            normalized[i] = ((rawDepth[i] - minVal) / range).coerceIn(0f, 1f)
        }
        return normalized
    }

    /**
     * Extracts a robust ROI statistic (75th percentile of normalized relative disparity)
     * for each bounding box and maps it to a ProximityBand.
     */
    private fun enrichDetectionsWithDepth(
        detections: List<DetectionResult>,
        depthMap: FloatArray
    ): List<DetectionResult> {
        return detections.map { detection ->
            val box = detection.boundingBox ?: return@map detection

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
                detection
            } else {
                roiValues.sort()
                // Use the 75th percentile to capture the foreground object in the box
                val percentileIndex = (roiValues.size * 0.75f).toInt().coerceIn(0, roiValues.size - 1)
                val relativeScore = roiValues[percentileIndex]
                val band = ProximityBand.fromRelativeScore(relativeScore)

                detection.copy(
                    relativeProximity = relativeScore,
                    proximityBand = band
                )
            }
        }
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
            ortSession?.close()
            ortEnv?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing DepthEstimator", e)
        }
    }
}
