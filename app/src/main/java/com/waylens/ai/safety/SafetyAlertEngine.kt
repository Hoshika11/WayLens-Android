package com.waylens.ai.safety

import android.util.Log
import com.waylens.ai.data.DetectionResult
import com.waylens.ai.data.MotionState
import com.waylens.ai.data.ProximityBand
import com.waylens.ai.data.SpatialPosition
import java.util.concurrent.ConcurrentHashMap

/**
 * SafetyAlertEngine — evaluates real-time object detection, spatial positioning,
 * relative proximity, and temporal motion dynamics to generate rate-limited, assistive safety warnings.
 *
 * Milestone 10: Motion-Aware Safety Alerts (Escalated urgency for approaching threats).
 *
 * Key Design Principles:
 * 1. Motion Dynamics Prioritization: Objects approaching the user are elevated in urgency over stationary ones.
 * 2. Event-Driven & Rate-Limited: Employs cooldown tracking and global debounce to prevent audio spam.
 * 3. Spatial & Proximity Prioritization: Focuses on IMMEDIATE / NEAR obstacles in the forward or lateral paths.
 * 4. Escalation Awareness: Allows immediate alerts if an object transitions to higher severity (e.g. NEAR -> IMMEDIATE).
 * 5. Modular & Non-Intrusive: Operates independently and does not block scene description or OCR.
 */
class SafetyAlertEngine {

    var isEnabled: Boolean = true

    // Cooldown map: key = "${label}_${spatialPosition}", value = LastAlertState
    private val alertCooldownMap = ConcurrentHashMap<String, AlertHistory>()
    private var lastGlobalAlertTimeMs = 0L

    private data class AlertHistory(
        val severity: AlertSeverity,
        val timestampMs: Long
    )

    companion object {
        private const val TAG = "WayLens_Safety"

        // Minimum time between ANY consecutive spoken voice alerts (prevents audio overlaps)
        private const val GLOBAL_DEBOUNCE_MS = 2000L

        // Minimum cooldown before repeating the exact same object alert at the same position
        private const val SAME_ALERT_COOLDOWN_MS = 4500L

        // Active alert display duration in UI
        const val ALERT_DISPLAY_DURATION_MS = 3200L

        // Safety-critical classes to prioritize
        private val CRITICAL_CLASSES = setOf(
            "Person", "Car", "Bicycle", "Motorcycle", "Bus", "Truck",
            "Stop sign", "Traffic light", "Fire hydrant"
        )
    }

    /**
     * Evaluates current frame detections and produces a SafetyAlert if an actionable threat is detected.
     * Returns null if no alert is warranted or if cooldown is active.
     */
    fun evaluateDetections(detections: List<DetectionResult>): SafetyAlert? {
        if (!isEnabled || detections.isEmpty()) return null

        val now = System.currentTimeMillis()

        // 1. Identify all candidate alert detections
        val candidates = detections.mapNotNull { detection ->
            evaluateSingleDetection(detection)
        }

        if (candidates.isEmpty()) return null

        // 2. Prioritize the highest-threat candidate (Approaching > Static, Urgent > Warning > Caution)
        val bestCandidate = candidates.maxWithOrNull(
            compareBy<EvaluatedCandidate> { it.severity.priority }
                .thenBy { it.detection.motionState == MotionState.APPROACHING }
                .thenBy { it.detection.label in CRITICAL_CLASSES }
                .thenBy { it.detection.spatialPosition == SpatialPosition.CENTER }
                .thenBy { it.detection.relativeProximity ?: 0f }
        ) ?: return null

        val (severity, detection, message) = bestCandidate
        if (!severity.isAlert) return null

        // 3. Check Cooldown & Debounce
        val alertKey = "${detection.label}_${detection.spatialPosition.name}"
        val lastHistory = alertCooldownMap[alertKey]

        val isEscalation = lastHistory != null && severity.priority > lastHistory.severity.priority
        val timeSinceLastSpecific = lastHistory?.let { now - it.timestampMs } ?: Long.MAX_VALUE
        val timeSinceLastGlobal = now - lastGlobalAlertTimeMs

        // If not escalated, enforce specific alert cooldown AND global debounce
        if (!isEscalation) {
            if (timeSinceLastSpecific < SAME_ALERT_COOLDOWN_MS) {
                return null
            }
            if (timeSinceLastGlobal < GLOBAL_DEBOUNCE_MS) {
                return null
            }
        }

        // 4. Update Cooldown State
        alertCooldownMap[alertKey] = AlertHistory(severity, now)
        lastGlobalAlertTimeMs = now

        Log.i(TAG, "Safety Alert Triggered: [$severity] $message")

        return SafetyAlert(
            severity = severity,
            primaryDetection = detection,
            spokenMessage = message,
            requiresVibration = severity == AlertSeverity.WARNING || severity == AlertSeverity.URGENT,
            timestamp = now
        )
    }

