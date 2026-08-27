package com.waylens.ai.intelligence

import com.waylens.ai.data.DetectionResult
import com.waylens.ai.data.SpatialPosition

/**
 * SceneIntelligenceEngine — derives spatial awareness and prioritizes objects for assistive narration.
 *
 * Milestone 6: WayLens Intelligence & Spatial Awareness.
 *
 * Capabilities:
 * 1. Spatial Placement: Maps object bounding-box positions to natural language phrases (left, center, right).
 * 2. Contextual Prioritization: Prioritizes safety-critical entities (people, vehicles) and central path obstacles.
 * 3. Assistive Scene Synthesis: Generates natural, fluid narration for Text-To-Speech.
 *
 * NOTE ON DISTANCE ESTIMATION:
 * Single-camera bounding boxes without dedicated depth sensors (LiDAR / ToF / stereo) cannot provide
 * accurate metric distance. Relative visual prominence is used for prioritization; true metric distance
 * estimation remains reserved for future hardware/sensor additions.
 */
object SceneIntelligenceEngine {

    /** Safety-critical entities to prioritize in voice narration */
    private val CRITICAL_CLASSES = setOf(
        "Person", "Car", "Bicycle", "Motorcycle", "Bus", "Truck",
        "Stop sign", "Traffic light", "Fire hydrant"
    )

    /** Potential walking-path obstacles */
    private val OBSTACLE_CLASSES = setOf(
        "Chair", "Couch", "Dining table", "Bed", "Toilet", "Bench"
    )

    /**
     * Prioritizes detections for assistive narration.
     * Ordering logic:
     * 1. Safety-critical classes (people, vehicles)
     * 2. Central obstacles directly in front of the user
     * 3. Overall confidence score
     */
    fun prioritizeDetections(detections: List<DetectionResult>): List<DetectionResult> {
        return detections.sortedWith(
            compareByDescending<DetectionResult> { it.label in CRITICAL_CLASSES }
                .thenByDescending { it.spatialPosition == SpatialPosition.CENTER }
                .thenByDescending { it.label in OBSTACLE_CLASSES }
                .thenByDescending { it.confidence }
        )
    }

    /**
     * Synthesizes a natural, concise spoken scene description with spatial positions.
     * Examples:
     * - "Person on the left."
     * - "Chair in the center."
     * - "2 objects detected: bottle on the right, and laptop in the center."
     */
    fun generateSceneDescription(detections: List<DetectionResult>): String {
        if (detections.isEmpty()) {
            return "No objects detected in the current view."
        }

        val prioritized = prioritizeDetections(detections)

        if (prioritized.size == 1) {
            val item = prioritized[0]
            val positionSuffix = if (item.spatialPosition != SpatialPosition.UNKNOWN) {
                " ${item.spatialPosition.spokenPhrase}"
            } else ""
            return "${item.label}$positionSuffix."
        }

        val topItems = prioritized.take(3)
        val descriptions = topItems.map { item ->
            if (item.spatialPosition != SpatialPosition.UNKNOWN) {
                "${item.label.lowercase()} ${item.spatialPosition.spokenPhrase}"
            } else {
                item.label.lowercase()
            }
        }

        val countPrefix = if (detections.size == 1) "1 object detected" else "${detections.size} objects detected"

        val formattedList = when (descriptions.size) {
            1 -> descriptions[0]
            2 -> "${descriptions[0]}, and ${descriptions[1]}"
            else -> "${descriptions[0]}, ${descriptions[1]}, and ${descriptions[2]}"
        }

        return "$countPrefix: $formattedList."
    }
}
