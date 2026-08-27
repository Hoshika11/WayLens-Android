package com.waylens.ai.tracking

import android.graphics.RectF
import android.util.Log
import com.waylens.ai.data.DetectionResult
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * ObjectTracker — lightweight on-device multi-object tracker with spatial IoU matching
 * and temporal motion classification.
 *
 * Milestone 10: Persistent Multi-Object Tracking & Motion Dynamics.
 *
 * Capabilities:
 * 1. Tracks physical objects across video frames and assigns stable, persistent integer IDs.
 * 2. Matches detections using spatial Intersection-over-Union (IoU) and centroid proximity.
 * 3. Maintains temporal proximity trends to classify MotionState (APPROACHING, STATIC, RECEDING).
 * 4. Manages track birth, missed frames, and death with zero memory leak.
 */
class ObjectTracker {

    private val activeTracks = mutableListOf<TrackedEntity>()
    private var nextTrackId = 1

    companion object {
        private const val TAG = "WayLens_Tracker"
        private const val IOU_MATCH_THRESHOLD = 0.22f
        private const val CENTROID_DISTANCE_THRESHOLD = 0.16f
        private const val MAX_MISSED_FRAMES = 12
    }

    /**
     * Updates tracker state with a new frame's detections and returns enriched detections
     * with persistent tracking IDs and MotionState.
     */
    @Synchronized
    fun update(detections: List<DetectionResult>): List<DetectionResult> {
        val now = System.currentTimeMillis()

        if (detections.isEmpty()) {
            activeTracks.forEach { it.missedFrames++ }
            pruneDeadTracks()
            return emptyList()
        }

        val matchedTrackIndices = mutableSetOf<Int>()
        val matchedDetectionIndices = mutableSetOf<Int>()

        val enrichedResults = mutableListOf<DetectionResult>()

        // 1. Match incoming detections to active tracks
        for ((dIdx, detection) in detections.withIndex()) {
            val box = detection.boundingBox ?: continue

            var bestTrackIdx = -1
            var bestScore = 0.0f

            for ((tIdx, track) in activeTracks.withIndex()) {
                if (tIdx in matchedTrackIndices) continue
                // Must share the same class label
                if (!track.label.equals(detection.label, ignoreCase = true)) continue

                val iou = calculateIoU(box, track.boundingBox)
                val centroidDist = calculateCentroidDistance(box, track.boundingBox)

                val score = when {
                    iou >= IOU_MATCH_THRESHOLD -> iou
                    centroidDist <= CENTROID_DISTANCE_THRESHOLD -> (1.0f - centroidDist) * 0.8f
                    else -> 0.0f
                }

                if (score > bestScore) {
                    bestScore = score
                    bestTrackIdx = tIdx
                }
            }

            if (bestTrackIdx != -1 && bestScore > 0f) {
                // Matched existing track
                val matchedTrack = activeTracks[bestTrackIdx]
                matchedTrack.update(
                    newBox = box,
                    newSpatial = detection.spatialPosition,
                    newBand = detection.proximityBand,
                    newProximity = detection.relativeProximity,
                    newConfidence = detection.confidence,
                    timestamp = now
                )
                matchedTrackIndices.add(bestTrackIdx)
                matchedDetectionIndices.add(dIdx)

                enrichedResults.add(
                    detection.copy(
                        trackingId = matchedTrack.id,
                        motionState = matchedTrack.motionState
                    )
                )
            }
        }

        // 2. Spawn new tracks for unmatched detections
        for ((dIdx, detection) in detections.withIndex()) {
            if (dIdx in matchedDetectionIndices) continue
            val box = detection.boundingBox ?: continue

            val newId = nextTrackId++
            if (nextTrackId > 9999) nextTrackId = 1 // wrap-around prevention

            val newTrack = TrackedEntity(
                id = newId,
                label = detection.label,
                boundingBox = box,
                spatialPosition = detection.spatialPosition,
                proximityBand = detection.proximityBand,
                relativeProximity = detection.relativeProximity,
                confidence = detection.confidence,
                lastUpdatedTimestamp = now
            )
            activeTracks.add(newTrack)

            enrichedResults.add(
                detection.copy(
                    trackingId = newTrack.id,
                    motionState = newTrack.motionState
                )
            )
        }

        // 3. Mark unmatched tracks as missed and prune dead tracks
        for ((tIdx, track) in activeTracks.withIndex()) {
            if (tIdx !in matchedTrackIndices && tIdx !in (activeTracks.size - (detections.size - matchedDetectionIndices.size) until activeTracks.size)) {
                track.missedFrames++
            }
        }
        pruneDeadTracks()

        return enrichedResults
    }

    private fun pruneDeadTracks() {
        activeTracks.removeAll { it.missedFrames > MAX_MISSED_FRAMES }
    }

    /**
     * Calculates 2D Intersection over Union (IoU) of normalized bounding boxes.
     */
    private fun calculateIoU(boxA: RectF, boxB: RectF): Float {
        val interLeft = max(boxA.left, boxB.left)
        val interTop = max(boxA.top, boxB.top)
        val interRight = min(boxA.right, boxB.right)
        val interBottom = min(boxA.bottom, boxB.bottom)

        val interWidth = max(0f, interRight - interLeft)
        val interHeight = max(0f, interBottom - interTop)
        val interArea = interWidth * interHeight

        val areaA = max(0f, boxA.width()) * max(0f, boxA.height())
        val areaB = max(0f, boxB.width()) * max(0f, boxB.height())
        val unionArea = areaA + areaB - interArea

        if (unionArea <= 0.00001f) return 0f
        return interArea / unionArea
    }

    /**
     * Calculates Euclidean distance between normalized bounding box centroids.
     */
    private fun calculateCentroidDistance(boxA: RectF, boxB: RectF): Float {
        val dx = boxA.centerX() - boxB.centerX()
        val dy = boxA.centerY() - boxB.centerY()
        return hypot(dx, dy)
    }

    @Synchronized
    fun reset() {
        activeTracks.clear()
        nextTrackId = 1
        Log.d(TAG, "ObjectTracker reset")
    }
}
