package com.waylens.ai.ocr

import android.graphics.RectF
import android.util.Log
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer as MlKitTextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.waylens.ai.data.OcrResult

/**
 * TextRecognizer — wraps Google ML Kit on-device Text Recognition (OCR) for WayLens AI.
 *
 * Milestone 4: REAL on-device Text Recognition.
 *
 * Model characteristics:
 * - Runtime: Google ML Kit on-device (offline, no network or API key needed)
 * - Script: Latin script recognition (bundled lightweight ML Kit model)
 * - Input: [InputImage] constructed from CameraX [ImageProxy]
 * - Output: Hierarchical Text blocks mapped to [OcrResult] objects and full consolidated text string
 *
 * Concurrency:
 * - Inference is dispatched to ML Kit's background executor thread.
 * - Callbacks are invoked via Google Task framework on the main thread.
 * - Resource cleanup must be performed in [close] on ViewModel cleared.
 */
class TextRecognizer {

    private var recognizer: MlKitTextRecognizer? = null
    private var isInitialized = false

    /**
     * Callback with list of parsed [OcrResult] blocks and the full concatenated text.
     * Invoked on the main thread upon successful inference.
     */
    var onResults: ((List<OcrResult>, String) -> Unit)? = null

    /**
     * Callback with error message when text recognition fails.
     * Invoked on the main thread.
     */
    var onError: ((String) -> Unit)? = null

    /**
     * Initialise the underlying ML Kit text recognizer for Latin script.
     */
    fun initialize() {
        if (isInitialized) return
        try {
            recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            isInitialized = true
            Log.d(TAG, "ML Kit TextRecognizer initialized for Latin script")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize ML Kit TextRecognizer", e)
            isInitialized = false
        }
    }

    /**
     * Process an [InputImage] for on-device Text Recognition.
     *
     * @param inputImage The ML Kit InputImage from CameraX frame
     * @param onComplete Callback invoked when processing completes (used for ImageProxy lifecycle)
     */
    fun processImage(
        inputImage: InputImage,
        onComplete: (() -> Unit)? = null
    ) {
        val rec = recognizer
        if (!isInitialized || rec == null) {
            onComplete?.invoke()
            onError?.invoke("Text recognizer is not initialized")
            return
        }

        rec.process(inputImage)
            .addOnSuccessListener { visionText ->
                val (ocrResults, fullText) = parseVisionText(visionText, inputImage.width, inputImage.height)
                Log.d(TAG, "OCR Success: ${ocrResults.size} blocks found, length=${fullText.length}")
                onResults?.invoke(ocrResults, fullText)
            }
            .addOnFailureListener { e ->
                Log.e(TAG, "ML Kit Text Recognition failed", e)
                onError?.invoke(e.localizedMessage ?: "Text recognition failed")
            }
            .addOnCompleteListener {
                onComplete?.invoke()
            }
    }

    /**
     * Submit a real CameraX [ImageProxy] for on-demand OCR.
     * Takes ownership of closing [imageProxy] in [addOnCompleteListener].
     */
    fun processFrame(imageProxy: ImageProxy) {
        val rec = recognizer
        if (!isInitialized || rec == null) {
            imageProxy.close()
            onError?.invoke("Text recognizer is not initialized")
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            Log.w(TAG, "ImageProxy.image was null — skipping OCR frame")
            imageProxy.close()
            return
        }

        val inputImage = try {
            InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create InputImage for OCR", e)
            imageProxy.close()
            return
        }

        processImage(inputImage) {
            imageProxy.close()
        }
    }

    /**
     * Parse ML Kit [Text] into a list of [OcrResult] items with normalized [0.0..1.0] coordinates.
     */
    private fun parseVisionText(visionText: Text, imgWidth: Int, imgHeight: Int): Pair<List<OcrResult>, String> {
        val fullText = visionText.text.trim()
        val w = if (imgWidth > 0) imgWidth.toFloat() else 1f
        val h = if (imgHeight > 0) imgHeight.toFloat() else 1f

        val blocks = visionText.textBlocks.mapNotNull { block ->
            val text = block.text.trim()
            if (text.isEmpty()) return@mapNotNull null

            val boundingBox = block.boundingBox?.let { rect ->
                RectF(
                    (rect.left.toFloat() / w).coerceIn(0f, 1f),
                    (rect.top.toFloat() / h).coerceIn(0f, 1f),
                    (rect.right.toFloat() / w).coerceIn(0f, 1f),
                    (rect.bottom.toFloat() / h).coerceIn(0f, 1f)
                )
            }
            val language = block.recognizedLanguage

            // Calculate confidence from elements if present
            val confidence = block.lines.flatMap { it.elements }
                .mapNotNull { it.confidence }
                .takeIf { it.isNotEmpty() }
                ?.average()?.toFloat()

            OcrResult(
                text = text,
                boundingBox = boundingBox,
                confidence = confidence,
                language = language
            )
        }
        return Pair(blocks, fullText)
    }

    /**
     * Release ML Kit recognizer resources.
     */
    fun close() {
        try {
            recognizer?.close()
        } catch (e: Exception) {
            Log.e(TAG, "Error closing TextRecognizer", e)
        } finally {
            recognizer = null
            isInitialized = false
            onResults = null
            onError = null
            Log.d(TAG, "TextRecognizer closed")
        }
    }

    companion object {
        private const val TAG = "WayLens_OCR"
    }
}
