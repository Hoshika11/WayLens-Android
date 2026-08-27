package com.waylens.ai.data

import android.graphics.RectF

/**
 * Represents a block of text recognised by ML Kit OCR (Text Recognition).
 *
 * @param text The raw recognised text
 * @param boundingBox Bounding box in image coordinates (null if not available)
 * @param confidence Average confidence of the recognised block [0.0, 1.0], or null if not reported
 * @param language BCP-47 language tag guessed by the recogniser (e.g., "en"), or null
 * @param timestamp System.currentTimeMillis() when this result was produced
 */
data class OcrResult(
    val text: String,
    val boundingBox: RectF? = null,
    val confidence: Float? = null,
    val language: String? = null,
    val timestamp: Long = System.currentTimeMillis()
) {
    /** True if the text block is non-empty after trimming */
    val hasText: Boolean
        get() = text.isNotBlank()

    /** Shortened display text (max 80 chars) */
    val displayText: String
        get() = if (text.length > 80) "${text.take(77)}…" else text
}
