package com.waylens.ai.data

import android.graphics.RectF

/**
 * Represents a single object detection result from on-device YOLO11n inference.
 *
 * @param label Human-readable COCO class label (e.g., "Person", "Chair", "Laptop")
 * @param confidence Confidence score in range [0.0, 1.0]
 * @param boundingBox Bounding box in image coordinates (null if not available)
 * @param spatialPosition Relative horizontal position (LEFT, CENTER, RIGHT) in the visual field
 * @param trackingId Optional tracking ID for persistent object tracking
 * @param timestamp System.currentTimeMillis() when this result was produced
 */
data class DetectionResult(
    val label: String,
    val confidence: Float,
    val boundingBox: RectF? = null,
    val spatialPosition: SpatialPosition = SpatialPosition.UNKNOWN,
    val trackingId: Int? = null,
    val timestamp: Long = System.currentTimeMillis()
) {
    /** Formatted confidence string for display, e.g. "87%" */
    val confidencePercent: String
        get() = "${(confidence * 100).toInt()}%"

    /** True if confidence meets or exceeds the default threshold */
    val isHighConfidence: Boolean
        get() = confidence >= DEFAULT_CONFIDENCE_THRESHOLD

    companion object {
        const val DEFAULT_CONFIDENCE_THRESHOLD = 0.35f
    }
}
