package com.waylens.ai.data

import android.graphics.RectF

/**
 * Represents a single object detection result from on-device YOLO11n inference,
 * enriched with spatial position, monocular relative depth estimation, and persistent motion tracking.
 *
 * Milestone 10: Enriched with persistent tracking ID and temporal MotionState.
 *
 * @param label Human-readable COCO class label (e.g., "Person", "Chair", "Laptop")
 * @param confidence Confidence score in range [0.0, 1.0]
 * @param boundingBox Normalized bounding box in range [0.0, 1.0] relative to frame dimensions
 * @param spatialPosition Relative horizontal position (LEFT, CENTER, RIGHT) in visual field
 * @param relativeProximity Normalized relative proximity score [0.0..1.0] from MiDaS depth model (1.0 = closest)
 * @param proximityBand Categorized proximity level (IMMEDIATE, NEAR, MEDIUM, FAR, UNKNOWN)
 * @param trackingId Persistent object tracking ID across video frames
 * @param motionState Relative motion dynamic (APPROACHING, STATIC, RECEDING, UNKNOWN)
 * @param timestamp System.currentTimeMillis() when produced
 */
data class DetectionResult(
    val label: String,
    val confidence: Float,
    val boundingBox: RectF? = null,
    val spatialPosition: SpatialPosition = SpatialPosition.UNKNOWN,
    val relativeProximity: Float? = null,
    val proximityBand: ProximityBand = ProximityBand.UNKNOWN,
    val trackingId: Int? = null,
    val motionState: MotionState = MotionState.UNKNOWN,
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
