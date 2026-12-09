package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.testing.Properties
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

class GameInvariantPropertyTest {
    private val p = GameProfile("demo", "Demo", "com.example.game", realtime = true, localRealtime = true,
        controlLeaseMs = 600, decisionMs = 1000, attack = GamePoint(750, 650), camera = GamePoint(700, 400))
    private fun pixels() = GamePixels(128, 64, IntArray(128 * 64) { i -> if ((i % 128 / 8 + i / 128 / 8) % 2 == 0) 0x282828 else 0xdcdcdc })
    private fun anchor(pixels: GamePixels) = GameVisualAnchor(0, 0, 999, 999, GameVisualAnchor.sample(pixels, 0, 0, 999, 999))
    private fun skill(pixels: GamePixels) = GameLocalSkill("walk", "Walk", "Walk right", 1920, 1080, anchor(pixels),
        direction = GameDirection.right, confirmed = true)

    // Independent reference: direct normalized pixel addressing and channel-wise distance; no compiled cache/pruning.
    private fun reference(a: GameVisualAnchor, f: GamePixels): Double {
        val errors = a.rgb.mapIndexed { i, expected ->
            val u = a.left + (a.right - a.left) * (i % 16 + .5) / 16
            val v = a.top + (a.bottom - a.top) * (i / 16 + .5) / 16
            val actual = f.pixel((u * (f.width - 1) / 999).roundToInt(), (v * (f.height - 1) / 999).roundToInt())
            listOf(16, 8, 0).map { abs(((actual shr it) and 255) - ((expected shr it) and 255)) }
        }
        return minOf(1.0 - errors.sumOf { it.sum().toLong() } / (256.0 * 3 * 255), errors.count { it.max() <= 32 } / 256.0)
    }

    @Test fun compiledAndPrunedScoresAreExactlyEquivalentIncludingThresholdBoundaries() {
        Properties.check("anchor-score-equivalence", cases = 1500, generate = { r -> r.nextInt() }) { seed ->
            val r = Random(seed)
            val width = r.nextInt(2, 641); val height = r.nextInt(2, 641)
            val original = GamePixels(width, height, IntArray(width * height) { r.nextInt(0x1000000) })
            val left = r.nextInt(0, 968); val top = r.nextInt(0, 968)
            var a = GameVisualAnchor(left, top, r.nextInt(left + 32, 1000), r.nextInt(top + 32, 1000), emptyList())
            a = a.copy(rgb = GameVisualAnchor.sample(original, a.left, a.top, a.right, a.bottom))
            val changed = GamePixels(width, height, original.rgb.map { if (r.nextInt(100) < 6) it xor r.nextInt(0x1000000) else it }.toIntArray())
            val score = reference(a, changed)
            for (threshold in listOf(.90, .97, 1.0, score.coerceIn(.90, 1.0), Math.nextUp(score).coerceIn(.90, 1.0))) {
                val matcher = GameAnchorMatcher(a.copy(threshold = threshold))
                assertEquals(score, matcher.score(changed), 0.0)
                assertEquals(if (score >= threshold) score else null, matcher.matchScore(changed))
                // Reuse a compiled matcher at a different geometry, then restore its prior geometry.
                val small = GamePixels(8, 8, IntArray(64) { r.nextInt(0x1000000) })
                assertEquals(reference(a, small), matcher.score(small), 0.0)
                assertEquals(score, matcher.score(changed), 0.0)
            }
        }
    }

    @Test fun cachedPixelsAndPngRemainImmutableAndHashCollisionsNeverAuthorizeEqualScenes() {
        Properties.check("owned-frame-and-collisions", generate = { it.nextInt(0, 80) }) { n ->
            val source = intArrayOf(n, 31, 4, 5, 6, 7, 8, 9)
            val colliding = source.copyOf().apply { this[0]++; this[1] -= 31 }
            assertEquals(source.contentHashCode(), colliding.contentHashCode())
            val a = GamePixels(4, 2, source); val b = GamePixels(4, 2, colliding)
            val hash = a.signature()
            source.fill(0); a.rgb.fill(0)
            assertEquals(n, a.pixel(0, 0)); assertEquals(hash, a.signature()); assertFalse(a.sameContent(b))
            assertTrue(a.sameContent(GamePixels(4, 2, a.rgb)))
            val bytes = byteArrayOf(n.toByte(), 31)
            val first = GameObservation(10, 20, 100, bytes)
            val second = GameObservation(10, 20, 110, byteArrayOf((n + 1).toByte(), 0))
            assertEquals(first.signature(), second.signature()); assertFalse(first.sameVisualContent(second))
            bytes.fill(0); first.png.fill(0)
            assertEquals(n.toByte(), first.png[0]); assertEquals(31.toByte(), first.png[1])
        }
    }

