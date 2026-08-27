package com.waylens.ai.safety

import com.waylens.ai.data.DetectionResult

/**
 * Represents a single evaluated safety alert event.
 *
 * @param severity Severity level (NONE, CAUTION, WARNING, URGENT)
 * @param primaryDetection The object trigger that caused the alert
 * @param spokenMessage Assistive natural language message for TTS
 * @param requiresVibration True if haptic feedback should be pulsed
 * @param timestamp System time when generated
 */
data class SafetyAlert(
    val severity: AlertSeverity,
    val primaryDetection: DetectionResult? = null,
    val spokenMessage: String = "",
    val requiresVibration: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
) {
    val isActionable: Boolean get() = severity.isAlert && spokenMessage.isNotBlank()
}
