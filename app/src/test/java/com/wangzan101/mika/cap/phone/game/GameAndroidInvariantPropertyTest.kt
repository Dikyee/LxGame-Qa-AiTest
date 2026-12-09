package com.wangzan101.mika.cap.phone.game

import com.wangzan101.mika.core.testing.Properties
import org.junit.Assert.*
import org.junit.Test

class GameAndroidInvariantPropertyTest {
    @Test fun oneFailingStopCallbackCannotPreventOthersOrClearTheStopLatch() {
        Properties.check("manual-stop-all-callbacks", cases = 150, generate = { it.nextInt(1, 20) to it.nextInt(20) }) { (count, failIndex) ->
            assertTrue(GameRunControls.resume())
            val calls = IntArray(count)
            val handles = List(count) { i -> GameRunControls.register { calls[i]++; if (i == failIndex % count) error("synthetic failure") }!! }
            try {
                GameRunControls.stopAll()
                assertTrue(calls.all { it == 1 }); assertTrue(GameRunControls.paused.value)
                assertNull(GameRunControls.register {}); assertFalse(GameRunControls.resume())
            } finally { handles.forEach { it.close(); it.close() }; assertTrue(GameRunControls.resume()) }
            assertEquals(0, GameRunControls.running.value)
        }
    }
    @Test fun nestingOneOwnerCannotAcquireOrReleaseAnotherOwnersSession() {
        Properties.check("session-owner-and-depth", cases = 500, generate = { it.nextInt(1, 100) }) { depth ->
            val owner = Any(); val stranger = Any()
            try {
                repeat(depth) { assertTrue(GameSessionGate.acquire(owner)); assertFalse(GameSessionGate.acquire(stranger)) }
                repeat(depth) { i ->
                    GameSessionGate.release(stranger); assertTrue(GameSessionGate.owns(owner))
                    GameSessionGate.release(owner); assertEquals(i + 1 < depth, GameSessionGate.owns(owner))
                }
                assertTrue(GameSessionGate.acquire(stranger)); assertFalse(GameSessionGate.acquire(owner))
            } finally { GameSessionGate.release(stranger); repeat(depth) { GameSessionGate.release(owner) } }
        }
    }
}