    /**
     * Maps a single detection to an evaluated candidate alert.
     */
    private fun evaluateSingleDetection(detection: DetectionResult): EvaluatedCandidate? {
        val proximity = detection.proximityBand
        val spatial = detection.spatialPosition
        val motion = detection.motionState

        // Ignore unknown, far, or low-confidence detections for safety alerts
        if (proximity == ProximityBand.UNKNOWN || proximity == ProximityBand.FAR || !detection.isHighConfidence) {
            return null
        }

        val label = detection.label.lowercase()
        val isApproaching = motion == MotionState.APPROACHING

        return when {
            // Case 1: CENTER + IMMEDIATE
            spatial == SpatialPosition.CENTER && proximity == ProximityBand.IMMEDIATE -> {
                if (isApproaching) {
                    EvaluatedCandidate(
                        severity = AlertSeverity.URGENT,
                        detection = detection,
                        message = "Warning: $label approaching directly ahead."
                    )
                } else {
                    EvaluatedCandidate(
                        severity = AlertSeverity.WARNING,
                        detection = detection,
                        message = "Warning: $label directly ahead."
                    )
                }
            }

            // Case 2: CENTER + NEAR
            spatial == SpatialPosition.CENTER && proximity == ProximityBand.NEAR -> {
                if (isApproaching) {
                    EvaluatedCandidate(
                        severity = AlertSeverity.WARNING,
                        detection = detection,
                        message = "Warning: $label approaching ahead."
                    )
                } else {
                    EvaluatedCandidate(
                        severity = AlertSeverity.CAUTION,
                        detection = detection,
                        message = "Caution: $label ahead."
                    )
                }
            }

            // Case 3: LEFT / RIGHT + IMMEDIATE
            (spatial == SpatialPosition.LEFT || spatial == SpatialPosition.RIGHT) && proximity == ProximityBand.IMMEDIATE -> {
                val side = if (spatial == SpatialPosition.LEFT) "on the left" else "on the right"
                val motionWord = if (isApproaching) "approaching " else ""
                EvaluatedCandidate(
                    severity = AlertSeverity.WARNING,
                    detection = detection,
                    message = "Warning: $label $motionWord$side."
                )
            }

            // Case 4: Lateral NEAR + APPROACHING or CRITICAL CLASS
            (spatial == SpatialPosition.LEFT || spatial == SpatialPosition.RIGHT) && proximity == ProximityBand.NEAR -> {
                val side = if (spatial == SpatialPosition.LEFT) "on the left" else "on the right"
                if (isApproaching) {
                    EvaluatedCandidate(
                        severity = AlertSeverity.WARNING,
                        detection = detection,
                        message = "Warning: $label approaching $side."
                    )
                } else if (detection.label in CRITICAL_CLASSES) {
                    EvaluatedCandidate(
                        severity = AlertSeverity.CAUTION,
                        detection = detection,
                        message = "Caution: $label $side."
                    )
                } else {
                    null
                }
            }

            else -> null
        }
    }

    /**
     * Resets cooldown histories.
     */
    fun reset() {
        alertCooldownMap.clear()
        lastGlobalAlertTimeMs = 0L
    }

    private data class EvaluatedCandidate(
        val severity: AlertSeverity,
        val detection: DetectionResult,
        val message: String
    )
}
