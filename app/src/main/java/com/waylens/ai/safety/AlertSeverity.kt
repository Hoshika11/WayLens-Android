package com.waylens.ai.safety

/**
 * Severity levels for assistive proximity safety alerts.
 *
 * Milestone 9: Proximity Safety Alerts.
 */
enum class AlertSeverity(val priority: Int, val title: String) {
    NONE(0, "Normal"),
    CAUTION(1, "Caution"),
    WARNING(2, "Warning"),
    URGENT(3, "Urgent");

    val isAlert: Boolean get() = this != NONE
}
