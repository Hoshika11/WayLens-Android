package com.waylens.ai.path

/**
 * Path traversability assessment status.
 *
 * Milestone 12: Safe-Path Reasoning.
 */
enum class PathStatus(val label: String) {
    /** Forward path appears unobstructed by immediate/near obstacles */
    CLEAR("Clear"),

    /** Forward path contains potential obstacles or lateral proximity */
    CAUTION("Caution"),

    /** Forward path contains immediate or approaching obstacles directly ahead */
    BLOCKED("Blocked")
}

/**
 * Direction suggested to the user based on relative spatial obstacle density.
 */
enum class SuggestedDirection(val label: String, val spokenPhrase: String) {
    CENTER("Ahead", "ahead"),
    LEFT("Left", "on the left"),
    RIGHT("Right", "on the right"),
    NONE("None", "none")
}

/**
 * Evaluation output of the SafePathReasoner.
 */
data class SafePathResult(
    val status: PathStatus,
    val suggestedDirection: SuggestedDirection,
    val summary: String,
    val spokenSummary: String
)