    @Test fun stabilityRequiresNewFramesAndResetsOnScopeLossWithoutResettingTheHighWatermark() {
        Properties.check("fresh-confirmed-scoped-local-control", generate = { it.nextInt(1, 4) to it.nextLong(1000, 100000) }) { (stable, start) ->
            val f = pixels(); val s = skill(f); val profile = p.copy(localStableFrames = stable, localSkills = listOf(s))
            val policy = GameLocalPolicy(profile, "  Walk   right  ")
            fun frame(t: Long, width: Int = 1920) = GameObservation(width, 1080, t, byteArrayOf(), f)
            repeat(stable) { i ->
                assertEquals(i + 1 >= stable, policy.match(frame(start + i)) != null)
                assertNull(policy.match(frame(start + i)))
                assertNull(policy.match(frame(start - 1)))
            }
            assertNull(policy.match(frame(start + stable, width = 1600)))
            repeat(stable) { i -> assertEquals(i + 1 >= stable, policy.match(frame(start + stable + 1 + i)) != null) }
            for (draft in listOf(s.copy(confirmed = false), s.copy(goal = "Walk left"), s.copy(width = 1600))) {
                val other = GameLocalPolicy(profile.copy(localSkills = listOf(draft)), "Walk right")
                repeat(4) { assertNull(other.match(frame(start + it))) }
            }
            val ambiguous = GameLocalPolicy(profile.copy(localSkills = listOf(s, s.copy(id = "other", direction = GameDirection.left))), "Walk right")
            repeat(4) { assertNull(ambiguous.match(frame(start + it))) }
        }
    }

    @Test fun rejectedMailboxUpdatesAreObservationallyInertAndCloseIsAbsorbing() {
        Properties.check("mailbox-model", cases = 500, generate = { r -> List(r.nextInt(1, 120)) { r.nextInt(0, 10) } },
            shrink = { xs -> sequenceOf(xs.take(xs.size / 2), xs.dropLast(1)).filter { it.isNotEmpty() && it.size < xs.size } }) { ops ->
            var now = 1000L
            val mailbox = GameControlMailbox(GameControlSpec("session", p, 2000)) { now }
            var highest = 0L
            var expected: GameControlCommand? = null
            var closed = false
            for (op in ops) {
                val valid = GameControlCommand("session", highest + 1, now, now, now + 500, GameDirection.right)
                when (op) {
                    0 -> { closed = true; expected = null; mailbox.close() }
                    1 -> { assertEquals(expected, mailbox.take()); expected = null }
                    2 -> now++
                    else -> {
                        val candidate = when (op) {
                            3 -> valid
                            4 -> valid.copy(sessionId = "other")
                            5 -> valid.copy(sequence = highest)
                            6 -> valid.copy(expiresAtMs = now)
                            7 -> valid.copy(issuedAtMs = now + 1)
                            8 -> valid.copy(joystick = GameAxis(Double.NaN, 0.0))
                            else -> valid.copy(expiresAtMs = now + 601)
                        }
                        val status = mailbox.offer(candidate)
                        if (closed) assertEquals("control_closed", status)
                        else if (op == 3) { assertEquals("control_queued", status); highest++; expected = candidate }
                        else assertNotEquals("control_queued", status)
                    }
                }
            }
            assertEquals(expected, mailbox.take()); assertNull(mailbox.take())
        }
    }

