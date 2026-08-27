package com.waylens.ai.safety

import android.util.Log
import com.waylens.ai.data.DetectionResult
import com.waylens.ai.data.ProximityBand
import com.waylens.ai.data.SpatialPosition
import java.util.concurrent.ConcurrentHashMap

/**
 * SafetyAlertEngine — evaluates real-time object detection, spatial positioning,
 * and relative proximity to generate rate-limited, assistive safety warnings.
 *
 * Milestone 9: Proximity Safety Alerts.
 *
 * Key Design Principles:
 * 1. Event-Driven & Rate-Limited: Employs cooldown tracking and global debounce to prevent audio spam.
 * 2. Spatial & Proximity Prioritization: Focuses on IMMEDIATE / NEAR obstacles in the forward or lateral paths.
 * 3. Escalation Awareness: Allows immediate alerts if an object transitions to higher severity (e.g. NEAR -> IMMEDIATE).
 * 4. Modular & Non-Intrusive: Operates independently and does not block scene description or OCR.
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

        // 2. Prioritize the highest-threat candidate
        val bestCandidate = candidates.maxWithOrNull(
            compareBy<EvaluatedCandidate> { it.severity.priority }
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

        // Ignore unknown, far, or low-confidence detections for safety alerts
        if (proximity == ProximityBand.UNKNOWN || proximity == ProximityBand.FAR || !detection.isHighConfidence) {
            return null
        }

        val label = detection.label.lowercase()

        return when {
            // Case 1: CENTER + IMMEDIATE -> WARNING (Urgent forward obstacle)
            spatial == SpatialPosition.CENTER && proximity == ProximityBand.IMMEDIATE -> {
                EvaluatedCandidate(
                    severity = AlertSeverity.WARNING,
                    detection = detection,
                    message = "Warning: $label directly ahead."
                )
            }

            // Case 2: CENTER + NEAR -> CAUTION (Forward obstacle approaching)
            spatial == SpatialPosition.CENTER && proximity == ProximityBand.NEAR -> {
                EvaluatedCandidate(
                    severity = AlertSeverity.CAUTION,
                    detection = detection,
                    message = "Caution: $label ahead."
                )
            }

            // Case 3: LEFT / RIGHT + IMMEDIATE -> WARNING (Close lateral obstacle)
            (spatial == SpatialPosition.LEFT || spatial == SpatialPosition.RIGHT) && proximity == ProximityBand.IMMEDIATE -> {
                val side = if (spatial == SpatialPosition.LEFT) "on the left" else "on the right"
                EvaluatedCandidate(
                    severity = AlertSeverity.WARNING,
                    detection = detection,
                    message = "Warning: $label $side."
                )
            }

            // Case 4: Safety-critical entity NEAR on lateral side -> CAUTION
            (spatial == SpatialPosition.LEFT || spatial == SpatialPosition.RIGHT) &&
                    proximity == ProximityBand.NEAR && detection.label in CRITICAL_CLASSES -> {
                val side = if (spatial == SpatialPosition.LEFT) "on the left" else "on the right"
                EvaluatedCandidate(
                    severity = AlertSeverity.CAUTION,
                    detection = detection,
                    message = "Caution: $label $side."
                )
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
