package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.decision.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

private class LocalAbort(val status: String) : Exception(status)
private data class CloudIntent(val frame: GameObservation, val started: Long, val ended: Long,
                               val answer: Map<String, DecisionChoice>?, val status: String)

/** Local controller and frame collector run independently from the one optional slow inference. */
class GameLocalRealtimeAutomation(
    private val environment: GameEnvironment, private val model: () -> DecisionBatchModel?,
    private val clock: () -> Long,
) {
    suspend fun run(request: GameRequest): GameRunResult {
        request.validate()
        val profile = environment.currentProfile(request.profileId) ?: return GameRunResult("profile_unavailable", request.profileId)
        profile.validate()
        if (!profile.realtime) return GameRunResult("realtime_disabled", profile.id)
        if (profile.localSkills.none { it.confirmed && GameLocalPolicy.normalize(it.goal) == GameLocalPolicy.normalize(request.goal!!) })
            return GameRunResult("local_skill_unavailable", profile.id)
        val start = clock()
        val session = UUID.randomUUID().toString()
        val trace = GamePerformanceTrace(session)
        val policy = GameLocalPolicy(profile, request.goal!!)
        val steps = mutableListOf<GameStepResult>()
        var status = "control_failed"
        var channel: GameControlChannel? = null
        var cleanup: GameInputResult? = null
        var sequence = 0L
        var decisions = 0
        var previousAt = -1L
        var inference: Deferred<CloudIntent>? = null
        val firstUse = mutableMapOf<String, Long>()
        // Only a bounded set of independently taught feedback conditions is followed.
        val pendingFeedback = linkedMapOf<Long, GameAnchorMatcher>()
        val feedbackMatchers = profile.localSkills.mapNotNull { skill -> skill.feedback?.let { skill.id to GameAnchorMatcher(it) } }.toMap()
        var diagnostics = GameObservationDiagnostics()
        var unknownSince: Long? = null
        var activeSkillId: String? = null
        val moving = AtomicBoolean()
        suspend fun closeControl() {
            val active = channel ?: return
            cleanup = withContext(NonCancellable) { withTimeoutOrNull(1200) { active.close() } }
                ?: GameInputResult("release_unconfirmed", released = false)
            channel = null
            activeSkillId = null
            moving.set(false)
            if (cleanup?.released != true) throw LocalAbort("release_unconfirmed")
        }
        try {
            val bounded = withTimeoutOrNull(request.budgetMs.toLong()) {
                coroutineScope {
                    val latest = MutableStateFlow<GameObservation?>(null)
                    val collector = launch {
                        var last = -1L
                        var lastGood = start
                        var first = true
                        var previousFrame: GameObservation? = null
                        var changedAt = start
                        while (isActive) {
                            val iteration = clock()
                            if (!environment.valid(profile) || environment.currentProfile(profile.id) != profile) throw LocalAbort("target_changed")
                            val frame = withTimeoutOrNull(750) { environment.observeRealtime(profile, last) }
                            if (frame != null && !first && clock() - frame.capturedAtMs !in 0..200) {
                                diagnostics = diagnostics.copy(stale = diagnostics.stale + 1, reason = "stale_frame")
                                throw LocalAbort("stale_frame")
                            }
                            diagnostics = (environment.observationDiagnostics() ?: diagnostics).copy(
                                attempts = diagnostics.attempts + 1,
                                missing = diagnostics.missing + if (frame == null) 1 else 0,
                                framesAccepted = diagnostics.framesAccepted,
                                firstFrameWaitMs = if (first) clock() - start else diagnostics.firstFrameWaitMs)
                            if (frame != null && frame.capturedAtMs > last) {
                                if (clock() - frame.capturedAtMs !in 0..200) {
                                    diagnostics = diagnostics.copy(stale = diagnostics.stale + 1, reason = "stale_frame")
                                    if (!first) throw LocalAbort("stale_frame")
                                } else {
                                    if ((frame.width > frame.height) != profile.landscape) throw LocalAbort("orientation_mismatch")
                                    last = frame.capturedAtMs; lastGood = clock(); first = false
                                    diagnostics = diagnostics.copy(reason = "frame_available", framesAccepted = diagnostics.framesAccepted + 1)
                                    if (previousFrame?.sameVisualContent(frame) != true || !moving.get()) changedAt = clock()
                                    previousFrame = frame
                                    if (moving.get() && clock() - changedAt >= maxOf(3000, profile.decisionMs + profile.controlLeaseMs))
                                        throw LocalAbort("stalled")
                                    latest.value = frame
                                }
                            }
                            if (clock() - lastGood >= if (first) 5000 else 1200) throw LocalAbort("frame_unavailable")
                            // Frame-driven Android blocks above; default/test sources are rate bounded too.
                            delay((profile.observationMs - (clock() - iteration)).coerceAtLeast(1))
                        }
                    }
                    try {
                        while (isActive) {
                            val frame = withTimeoutOrNull(if (previousAt < 0) 5000 else 1200) {
                                latest.first { it != null && it.capturedAtMs > previousAt }
                            } ?: throw LocalAbort("frame_unavailable")
                            val observation = frame!!
                            previousAt = observation.capturedAtMs
                            if (clock() - observation.capturedAtMs !in 0..200) throw LocalAbort("stale_frame")
                            if (!environment.valid(profile) || environment.currentProfile(profile.id) != profile) throw LocalAbort("target_changed")
                            observation.pixels?.let { pixels ->
                                val iterator = pendingFeedback.iterator()
                                while (iterator.hasNext()) {
                                    val (seq, matcher) = iterator.next()
                                    if (matcher.matchScore(pixels) != null) { trace.feedback(seq, observation.capturedAtMs); iterator.remove() }
                                }
                            }
                            val decisionStarted = clock()
                            val local = policy.match(observation)
                            var direction: GameDirection? = null
                            var joystick: GameAxis? = null
                            var camera: GameAxis? = null
                            var jump = false; var attack = false
                            var source = "local"
                            var selectedFrame = observation
                            var selectedStarted = decisionStarted
                            var selectedEnded = clock()
                            if (local != null) {
                                unknownSince = null
                                // A fresh taught match supersedes speculative slow inference.
                                inference?.let { trace.discarded++; it.cancel() }; inference = null
                                val since = firstUse.getOrPut(local.skill.id) { clock() }
                                if (clock() - since >= local.skill.maxRunMs) throw LocalAbort("local_skill_limit")
                                trace.local++
                                direction = local.skill.direction; joystick = local.skill.joystick; camera = local.skill.camera
                                jump = local.skill.jump; attack = local.skill.attack
                            } else {
                                if (unknownSince == null) unknownSince = clock()
                                closeControl() // Unknown frames never renew previous movement while the cloud thinks.
                                if (inference?.isCompleted == true) {
                                    val intent = inference!!.await(); inference = null
                                    val answer = intent.answer
                                    if (answer == null) {
                                        trace.add(GameActionTiming(intent.frame.frameId, ++sequence, "cloud", profileRevision = profile.revision,
                                            capturedAtMs = intent.frame.capturedAtMs, readyAtMs = intent.frame.readyAtMs,
                                            decisionStartedAtMs = intent.started, decisionEndedAtMs = intent.ended, outcome = intent.status))
                                        throw LocalAbort(intent.status)
                                    }
                                    val questions = GameRealtimeAutomation.questions(profile)
                                    if (answer.keys != questions.keys || answer.any { (key, value) -> value.choice !in questions.getValue(key).options })
                                        throw LocalAbort("invalid_decision")
                                    if (answer.values.any { !it.probability.isFinite() || it.probability !in profile.minProbability..1.0 })
                                        throw LocalAbort("low_probability")
                                    when (answer.getValue("scene").choice) {
                                        "done" -> throw LocalAbort("goal_appears_done")
                                        "stop" -> throw LocalAbort("decision_stopped")
                                        "observe" -> throw LocalAbort("needs_observation")
                                    }
                                    if (answer.values.any { it.applicable?.let { p -> p.isFinite() && p in profile.minProbability..1.0 } != true })
                                        throw LocalAbort("low_applicability")
                                    // Never apply a cloud answer to an changed or aged scene just by re-stamping it.
                                    if (clock() - intent.frame.capturedAtMs !in 0..200 || !intent.frame.sameVisualContent(observation)) {
                                        trace.discarded++
                                        trace.add(GameActionTiming(intent.frame.frameId, ++sequence, "cloud", profileRevision = profile.revision,
                                            capturedAtMs = intent.frame.capturedAtMs, readyAtMs = intent.frame.readyAtMs,
                                            decisionStartedAtMs = intent.started, decisionEndedAtMs = intent.ended, outcome = "stale_decision"))
                                        throw LocalAbort("stale_decision")
                                    }
                                    source = "cloud"; selectedFrame = intent.frame; selectedStarted = intent.started; selectedEnded = intent.ended
                                    direction = answer.getValue("movement").choice.takeUnless { it == "stop" }?.let(GameDirection::valueOf)
                                    jump = answer["jump"]?.choice == "yes"; attack = answer["attack"]?.choice == "yes"
                                } else {
                                    if (inference == null && profile.localCloudFallback && profile.useJev &&
                                        clock() - unknownSince!! >= profile.observationMs * profile.localStableFrames) {
                                        if (decisions >= request.steps) throw LocalAbort("step_limit")
                                        val jev = model() ?: throw LocalAbort("jev_unavailable")
                                        decisions++; trace.cloud++
                                        val stateFrame = observation
                                        val attempt = decisions
                                        inference = async {
                                            val issued = clock()
                                            var failure = "decision_timeout"
                                            val response = try {
                                                withTimeoutOrNull(profile.decisionMs.toLong()) {
                                                    jev.chooseBatch(GameAutomation.decisionState(request.goal!!, profile, stateFrame, null, decisions),
                                                        GameRealtimeAutomation.questions(profile), "Active gameplay in the calibrated game; supplied controls apply.")
                                                }
                                            } catch (e: CancellationException) {
                                                trace.add(GameActionTiming(stateFrame.frameId, -attempt.toLong(), "cloud", profileRevision = profile.revision,
                                                    capturedAtMs = stateFrame.capturedAtMs, readyAtMs = stateFrame.readyAtMs,
                                                    decisionStartedAtMs = issued, decisionEndedAtMs = clock(), outcome = "superseded_or_cancelled"))
                                                throw e
                                            }
                                            catch (_: Exception) { failure = "decision_failed"; null }
                                            CloudIntent(stateFrame, issued, clock(), response, failure)
                                        }
                                    }
                                    // Initial two-frame confirmation is not an error; unmatched cases remain observation-only.
                                    if (!profile.localCloudFallback && clock() - unknownSince!! > maxOf(1000, profile.observationMs * profile.localStableFrames * 3))
                                        throw LocalAbort("local_scene_unmatched")
                                    continue
                                }
                            }
                            val now = clock()
                            val expires = minOf(now + minOf(250, profile.controlLeaseMs), selectedFrame.capturedAtMs + 200, start + request.budgetMs)
                            if (expires <= now) throw LocalAbort("stale_decision")
                            if (channel == null) {
                                val remaining = (start + request.budgetMs - now).toInt()
                                if (remaining < 1000) throw LocalAbort("budget_exhausted")
                                channel = environment.openControl(profile, GameControlSpec(session, profile, remaining))
                                    ?: throw LocalAbort("control_unavailable")
                            } else {
                                val state = channel!!.state()
                                if (state.status != "running") throw LocalAbort(state.status)
                            }
                            // Startup/target validation may consume the remaining frame lease.
                            if (clock() >= expires) throw LocalAbort("stale_decision")
                            val command = GameControlCommand(session, ++sequence, selectedFrame.capturedAtMs, clock(), expires,
                                direction, jump, attack, joystick, camera)
                            val input = channel!!.update(command)
                            val changedSkill = local != null && activeSkillId != local.skill.id
                            trace.add(GameActionTiming(selectedFrame.frameId, sequence, source, local?.skill?.id, profile.revision,
                                selectedFrame.capturedAtMs, selectedFrame.readyAtMs, selectedStarted, selectedEnded,
                                input.queuedAtMs, input.consumedAtMs, input.inputAtMs, outcome = input.status,
                                stimulusFrameId = local?.onsetFrameId?.takeIf { changedSkill },
                                stimulusCapturedAtMs = local?.onsetCapturedAtMs?.takeIf { changedSkill }))
                            if (input.status != "control_queued") throw LocalAbort(input.status)
                            activeSkillId = local?.skill?.id
                            moving.set(direction != null || joystick?.stopped == false || camera?.stopped == false)
                            if (steps.size < 20) steps += GameStepResult(local?.skill?.name ?: direction?.name ?: "stop", input.status,
                                input.eventsSent, input.maxLateMs, input.released, local?.score)
                            val feedback = local?.skill?.id?.let { feedbackMatchers[it] }
                            if (feedback != null && input.inputAtMs != null && observation.pixels?.let { feedback.matchScore(it) == null } == true) {
                                if (pendingFeedback.size >= 32) pendingFeedback.remove(pendingFeedback.keys.first())
                                pendingFeedback[sequence] = feedback
                            }
                        }
                        "step_limit"
                    } finally { collector.cancel(); inference?.cancel() }
                }
            }
            status = bounded ?: "budget_exhausted"
        } catch (e: LocalAbort) { status = e.status }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { status = "control_failed" }
        finally {
            val active = channel
            if (active != null) cleanup = withContext(NonCancellable) { withTimeoutOrNull(1200) { active.close() } }
                ?: GameInputResult("release_unconfirmed", released = false)
            if (cleanup?.released == false) status = "release_unconfirmed"
        }
        return GameRunResult(status, profile.id, steps, clock() - start,
            control = cleanup, observation = diagnostics, performance = trace.report())
    }
}
