package com.wangzan101.mika.cap.phone.game

import org.junit.Assert.assertEquals
import org.junit.Assert.*
import org.junit.Test

class GameRunControlsTest {
    @Test fun stopAffectsRegisteredRunsAndClosedRunsAreRemoved() {
        GameRunControls.resume()
        var firstStops = 0; var secondStops = 0
        val first = GameRunControls.register { firstStops++ }!!
        val second = GameRunControls.register { secondStops++ }!!
        try {
            assertEquals(2, GameRunControls.running.value)
            GameRunControls.stopAll()
            assertEquals(1, firstStops); assertEquals(1, secondStops)
            first.close()
            GameRunControls.stopAll()
            assertEquals(1, firstStops); assertEquals(2, secondStops)
        } finally { first.close(); second.close(); GameRunControls.resume() }
        assertEquals(0, GameRunControls.running.value)
    }

    @Test fun stopLatchRejectsNewRunsUntilExplicitResumeAfterCleanup() {
        GameRunControls.resume()
        val active = GameRunControls.register {}!!
        try {
            GameRunControls.stopAll()
            assertTrue(GameRunControls.paused.value)
            assertNull(GameRunControls.register { fail("Stopped run registered") })
            assertFalse(GameRunControls.resume())
            active.close()
            assertTrue(GameRunControls.resume())
            assertFalse(GameRunControls.paused.value)
            GameRunControls.register {}!!.close()
        } finally { active.close(); GameRunControls.resume() }
    }

    @Test fun stoppingWithoutAnActiveRunStillRequiresExplicitResume() {
        GameRunControls.resume(); GameRunControls.stopAll()
        try { assertNull(GameRunControls.register {}); assertTrue(GameRunControls.paused.value) }
        finally { GameRunControls.resume() }
    }
}
