package com.wangzan101.mika.cap.phone.game

import org.junit.Assert.*
import org.junit.Test

class GameSessionGateTest {
    @Test fun testCanNestOwnReplayButOtherActionsStayBlockedUntilAllOwnersFinish() {
        val test = Any(); val other = Any()
        try {
            assertTrue(GameSessionGate.acquire(test)); assertTrue(GameSessionGate.acquire(test)); assertFalse(GameSessionGate.acquire(other))
            GameSessionGate.release(test); assertFalse(GameSessionGate.acquire(other)); assertTrue(GameSessionGate.owns(test))
            GameSessionGate.release(test); assertTrue(GameSessionGate.acquire(other)); GameSessionGate.release(other)
        } finally { GameSessionGate.release(test); GameSessionGate.release(other) }
    }
    @Test fun aForeignReleaseCannotUnlockTheCurrentSession() {
        val test = Any(); val other = Any()
        try {
            assertTrue(GameSessionGate.acquire(test)); GameSessionGate.release(other)
            assertFalse(GameSessionGate.acquire(other)); assertTrue(GameSessionGate.owns(test))
        } finally { GameSessionGate.release(test) }
    }
}