    @Test fun generatedMultitouchStreamsPreserveAllPointersAndReleaseOnlyTheActionPointer() {
        Properties.check("timeline-pointer-model", generate = { it.nextLong() }) { seed ->
            val r = Random(seed); val active = linkedMapOf<Int, GamePoint>(); val events = mutableListOf<GameEvent>()
            var t = 0L
            repeat(40) {
                val id = r.nextInt(3); val point = GamePoint(r.nextInt(1000), r.nextInt(1000))
                val touch = if (id !in active) GameTouch.Down else if (r.nextBoolean()) GameTouch.Move else GameTouch.Up
                events += GameEvent(t, touch, id, point)
                if (touch == GameTouch.Up) active.remove(id) else active[id] = point
                t += r.nextLong(0, 10)
            }
            for ((id, point) in active.toMap()) events += GameEvent(++t, GameTouch.Up, id, point)
            if (events.last().atMs == 0L) return@check
            val frames = GameTimeline(events).frames()
            val model = linkedMapOf<Int, GamePoint>()
            for ((event, frame) in events.zip(frames)) {
                model[event.pointer] = event.point
                assertEquals(model.map { GameFinger(it.key, it.value) }, frame.fingers)
                assertEquals(event.pointer, frame.fingers[frame.actionIndex].id)
                assertTrue(frame.fingers.size <= 3); assertEquals(frame.fingers.size, frame.fingers.map { it.id }.distinct().size)
                if (event.touch == GameTouch.Up) model.remove(event.pointer)
            }
            assertTrue(model.isEmpty())
            // A stream without the final UP of a live pointer is rejected before any injection.
            val simple = GameTimeline(listOf(GameEvent(0, GameTouch.Down, 0, GamePoint(2, 3)), GameEvent(1, GameTouch.Move, 0, GamePoint(4, 5))))
            assertTrue(runCatching { simple.frames() }.isFailure)
        }
    }

    @Test fun controlLeaseCancellationTargetLossAndFailedInjectionAlwaysAttemptCleanup() {
        Properties.check("continuous-control-release", cases = 700, generate = { it.nextInt(4) to it.nextInt(1, 35) }) { (cause, tick) ->
            var now = 1000L; val sent = mutableListOf<Pair<Long, GameTouchFrame>>(); var cancels = 0
            val mailbox = GameControlMailbox(GameControlSpec("session", p, 2000)) { now }
            val deadline = now + 600
            mailbox.offer(GameControlCommand("session", 1, now, now, deadline, GameDirection.right, true, true, camera = GameAxis(.5, 0.0)))
            val trip = 1000 + tick * 16L
            val result = GameControlRunner.run(mailbox, 1920, 1080, { now }, { now += it },
                valid = { cause != 1 || now < trip }, cancelled = { cause == 0 && now >= trip },
                send = { f, _ -> sent += now to f; cause != 2 || now < trip },
                release = { fingers, _ -> cancels++; assertTrue(fingers.isNotEmpty()); true })
            assertTrue(result.released); assertEquals(1, cancels)
            assertTrue(sent.all { it.first < deadline && it.second.fingers.size <= 4 })
            assertEquals("control_closed", mailbox.offer(GameControlCommand("session", 2, now, now, now + 500)))
            if (cause == 3) assertEquals("control_expired", result.status)
        }
    }

    @Test fun missingTimingEvidenceStaysNullAndIndexedFeedbackMatchesTheReferenceScan() {
        Properties.check("trace-feedback-and-quantiles", cases = 300, generate = { it.nextInt(0, 2001) }) { size ->
            val trace = GamePerformanceTrace("synthetic")
            repeat(size) { i -> trace.add(GameActionTiming(i.toLong(), i.toLong(), "local", profileRevision = 1, capturedAtMs = 10,
                readyAtMs = 12, decisionStartedAtMs = 12, decisionEndedAtMs = 13, inputAtMs = if (i % 2 == 0) 20 else null, outcome = "synthetic")) }
            repeat(size) { i -> trace.feedback(i.toLong(), 19); trace.feedback(i.toLong(), 30); trace.feedback(i.toLong(), 40) }
            val report = trace.report(); val retained = minOf(1800, size)
            assertEquals(retained, report.samples.size); assertEquals((size - 1800).coerceAtLeast(0), report.omittedSamples)
            assertEquals((retained + 1) / 2, report.feedbackSamples); assertFalse(report.taskCompletionVerified)
            assertTrue(report.samples.all { if (it.sequence % 2 == 0L) it.feedbackAtMs == 30L else it.feedbackAtMs == null })
            if (retained == 0) assertNull(report.captureToInputP95Ms) else assertEquals(10L, report.captureToInputP95Ms)
        }
        assertNull(GamePerformanceTrace.p95(emptyList())); assertNull(GamePerformanceTrace.p95(listOf(-1)))
    }
}
