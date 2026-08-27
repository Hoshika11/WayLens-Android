package com.waylens.ai.data

/**
 * Represents the estimated relative proximity band of a detected object.
 *
 * Milestone 8.2: Refined monocular relative depth estimation with temporal smoothing & hysteresis.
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
        private const val BASE_IMMEDIATE = 0.75f
        private const val BASE_NEAR = 0.50f
        private const val BASE_MEDIUM = 0.25f
        private const val HYSTERESIS_MARGIN = 0.03f

        /**
         * Maps a normalized relative proximity score [0.0..1.0] (where 1.0 is closest foreground)
         * to a discrete ProximityBand.
         */
        fun fromRelativeScore(score: Float?): ProximityBand {
            if (score == null || score.isNaN()) return UNKNOWN
            return when {
                score >= BASE_IMMEDIATE -> IMMEDIATE
                score >= BASE_NEAR -> NEAR
                score >= BASE_MEDIUM -> MEDIUM
                else -> FAR
            }
        }

        /**
         * Applies hysteresis thresholding based on the previous band to prevent rapid flickering
         * at boundary crossings.
         */
        fun fromRelativeScoreWithHysteresis(score: Float?, previousBand: ProximityBand = UNKNOWN): ProximityBand {
            if (score == null || score.isNaN()) return UNKNOWN
            if (previousBand == UNKNOWN) return fromRelativeScore(score)

            return when (previousBand) {
                IMMEDIATE -> {
                    if (score < BASE_IMMEDIATE - HYSTERESIS_MARGIN) {
                        if (score >= BASE_NEAR) NEAR else if (score >= BASE_MEDIUM) MEDIUM else FAR
                    } else IMMEDIATE
                }
                NEAR -> {
                    when {
                        score >= BASE_IMMEDIATE + HYSTERESIS_MARGIN -> IMMEDIATE
                        score < BASE_NEAR - HYSTERESIS_MARGIN -> if (score >= BASE_MEDIUM) MEDIUM else FAR
                        else -> NEAR
                    }
                }
                MEDIUM -> {
                    when {
                        score >= BASE_NEAR + HYSTERESIS_MARGIN -> if (score >= BASE_IMMEDIATE) IMMEDIATE else NEAR
                        score < BASE_MEDIUM - HYSTERESIS_MARGIN -> FAR
                        else -> MEDIUM
                    }
                }
                FAR -> {
                    when {
                        score >= BASE_MEDIUM + HYSTERESIS_MARGIN -> {
                            if (score >= BASE_IMMEDIATE) IMMEDIATE else if (score >= BASE_NEAR) NEAR else MEDIUM
                        }
                        else -> FAR
                    }
                }
                UNKNOWN -> fromRelativeScore(score)
            }
        }
    }
}
