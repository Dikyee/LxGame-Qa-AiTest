package com.wangzan101.mika.cap.phone.game

import com.wangzan101.mika.core.cap.phone.game.GameInputResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class GamePlaybackMonitorTest {
    @Test fun leavingASettingsWaiterKeepsTheIndependentServiceCompletionAlive() = runTest {
        val completion = CompletableDeferred<GameInputResult>()
        val waiter = launch { awaitOwnedGameReplay(completion, null) }
        delay(10); waiter.cancelAndJoin()
        assertTrue(waiter.isCancelled); assertFalse(completion.isCancelled)
        completion.complete(GameInputResult("replay_complete", 2))
        assertEquals("replay_complete", completion.await().status)
    }
    @Test fun cancellingTheChatOwnerRequestsStopButCompletedOrRejectedCallsDoNot() = runTest {
        var stopped = 0
        val completion = CompletableDeferred<GameInputResult>()
        val waiter = launch { awaitOwnedGameReplay(completion) { delay(10); stopped++ } }
        delay(10); waiter.cancelAndJoin(); assertEquals(1, stopped)
        assertEquals("busy", awaitOwnedGameReplay(CompletableDeferred(GameInputResult("busy"))) { stopped++ }.status)
        assertEquals(1, stopped)
    }
    @Test fun progressIsObservedWithoutChangingTargetChecksOrActualWorkerResult() = runTest {
        val returned = CompletableDeferred<GameInputResult>(); var progress = 0
        launch { delay(800); returned.complete(GameInputResult("injected", 4)) }
        val result = awaitGamePlayback(returned, { true }, { fail("Already completed") }, { progress++ })
        assertEquals(4, result.eventsSent); assertTrue(progress >= 7)
    }
    @Test fun unavailableFramesDoNotBlockAValidVirtualTarget() = runTest {
        val returned = CompletableDeferred<GameInputResult>()
        var checks = 0; var cancels = 0
        launch { delay(12000); returned.complete(GameInputResult("injected", 3)) }
        val result = awaitGamePlayback(returned, { checks++; true }, { cancels++ })
        assertEquals("injected", result.status)
        assertTrue(checks >= 100) // A long hold is monitored; there is no frame dependency.
        assertEquals(0, cancels)
    }

    @Test fun movedTaskDestroyedDisplayOrRevokedPermissionCancelsTheWorker() = runTest {
        val returned = CompletableDeferred<GameInputResult>()
        var stillValid = true; var cancels = 0
        launch { delay(250); stillValid = false }
        try {
            awaitGamePlayback(returned, { stillValid }, { cancels++ })
            fail("Changed virtual target was accepted")
        } catch (e: GameReplayError) { assertEquals("target_changed", e.reason) }
        assertEquals(1, cancels)
        assertFalse(returned.isCompleted) // Caller must still wait for explicit helper release acknowledgement.
    }

    @Test fun parentCancellationStillSendsStopOnTheBoundOwner() = runTest {
        val returned = CompletableDeferred<GameInputResult>(); var cancels = 0
        val monitor = async { awaitGamePlayback(returned, { true }, { delay(20); cancels++ }) }
        delay(100); monitor.cancelAndJoin()
        assertTrue(monitor.isCancelled)
        assertEquals(1, cancels)
    }

    @Test fun deadHelperTimesOutAndRequestsReleaseInsteadOfCompletingSuccessfully() = runTest {
        val returned = CompletableDeferred<GameInputResult>(); var cancels = 0
        try {
            awaitGamePlayback(returned, { true }, { cancels++ }); fail("Dead helper reported success")
        } catch (_: TimeoutCancellationException) { }
        assertEquals(1, cancels)
    }

    @Test fun unconfirmedReleaseIsPreservedForTheServiceStopLatch() = runTest {
        val value = GameInputResult("release_unconfirmed", released = false)
        val result = awaitGamePlayback(CompletableDeferred(value), { true }, { fail("Completed helper was cancelled") })
        assertEquals(value, result)
        assertFalse(result.released)
    }
}
