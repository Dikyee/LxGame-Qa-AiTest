package com.wangzan101.mika.core.cap.phone.game

import org.junit.Assert.*
import org.junit.Test

class GameControlTest {
    private class Harness(val profile: GameProfile = GameProfile("demo", "Demo", "com.example.game", useJev = true,
        realtime = true, controlLeaseMs = 600, attack = GamePoint(750, 650))) {
        var now = 1000L
        var cancelAt = Long.MAX_VALUE
        var invalidAt = Long.MAX_VALUE
        var failAtEvent = -1
        var lateSleep = false
        var releaseOk = true
        var slowValidCall = -1
        var validCalls = 0
        val sent = mutableListOf<Triple<Long, GameTouchFrame, Long>>()
        var released = emptyList<GameFinger>()
        var releaseCount = 0
        val hooks = sortedMapOf<Long, () -> Unit>()
        val mailbox = GameControlMailbox(GameControlSpec("session", profile, 2000), { now })
        fun command(seq: Long, direction: GameDirection? = GameDirection.right, jump: Boolean = false, attack: Boolean = false) =
            GameControlCommand("session", seq, now, now, now + profile.controlLeaseMs, direction, jump, attack)
        fun offer(seq: Long, direction: GameDirection? = GameDirection.right, jump: Boolean = false, attack: Boolean = false) =
            mailbox.offer(command(seq, direction, jump, attack))
        fun at(offset: Long, action: () -> Unit) { hooks[1000 + offset] = action }
        fun run() = GameControlRunner.run(mailbox, 1920, 1080, { now }, { ms ->
            now += ms + if (lateSleep) 200 else 0
            while (hooks.isNotEmpty() && hooks.firstKey() <= now) hooks.remove(hooks.firstKey())!!.invoke()
        }, { if (++validCalls == slowValidCall) now += 700; now < invalidAt }, { now >= cancelAt }, send = { frame, down ->
            sent += Triple(now, frame, down)
            sent.size != failAtEvent
        }, release = { fingers, _ -> releaseCount++; released = fingers; releaseOk })
    }

    @Test fun turnsUpdateOneGestureWithoutReleasingJoystick() {
        val h = Harness(); assertEquals("control_queued", h.offer(1))
        h.at(240) { h.offer(2, GameDirection.left) }
        h.at(480) { h.offer(3, GameDirection.up) }
        val r = h.run()
        assertEquals("control_expired", r.status); assertTrue(r.released); assertEquals(3L, r.sequence)
        val frames = h.sent.map { it.second }
        assertEquals(1, frames.count { it.touch == GameTouch.Down })
        assertEquals(0, frames.count { it.touch == GameTouch.Up })
        assertEquals(1, h.sent.map { it.third }.distinct().size)
        for (d in listOf(GameDirection.right, GameDirection.left, GameDirection.up))
            assertTrue(frames.any { it.fingers.single().point == GamePlanner.joystickPoint(h.profile, d, 1920, 1080) })
        assertEquals(listOf(0), h.released.map { it.id })
    }

    @Test fun jumpAndAttackHaveIndependentLifetimesWhileMovementStaysHeld() {
        val h = Harness(); h.offer(1, jump = true)
        h.at(32) { h.offer(2, attack = true) }
        val r = h.run()
        assertTrue(r.released)
        val attackDown = h.sent.map { it.second }.first { it.touch == GameTouch.Down && it.fingers.any { f -> f.id == 2 } }
        assertEquals(listOf(0, 1, 2), attackDown.fingers.map { it.id }); assertEquals(2, attackDown.actionIndex)
        val attackUp = h.sent.map { it.second }.first { it.touch == GameTouch.Up && it.fingers[it.actionIndex].id == 2 }
        assertEquals(listOf(0, 2), attackUp.fingers.map { it.id }); assertEquals(1, attackUp.actionIndex)
        assertFalse(h.sent.any { (_, f, _) -> f.touch == GameTouch.Up && f.fingers[f.actionIndex].id == 0 })
        assertEquals(listOf(0), h.released.map { it.id })
    }

    @Test fun stopDirectionReleasesJoystickWithoutCancellingHeldButton() {
        val h = Harness(); h.offer(1, jump = true)
        h.at(32) { h.offer(2, null) }
        h.run()
        val up = h.sent.map { it.second }.filter { it.touch == GameTouch.Up }
        assertEquals(listOf(0, 1), up.map { it.fingers[it.actionIndex].id })
        assertEquals(listOf(0, 1), up.first().fingers.map { it.id })
        assertEquals(listOf(1), up.last().fingers.map { it.id })
        assertEquals(0, h.releaseCount)
    }

    @Test fun helperExpiresWithoutNetworkOrApplicationHeartbeat() {
        val h = Harness(); h.offer(1)
        assertEquals("control_expired", h.run().status)
        assertTrue(h.now in 1600..1616); assertEquals(1, h.releaseCount)
        assertEquals("control_closed", h.offer(2))
    }

    @Test fun lateNewCommandCannotResurrectAnExpiredGesture() {
        val h = Harness(); h.offer(1)
        h.at(608) { h.offer(2, GameDirection.left) }
        assertEquals("control_expired", h.run().status)
        assertEquals(1L, h.sent.map { it.third }.distinct().size.toLong())
        assertFalse(h.sent.any { (_, f, _) -> f.fingers.any { it.point.x < h.profile.joystick.x } })
        assertEquals("control_closed", h.offer(3))
    }

