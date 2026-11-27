package com.wangzan101.mika.cap.phone.game

import com.wangzan101.mika.core.cap.phone.game.GAME_RECORDING_MAX_MS
import com.wangzan101.mika.core.cap.phone.game.GameInputResult
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** Monitor the frozen virtual target while the blocking helper transaction runs on its own worker. */
internal suspend fun awaitGamePlayback(
    returned: Deferred<GameInputResult>,
    valid: suspend () -> Boolean,
    cancel: suspend () -> Unit,
): GameInputResult = try {
    withTimeout(GAME_RECORDING_MAX_MS + 2000) {
        while (!returned.isCompleted) {
            if (!valid()) throw GameReplayError("target_changed")
            delay(100)
        }
        returned.await()
    }
} finally {
    if (!returned.isCompleted) withContext(NonCancellable) { cancel() }
}
