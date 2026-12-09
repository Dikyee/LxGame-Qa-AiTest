package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.Serializable
import kotlin.math.ceil

@Serializable data class GameActionTiming(
    val frameId: Long, val sequence: Long, val source: String, val skillId: String? = null,
    val profileRevision: Long, val capturedAtMs: Long, val readyAtMs: Long,
    val decisionStartedAtMs: Long, val decisionEndedAtMs: Long,
    val queuedAtMs: Long? = null, val consumedAtMs: Long? = null, val inputAtMs: Long? = null,
    val feedbackAtMs: Long? = null, val outcome: String,
    val stimulusFrameId: Long? = null, val stimulusCapturedAtMs: Long? = null,
)

@Serializable data class GamePerformanceReport(
    val sessionId: String, val samples: List<GameActionTiming>,
    val localDecisions: Int, val cloudRequests: Int, val discarded: Int,
    val inputSamples: Int, val feedbackSamples: Int,
    val captureReadyP95Ms: Long?, val decisionP95Ms: Long?,
    val captureToInputP95Ms: Long?, val captureToFeedbackP95Ms: Long?,
    val feedbackDefinition: String = "first post-input frame matching a taught independent feedback anchor",
    val targetP95Ms: Int = 200,
    // Feedback anchors indicate only their taught visual condition. They do not prove task completion.
    val taskCompletionVerified: Boolean = false,
    val omittedSamples: Int = 0,
)

/** Bounded per-call trace. Missing/expired/failed actions remain visible; absent evidence never becomes zero. */
class GamePerformanceTrace(val session: String) {
    private val samples = mutableListOf<GameActionTiming>()
    private val firstIndex = HashMap<Long, Int>()
    private var omitted = 0
    var local = 0; var cloud = 0; var discarded = 0
    @Synchronized fun add(sample: GameActionTiming) {
        if (samples.size < 1800) { firstIndex.putIfAbsent(sample.sequence, samples.size); samples += sample } else omitted++
    }
    @Synchronized fun feedback(sequence: Long, at: Long) {
        val index = firstIndex[sequence] ?: return
        if (samples[index].inputAtMs?.let { at > it } == true && samples[index].feedbackAtMs == null)
            samples[index] = samples[index].copy(feedbackAtMs = at)
    }
    @Synchronized fun report() = GamePerformanceReport(session, samples.toList(), local, cloud, discarded,
        samples.count { it.inputAtMs != null }, samples.count { it.feedbackAtMs != null },
        p95(samples.map { it.readyAtMs - it.capturedAtMs }),
        p95(samples.map { it.decisionEndedAtMs - it.decisionStartedAtMs }),
        p95(samples.mapNotNull { s -> s.inputAtMs?.let { it - (s.stimulusCapturedAtMs ?: s.capturedAtMs) } }),
        p95(samples.mapNotNull { s -> s.feedbackAtMs?.let { it - (s.stimulusCapturedAtMs ?: s.capturedAtMs) } }),
        omittedSamples = omitted)
    companion object {
        fun p95(values: List<Long>): Long? = values.filter { it >= 0 }.sorted().let {
            it.getOrNull((ceil(it.size * .95).toInt() - 1).coerceAtLeast(0))
        }
    }
}