    @Test fun rejectedSessionSequenceTimesAndButtonsDoNotChangeAcceptedCommand() {
        val h = Harness(); val c = h.command(1)
        assertEquals("wrong_session", h.mailbox.offer(c.copy(sessionId = "old")))
        assertEquals("stale_command", h.mailbox.offer(c.copy(issuedAtMs = h.now + 1)))
        assertEquals("stale_command", h.mailbox.offer(c.copy(expiresAtMs = h.now)))
        assertEquals("stale_command", h.mailbox.offer(c.copy(expiresAtMs = h.now + 601)))
        assertEquals("stale_command", h.mailbox.offer(c.copy(capturedAtMs = h.now - 2100)))
        assertEquals("control_queued", h.mailbox.offer(c))
        assertEquals("superseded_command", h.mailbox.offer(c.copy(jump = true)))
        assertEquals(c, h.mailbox.take())
        val noButton = Harness(h.profile.copy(jump = null))
        assertEquals("uncalibrated_button", noButton.offer(1, jump = true))
    }

    @Test fun mailboxKeepsOnlyLatestDecisionWithoutGrowingQueue() {
        val h = Harness(); h.offer(1, GameDirection.left); h.offer(2, GameDirection.right)
        assertEquals(2L, h.mailbox.take()!!.sequence); assertNull(h.mailbox.take())
    }

    @Test fun repeatedButtonDecisionsRespectCooldownWithoutResettingReleaseTimer() {
        val h = Harness(); h.offer(1, jump = true)
        h.at(32) { h.offer(2, jump = true) }
        h.at(100) { h.offer(3, jump = true) }
        h.at(520) { h.offer(4, jump = true) }
        h.run()
        val jumps = h.sent.filter { (_, f, _) -> f.touch == GameTouch.Down && f.fingers[f.actionIndex].id == 1 }
        assertEquals(2, jumps.size)
        val firstUp = h.sent.first { (_, f, _) -> f.touch == GameTouch.Up && f.fingers[f.actionIndex].id == 1 }
        assertEquals(1080L, firstUp.first)
    }

    @Test fun cancellationAndTargetChangesReleaseAllActivePointers() {
        for (cause in listOf("cancelled", "target_changed")) {
            val h = Harness(); h.offer(1, jump = true, attack = true)
            if (cause == "cancelled") h.cancelAt = 1032 else h.invalidAt = 1032
            assertEquals(cause, h.run().status)
            assertEquals(listOf(0, 1, 2), h.released.map { it.id }); assertEquals(1, h.releaseCount)
        }
    }

    @Test fun rejectedInjectionAndUnconfirmedCancelRemainVisible() {
        val h = Harness(); h.offer(1, jump = true); h.failAtEvent = 2; h.releaseOk = false
        val r = h.run()
        assertEquals("input_failed", r.status); assertFalse(r.released)
        assertEquals(listOf(0, 1), h.released.map { it.id })
    }

    @Test fun schedulerOverrunStopsInsteadOfBurstingDelayedTouches() {
        val h = Harness(); h.offer(1); h.lateSleep = true
        val r = h.run()
        assertEquals("timing_overrun", r.status); assertTrue(r.maxLateMs > 120); assertTrue(r.released)
        assertEquals(1, h.sent.size)
    }

    @Test fun sessionBudgetCannotBeExtendedByValidCommands() {
        val h = Harness(); h.offer(1)
        for ((index, at) in listOf(400L, 800L, 1200L, 1600L).withIndex()) h.at(at) { h.offer(index + 2L) }
        val r = h.run()
        assertEquals("budget_exhausted", r.status); assertTrue(h.now in 3000..3016); assertTrue(r.released)
    }

    @Test fun aSlowSystemTargetCheckCannotSendAnExpiredFirstTouch() {
        for (call in listOf(1, 2)) {
            val h = Harness(); h.offer(1); h.slowValidCall = call
            val r = h.run()
            assertTrue(r.status in setOf("control_expired", "timing_overrun"))
            assertTrue(h.sent.isEmpty()); assertTrue(r.released)
            assertTrue(r.maxLateMs >= 700)
        }
    }

    @Test fun arbitraryAxisAndCameraRemainIndependentOfMovementAndButtons() {
        val p = Harness().profile.copy(camera = GamePoint(600, 500))
        val h = Harness(p)
        val command = h.command(1, null, jump = true, attack = true).copy(joystick = GameAxis(.3, -.4), camera = GameAxis(.5, 0.0))
        assertEquals("control_queued", h.mailbox.offer(command))
        val r = h.run()
        assertTrue(h.sent.any { (_, f, _) -> f.fingers.map { it.id }.containsAll(listOf(0, 1, 2, 3)) })
        assertTrue(h.sent.any { (_, f, _) -> f.touch == GameTouch.Move && f.fingers.any { it.id == 3 && it.point.x > 600 } })
        assertTrue(r.inputAtMs != null); assertTrue(r.consumedAtMs != null)
        assertTrue(r.released); assertEquals(listOf(0, 3), h.released.map { it.id })
    }

    @Test fun outOfRangeAxisAndUncalibratedCameraAreRejectedBeforeTouch() {
        val h = Harness()
        assertEquals("invalid_axis", h.mailbox.offer(h.command(1, null).copy(joystick = GameAxis(1.0, 1.0))))
        assertEquals("uncalibrated_camera", h.mailbox.offer(h.command(1).copy(camera = GameAxis(.5, 0.0))))
        assertNull(h.mailbox.take()); assertTrue(h.sent.isEmpty())
    }
}
