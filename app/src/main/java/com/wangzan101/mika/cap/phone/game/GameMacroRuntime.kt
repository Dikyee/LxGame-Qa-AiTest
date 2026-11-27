package com.wangzan101.mika.cap.phone.game

import android.content.Context
import android.content.Intent
import com.wangzan101.mika.core.cap.phone.game.GameInputResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class GameMacroState(val status: String = "idle", val profileId: String = "", val name: String = "",
                          val elapsedMs: Long = 0, val events: Int = 0)

/** A single foreground macro session shared by Settings and natural-language tools. */
object GameMacroRuntime {
    private val mutable = MutableStateFlow(GameMacroState())
    val state = mutable.asStateFlow()
    @Volatile internal var service: GameMacroService? = null
    @Volatile internal var stopPending = false
    @Volatile internal var replayHost: GameReplayHost? = null
        private set
    private var completion: CompletableDeferred<GameInputResult>? = null
    @Synchronized internal fun busy() = completion != null
    @Synchronized internal fun publish(state: GameMacroState) { mutable.value = state }
    @Synchronized private fun start(context: Context, intent: Intent, profileId: String, name: String,
                                    host: GameReplayHost? = null): CompletableDeferred<GameInputResult> {
        if (completion != null || GameRunControls.running.value > 0) return CompletableDeferred(GameInputResult("busy"))
        if (GameRunControls.paused.value) return CompletableDeferred(GameInputResult("manual_stop"))
        val next = CompletableDeferred<GameInputResult>(); completion = next; stopPending = false; replayHost = host
        publish(GameMacroState("preparing", profileId, name))
        try { context.startForegroundService(intent) }
        catch (_: Exception) { finish(GameInputResult("foreground_service_unavailable")) }
        return next
    }
    fun record(context: Context, profileId: String, name: String, startingState: String) {
        start(context, Intent(context, GameMacroService::class.java).putExtra("mode", "record")
            .putExtra("profile", profileId).putExtra("name", name).putExtra("startingState", startingState), profileId, name)
    }
    suspend fun replay(context: Context, profileId: String, recordingId: String, repeats: Int): GameInputResult {
        return replay(context, profileId, recordingId, repeats, null)
    }
    internal suspend fun replay(context: Context, profileId: String, recordingId: String, repeats: Int,
                                host: GameReplayHost?): GameInputResult {
        require(repeats in 1..10)
        val completion = start(context, Intent(context, GameMacroService::class.java).putExtra("mode", "replay")
            .putExtra("profile", profileId).putExtra("recording", recordingId).putExtra("repeats", repeats), profileId, "", host)
        try { return completion.await() }
        catch (e: CancellationException) {
            if (!completion.isCompleted) withContext(NonCancellable) { stop() }
            throw e
        }
    }
    fun begin() { service?.beginRecording() }
    fun save() { service?.saveRecording() }
    fun stop() { stopPending = true; service?.stopMacro() }
    @Synchronized internal fun finish(result: GameInputResult) {
        mutable.value = mutable.value.copy(status = result.status, events = result.eventsSent)
        completion?.complete(result); completion = null; replayHost = null
    }
}
