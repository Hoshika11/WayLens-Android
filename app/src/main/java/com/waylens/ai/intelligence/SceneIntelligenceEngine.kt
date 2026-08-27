package com.waylens.ai.intelligence

import com.waylens.ai.data.DetectionResult
import com.waylens.ai.data.MotionState
import com.waylens.ai.data.ProximityBand
import com.waylens.ai.data.SpatialPosition

/**
 * SceneIntelligenceEngine — derives spatial awareness and prioritizes objects for assistive narration.
 *
 * Milestone 10: WayLens Intelligence with Spatial Awareness, Proximity, & Motion Dynamics.
 *
 * Capabilities:
 * 1. Spatial Placement: Maps object bounding-box positions to natural language phrases (left, center, right).
 * 2. Relative Proximity: Integrates MiDaS relative depth estimation (immediate, near, medium, far).
 * 3. Motion Dynamics: Prioritizes approaching hazards over static obstacles.
 * 4. Contextual Prioritization: Prioritizes immediate obstacles, safety-critical entities, and central path obstacles.
 * 5. Assistive Scene Synthesis: Generates natural, fluid narration for Text-To-Speech.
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
     * 1. Approaching obstacles in path
     * 2. Immediate / close proximity obstacles in path
     * 3. Safety-critical classes (people, vehicles)
     * 4. Central obstacles directly in front of the user
     * 5. Overall confidence score
     */
    fun prioritizeDetections(detections: List<DetectionResult>): List<DetectionResult> {
        return detections.sortedWith(
            compareByDescending<DetectionResult> { it.motionState == MotionState.APPROACHING }
                .thenByDescending { it.proximityBand == ProximityBand.IMMEDIATE }
                .thenByDescending { it.proximityBand == ProximityBand.NEAR && it.spatialPosition == SpatialPosition.CENTER }
                .thenByDescending { it.label in CRITICAL_CLASSES }
                .thenByDescending { it.spatialPosition == SpatialPosition.CENTER }
                .thenByDescending { it.label in OBSTACLE_CLASSES }
                .thenByDescending { it.confidence }
        )
    }

    /**
     * Synthesizes a natural, concise spoken scene description with spatial positions, proximity, motion, and path guidance.
     * Examples:
     * - "Person approaching on the left."
     * - "Chair near in the center. Caution: obstacle ahead. Left appears clearer."
     * - "2 objects detected: person approaching on the left, and chair near in the center."
     */
    fun generateSceneDescription(
        detections: List<DetectionResult>,
        pathResult: com.waylens.ai.path.SafePathResult? = null
    ): String {
        if (detections.isEmpty()) {
            return pathResult?.spokenSummary ?: "No objects detected in the current view."
        }

        val prioritized = prioritizeDetections(detections)

        val baseDesc = if (prioritized.size == 1) {
            val item = prioritized[0]
            val desc = formatItemDescription(item)
            "${desc.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }}."
        } else {
            val topItems = prioritized.take(3)
            val descriptions = topItems.map { formatItemDescription(it) }
            val countPrefix = "${detections.size} objects detected"
            val formattedList = when (descriptions.size) {
                1 -> descriptions[0]
                2 -> "${descriptions[0]}, and ${descriptions[1]}"
                else -> "${descriptions[0]}, ${descriptions[1]}, and ${descriptions[2]}"
            }
            "$countPrefix: $formattedList."
        }

        return if (pathResult != null && pathResult.status != com.waylens.ai.path.PathStatus.CLEAR) {
            "$baseDesc ${pathResult.spokenSummary}"
        } else {
            baseDesc
        }
    }

    private fun formatItemDescription(item: DetectionResult): String {
        val label = item.label.lowercase()
        val motion = if (item.motionState == MotionState.APPROACHING) "approaching " else ""

        val proximity = if (item.proximityBand == ProximityBand.IMMEDIATE || item.proximityBand == ProximityBand.NEAR) {
            "${item.proximityBand.spokenPhrase} "
        } else ""

        val spatial = if (item.spatialPosition != SpatialPosition.UNKNOWN) {
            " ${item.spatialPosition.spokenPhrase}"
        } else ""

        return "$label $motion$proximity$spatial".trim().replace("  ", " ")
    }
}
