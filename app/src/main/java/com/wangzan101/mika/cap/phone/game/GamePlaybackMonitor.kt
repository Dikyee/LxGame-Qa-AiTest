package com.wangzan101.mika.cap.phone.game

import com.wangzan101.mika.core.cap.phone.game.GAME_RECORDING_MAX_MS
import com.wangzan101.mika.core.cap.phone.game.GameInputResult
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CancellationException

/** Only the task that owns a replay may cancel it when its waiter disappears. */
internal suspend fun awaitOwnedGameReplay(returned: Deferred<GameInputResult>, cancelOwned: (suspend () -> Unit)?): GameInputResult {
    try { return returned.await() }
    catch (e: CancellationException) {
        if (!returned.isCompleted && cancelOwned != null) withContext(NonCancellable) { cancelOwned() }
        throw e
    }
}

/** Monitor the frozen virtual target while the blocking helper transaction runs on its own worker. */
internal suspend fun awaitGamePlayback(
    returned: Deferred<GameInputResult>,
    valid: suspend () -> Boolean,
    cancel: suspend () -> Unit,
    progress: suspend () -> Unit = {},
): GameInputResult = try {
    withTimeout(GAME_RECORDING_MAX_MS + 2000) {
        while (!returned.isCompleted) {
            if (!valid()) throw GameReplayError("target_changed")
            progress()
            delay(100)
        }
        returned.await()
    }
} finally {
    if (!returned.isCompleted) withContext(NonCancellable) { cancel() }
}
