package com.wangzan101.mika.core.cap.phone.game

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class GameObservationWaitTest {
    @Test fun missingFirstFramesRecoverWithoutTouchingTheGameAndNewFramesMustAdvance() = runTest {
        val profile = GameProfile("p", "Game", "com.example.game")
        var count = 0
        val now = { 1000 + testScheduler.currentTime }
        val environment = object : GameEnvironment {
            override fun currentProfile(id: String) = profile
            override suspend fun valid(profile: GameProfile) = true
            override suspend fun observe(profile: GameProfile): GameObservation? {
                count++
                return if (count < 10) null else GameObservation(1920, 1080, now(), byteArrayOf(1))
            }
            override suspend fun inject(profile: GameProfile, timeline: GameTimeline): GameInputResult = error("Observation injected input")
            override fun release() { }
        }
        val first = awaitGameObservation(environment, profile, now)
        assertEquals("observed", first.status); assertEquals(9, first.diagnostics.missing)
        val next = awaitGameObservation(environment, profile, now, first.frame!!.capturedAtMs)
        assertEquals("observed", next.status); assertTrue(next.frame!!.capturedAtMs > first.frame.capturedAtMs)
    }
}
