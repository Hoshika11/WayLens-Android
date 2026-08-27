package com.waylens.ai.data

/**
 * Represents the horizontal spatial placement of a detected object in the camera frame.
 *
 * Milestone 6: Spatial position awareness derived from YOLO11n bounding-box coordinates.
 *
 * @param label Short user-facing label (e.g., "Left", "Center", "Right")
 * @param spokenPhrase Natural English phrasing for TTS narration (e.g., "on the left", "in the center")
 */
enum class SpatialPosition(val label: String, val spokenPhrase: String) {
    LEFT("Left", "on the left"),
    CENTER("Center", "in the center"),
    RIGHT("Right", "on the right"),
    UNKNOWN("Unknown", "");

    companion object {
        /**
         * Computes spatial horizontal position based on bounding box centerX relative to frame width.
         * - Left:   [0%, 35%)
         * - Center: [35%, 65%]
         * - Right:  (65%, 100%]
         */
        fun fromBoundingBox(centerX: Float, frameWidth: Float): SpatialPosition {
            if (frameWidth <= 0f) return UNKNOWN
            val ratio = centerX / frameWidth
            return when {
                ratio < 0.35f -> LEFT
                ratio > 0.65f -> RIGHT
                else -> CENTER
            }
        }
    }
}
