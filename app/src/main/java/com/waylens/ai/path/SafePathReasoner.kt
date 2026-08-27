package com.waylens.ai.path

import com.waylens.ai.data.DetectionResult
import com.waylens.ai.data.MotionState
import com.waylens.ai.data.ProximityBand
import com.waylens.ai.data.SpatialPosition

/**
 * SafePathReasoner — evaluates spatial obstacle density, relative proximity,
 * and motion dynamics across visual sectors to provide assistive path guidance.
 *
 * Milestone 12: Safe-Path Reasoning & Final Scene Intelligence.
 *
 * DESIGN & SAFETY PRINCIPLES:
 * 1. Assistive Guidance Only: Evaluates visible obstacles; does not claim certified collision avoidance or physical path safety.
 * 2. Relative Proximity Scoring: Uses MiDaS proximity bands and YOLO spatial positions without fabricating metric distances.
 * 3. Directional Clearance: Recommends clearer alternate sectors (Left/Right) when the central path is obstructed.
 * 4. Offline & On-Device: Lightweight heuristic calculation with zero network dependencies.
 */
class SafePathReasoner {

    companion object {
        private val CRITICAL_CLASSES = setOf(
            "Person", "Car", "Bicycle", "Motorcycle", "Bus", "Truck",
            "Stop sign", "Traffic light", "Fire hydrant"
        )
    }

    /**
     * Evaluates current detections and derives path traversability status and suggested direction.
     */
    fun evaluatePath(detections: List<DetectionResult>): SafePathResult {
        if (detections.isEmpty()) {
            return SafePathResult(
                status = PathStatus.CLEAR,
                suggestedDirection = SuggestedDirection.CENTER,
                summary = "PATH: CLEAR · AHEAD",
                spokenSummary = "Path appears clear ahead."
            )
        }

        var leftRisk = 0f
        var centerRisk = 0f
        var rightRisk = 0f

        for (det in detections) {
            val basePenalty = when (det.proximityBand) {
                ProximityBand.IMMEDIATE -> 10.0f
                ProximityBand.NEAR -> 4.0f
                ProximityBand.MEDIUM -> 1.5f
                ProximityBand.FAR -> 0.5f
                ProximityBand.UNKNOWN -> 1.0f
            }

            val motionPenalty = if (det.motionState == MotionState.APPROACHING) 3.5f else 0.0f
            val classPenalty = if (det.label in CRITICAL_CLASSES) 2.0f else 0.0f
            val totalPenalty = (basePenalty + motionPenalty + classPenalty) * det.confidence

            when (det.spatialPosition) {
                SpatialPosition.LEFT -> leftRisk += totalPenalty
                SpatialPosition.CENTER -> centerRisk += totalPenalty
                SpatialPosition.RIGHT -> rightRisk += totalPenalty
                SpatialPosition.UNKNOWN -> centerRisk += totalPenalty * 0.5f
            }
        }

        // Determine forward path status based on center sector risk
        val status = when {
            centerRisk >= 8.0f -> PathStatus.BLOCKED
            centerRisk >= 3.0f -> PathStatus.CAUTION
            else -> PathStatus.CLEAR
        }

        // Determine recommended direction
        return when (status) {
            PathStatus.CLEAR -> {
                SafePathResult(
                    status = PathStatus.CLEAR,
                    suggestedDirection = SuggestedDirection.CENTER,
                    summary = "PATH: CLEAR · AHEAD",
                    spokenSummary = "Path appears clear ahead."
                )
            }

            PathStatus.CAUTION -> {
                if (leftRisk + 1.5f < centerRisk && leftRisk <= rightRisk && leftRisk < 5.0f) {
                    SafePathResult(
                        status = PathStatus.CAUTION,
                        suggestedDirection = SuggestedDirection.LEFT,
                        summary = "PATH: CAUTION · LEFT APPEARS CLEARER",
                        spokenSummary = "Caution: obstacle ahead. Left appears clearer."
                    )
                } else if (rightRisk + 1.5f < centerRisk && rightRisk < leftRisk && rightRisk < 5.0f) {
                    SafePathResult(
                        status = PathStatus.CAUTION,
                        suggestedDirection = SuggestedDirection.RIGHT,
                        summary = "PATH: CAUTION · RIGHT APPEARS CLEARER",
                        spokenSummary = "Caution: obstacle ahead. Right appears clearer."
                    )
                } else {
                    SafePathResult(
                        status = PathStatus.CAUTION,
                        suggestedDirection = SuggestedDirection.CENTER,
                        summary = "PATH: CAUTION · PROCEED WITH CARE",
                        spokenSummary = "Caution: obstacle detected ahead. Proceed with care."
                    )
                }
            }

            PathStatus.BLOCKED -> {
                if (leftRisk <= rightRisk && leftRisk < 6.0f) {
                    SafePathResult(
                        status = PathStatus.BLOCKED,
                        suggestedDirection = SuggestedDirection.LEFT,
                        summary = "PATH: BLOCKED · LEFT APPEARS CLEARER",
                        spokenSummary = "Forward path appears blocked. Left appears clearer."
                    )
                } else if (rightRisk < leftRisk && rightRisk < 6.0f) {
                    SafePathResult(
                        status = PathStatus.BLOCKED,
                        suggestedDirection = SuggestedDirection.RIGHT,
                        summary = "PATH: BLOCKED · RIGHT APPEARS CLEARER",
                        spokenSummary = "Forward path appears blocked. Right appears clearer."
                    )
                } else {
                    SafePathResult(
                        status = PathStatus.BLOCKED,
                        suggestedDirection = SuggestedDirection.NONE,
                        summary = "PATH: BLOCKED · OBSTACLES AROUND",
                        spokenSummary = "Forward path appears blocked by obstacles."
                    )
                }
            }
        }
    }
}
