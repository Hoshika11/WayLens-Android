package com.waylens.ai.data

/**
 * Represents the estimated relative proximity band of a detected object.
 *
 * Milestone 8.1: Monocular relative depth estimation using MiDaS v2.1 Small.
 *
 * NOTE: Monocular depth models produce relative disparity (inverse depth) from single-camera visual cues.
 * These bands represent relative scene proximity (immediate foreground vs distant background) and do not
 * represent certified physical metric distances.
 *
 * @param label Short user-facing label (e.g., "Immediate", "Near", "Medium", "Far")
 * @param spokenPhrase Natural English phrasing for assistive TTS narration
 */
enum class ProximityBand(val label: String, val spokenPhrase: String) {
    IMMEDIATE("Immediate", "directly ahead"),
    NEAR("Near", "near"),
    MEDIUM("Medium", "ahead"),
    FAR("Far", "in the distance"),
    UNKNOWN("Unknown", "");

    companion object {
        /**
         * Maps a normalized relative proximity score [0.0..1.0] (where 1.0 is closest foreground)
         * to a discrete ProximityBand.
         */
        fun fromRelativeScore(score: Float?): ProximityBand {
            if (score == null || score.isNaN()) return UNKNOWN
            return when {
                score >= 0.75f -> IMMEDIATE
                score >= 0.50f -> NEAR
                score >= 0.25f -> MEDIUM
                else -> FAR
            }
        }
    }
}
