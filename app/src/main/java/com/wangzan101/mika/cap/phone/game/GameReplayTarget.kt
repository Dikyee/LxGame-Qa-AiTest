package com.wangzan101.mika.cap.phone.game

import com.wangzan101.mika.core.cap.phone.game.GameRecording
import com.wangzan101.mika.core.cap.phone.game.GameReplayLayout
import com.wangzan101.mika.core.cap.phone.game.GameViewport
import com.wangzan101.mika.shell.IMikaShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    val layout: GameReplayLayout? = null,
    val valid: suspend () -> Boolean,
)

internal suspend fun readGameReplayLayout(shell: IMikaShell, displayId: Int, taskId: Int, pkg: String): GameReplayLayout =
    withContext(Dispatchers.IO) {
        val bundle = try { shell.gameReplayLayout(displayId, taskId, pkg) }
        catch (_: android.os.RemoteException) { throw GameReplayError("helper_upgrade_required") }
        if (bundle.getString("status") != "ok") throw GameReplayError("target_changed")
        val bounds = bundle.getIntArray("appBounds")?.takeIf { it.size == 4 }?.let { GameViewport(it[0], it[1], it[2], it[3]) }
        GameReplayLayout(bundle.getInt("densityDpi").takeIf { it > 0 }, bounds,
            bundle.getLong("gameVersionCode").takeIf { bundle.containsKey("gameVersionCode") })
    }

internal class GameReplayError(val reason: String) : Exception(reason)
