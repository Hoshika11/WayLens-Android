package com.waylens.ai.intelligence

import com.waylens.ai.data.DetectionResult
import com.waylens.ai.data.ProximityBand
import com.waylens.ai.data.SpatialPosition

/**
 * SceneIntelligenceEngine — derives spatial awareness and prioritizes objects for assistive narration.
 *
 * Milestone 8.1: WayLens Intelligence with Spatial Awareness & Monocular Relative Proximity.
 *
 * Capabilities:
 * 1. Spatial Placement: Maps object bounding-box positions to natural language phrases (left, center, right).
 * 2. Relative Proximity: Integrates MiDaS relative depth estimation (immediate, near, medium, far).
 * 3. Contextual Prioritization: Prioritizes immediate obstacles, safety-critical entities, and central path obstacles.
 * 4. Assistive Scene Synthesis: Generates natural, fluid narration for Text-To-Speech.
 *
 * NOTE ON DISTANCE ESTIMATION:
 * Monocular depth estimation uses single-camera visual cues and provides relative scene proximity
 * rather than calibrated metric distance. Metric distance in meters is not claimed.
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
     * 1. Immediate / close proximity obstacles in path
     * 2. Safety-critical classes (people, vehicles)
     * 3. Central obstacles directly in front of the user
     * 4. Overall confidence score
     */
    fun prioritizeDetections(detections: List<DetectionResult>): List<DetectionResult> {
        return detections.sortedWith(
            compareByDescending<DetectionResult> { it.proximityBand == ProximityBand.IMMEDIATE }
                .thenByDescending { it.proximityBand == ProximityBand.NEAR && it.spatialPosition == SpatialPosition.CENTER }
                .thenByDescending { it.label in CRITICAL_CLASSES }
                .thenByDescending { it.spatialPosition == SpatialPosition.CENTER }
                .thenByDescending { it.label in OBSTACLE_CLASSES }
                .thenByDescending { it.confidence }
        )
    }

    /**
     * Synthesizes a natural, concise spoken scene description with spatial positions and relative proximity.
     * Examples:
     * - "Chair near in the center."
     * - "Person on the left."
     * - "2 objects detected: chair near in the center, and bottle on the right."
     */
    fun generateSceneDescription(detections: List<DetectionResult>): String {
        if (detections.isEmpty()) {
            return "No objects detected in the current view."
        }

        val prioritized = prioritizeDetections(detections)

        if (prioritized.size == 1) {
            val item = prioritized[0]
            val desc = formatItemDescription(item)
            return "${desc.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }}."
        }

        val topItems = prioritized.take(3)
        val descriptions = topItems.map { formatItemDescription(it) }

        val countPrefix = if (detections.size == 1) "1 object detected" else "${detections.size} objects detected"

        val formattedList = when (descriptions.size) {
            1 -> descriptions[0]
            2 -> "${descriptions[0]}, and ${descriptions[1]}"
            else -> "${descriptions[0]}, ${descriptions[1]}, and ${descriptions[2]}"
        }

        return "$countPrefix: $formattedList."
    }

    private fun formatItemDescription(item: DetectionResult): String {
        val label = item.label.lowercase()
        val proximity = if (item.proximityBand == ProximityBand.IMMEDIATE || item.proximityBand == ProximityBand.NEAR) {
            "${item.proximityBand.spokenPhrase} "
        } else ""

        val spatial = if (item.spatialPosition != SpatialPosition.UNKNOWN) {
            " ${item.spatialPosition.spokenPhrase}"
        } else ""

        return "$label $proximity$spatial".trim().replace("  ", " ")
    }
}
