package com.wangzan101.mika.cap.phone.game

import com.wangzan101.mika.core.cap.phone.game.GameRecording
import com.wangzan101.mika.shell.IMikaShell

/** A task-owned display is borrowed, never released by the recording service. */
internal fun interface GameReplayHost {
    suspend fun prepare(recording: GameRecording): GameReplayTarget
}

internal data class GameReplayTarget(
    val shell: IMikaShell,
    val displayId: Int,
    val taskId: Int,
    val width: Int,
    val height: Int,
    val rotation: Int,
    val valid: suspend () -> Boolean,
)

internal class GameReplayError(val reason: String) : Exception(reason)
