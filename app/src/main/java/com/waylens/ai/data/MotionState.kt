package com.waylens.ai.data

/**
 * Represents the temporal motion dynamics of a tracked object relative to the user.
 *
 * Milestone 10: Persistent Multi-Object Tracking & Motion Dynamics.
 *
 * NOTE: Derived from temporal trend analysis of relative disparity (rate of change over time),
 * without claiming metric velocities or millimeter physics.
 */
enum class MotionState(val label: String, val spokenPhrase: String, val icon: String) {
    APPROACHING("Approaching", "approaching", "⬆"),
    STATIC("Static", "stationary", "⏸"),
    RECEDING("Receding", "moving away", "⬇"),
    UNKNOWN("Unknown", "", "");

    val isApproaching: Boolean get() = this == APPROACHING
    val isActionable: Boolean get() = this == APPROACHING || this == STATIC
}
