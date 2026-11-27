package com.wangzan101.mika.cap.phone.game

import org.junit.Assert.assertEquals
import org.junit.Test

class GameRunControlsTest {
    @Test fun stopAffectsRegisteredRunsAndClosedRunsAreRemoved() {
        var firstStops = 0; var secondStops = 0
        val first = GameRunControls.register { firstStops++ }
        val second = GameRunControls.register { secondStops++ }
        try {
            assertEquals(2, GameRunControls.running.value)
            GameRunControls.stopAll()
            assertEquals(1, firstStops); assertEquals(1, secondStops)
            first.close()
            GameRunControls.stopAll()
            assertEquals(1, firstStops); assertEquals(2, secondStops)
        } finally { first.close(); second.close() }
        assertEquals(0, GameRunControls.running.value)
    }
}
