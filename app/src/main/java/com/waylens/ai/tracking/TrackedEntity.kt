package com.waylens.ai.tracking

import android.graphics.RectF
import com.waylens.ai.data.MotionState
import com.waylens.ai.data.ProximityBand
import com.waylens.ai.data.SpatialPosition
import java.util.ArrayDeque

/**
 * TrackedEntity — internal state for an actively tracked physical object across video frames.
 *
 * Milestone 10: Persistent Multi-Object Tracking & Motion Dynamics.
 *
 * @param id Unique persistent integer identifier
 * @param label COCO class label
 * @param boundingBox Most recent normalized bounding box
 * @param spatialPosition Most recent horizontal spatial placement
 * @param proximityBand Most recent proximity band
 * @param relativeProximity Most recent relative proximity score [0.0..1.0]
 * @param confidence Most recent detection confidence
 * @param hitCount Number of consecutive frames this object was successfully matched
 * @param missedFrames Number of consecutive frames this object was missed
 * @param lastUpdatedTimestamp Timestamp of last successful observation
 */
data class TrackedEntity(
    val id: Int,
    val label: String,
    var boundingBox: RectF,
    var spatialPosition: SpatialPosition = SpatialPosition.UNKNOWN,
    var proximityBand: ProximityBand = ProximityBand.UNKNOWN,
    var relativeProximity: Float? = null,
    var confidence: Float = 0.5f,
    var hitCount: Int = 1,
    var missedFrames: Int = 0,
    var lastUpdatedTimestamp: Long = System.currentTimeMillis()
) {
    /**
     * History buffer of recent proximity scores: Pair(timestampMs, relativeProximity).
     * Retains up to 8 samples to evaluate rate of change (derivative).
     */
    val proximityHistory = ArrayDeque<Pair<Long, Float>>(8)

    var motionState: MotionState = MotionState.UNKNOWN

    init {
        relativeProximity?.let {
            proximityHistory.addLast(Pair(lastUpdatedTimestamp, it))
        }
    }

    /**
     * Updates track state with new observation and re-evaluates temporal motion dynamics.
     */
    fun update(
        newBox: RectF,
        newSpatial: SpatialPosition,
        newBand: ProximityBand,
        newProximity: Float?,
        newConfidence: Float,
        timestamp: Long
    ) {
        this.boundingBox = newBox
        this.spatialPosition = newSpatial
        this.proximityBand = newBand
        this.confidence = newConfidence
        this.lastUpdatedTimestamp = timestamp
        this.hitCount++
        this.missedFrames = 0

        if (newProximity != null && !newProximity.isNaN()) {
            this.relativeProximity = newProximity
            if (proximityHistory.size >= 8) {
                proximityHistory.removeFirst()
            }
            proximityHistory.addLast(Pair(timestamp, newProximity))
            evaluateMotionDynamics()
        }
    }

    /**
     * Evaluates whether the object is APPROACHING, STATIC, or RECEDING based on relative disparity delta.
     */
    private fun evaluateMotionDynamics() {
        if (proximityHistory.size < 3) {
            motionState = MotionState.STATIC
            return
        }

        val oldest = proximityHistory.first
        val newest = proximityHistory.last
        val timeDeltaMs = newest.first - oldest.first
        val proximityDelta = newest.second - oldest.second

        // Valid evaluation window: 250ms to 2000ms
        if (timeDeltaMs in 250L..2000L) {
            motionState = when {
                proximityDelta >= PROXIMITY_APPROACH_DELTA -> MotionState.APPROACHING
                proximityDelta <= -PROXIMITY_RECEDE_DELTA -> MotionState.RECEDING
                else -> MotionState.STATIC
            }
        }
    }

    companion object {
        // Disparity delta thresholds over the evaluation window
        private const val PROXIMITY_APPROACH_DELTA = 0.045f
        private const val PROXIMITY_RECEDE_DELTA = 0.045f
    }
}
