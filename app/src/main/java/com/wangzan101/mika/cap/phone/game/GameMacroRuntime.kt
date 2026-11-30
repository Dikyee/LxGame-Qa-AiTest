package com.wangzan101.mika.cap.phone.game

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import com.wangzan101.mika.core.cap.phone.game.GameInputResult
import com.wangzan101.mika.core.cap.phone.game.GameReplayReport
import com.wangzan101.mika.core.cap.phone.game.GameTimeline
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class GameMacroState(val status: String = "idle", val profileId: String = "", val name: String = "",
                          val elapsedMs: Long = 0, val events: Int = 0,
                          val totalMs: Long = 0, val repeatIndex: Int = 0, val repeats: Int = 0,
                          val eventsExpected: Int = 0, val maxLateMs: Long = 0,
                          val startingState: String = "", val layoutWarnings: List<String> = emptyList(),
                          val report: GameReplayReport? = null, val displayId: Int = -1, val taskId: Int = -1,
                          val preparationInput: Boolean = false, val preparationError: String? = null)

/** A single foreground macro session shared by Settings and natural-language tools. */
object GameMacroRuntime {
    private val mutable = MutableStateFlow(GameMacroState())
    val state = mutable.asStateFlow()
    private val mutablePreview = MutableStateFlow<Bitmap?>(null)
    val preview = mutablePreview.asStateFlow()
    internal fun publishPreview(frame: Bitmap?) { mutablePreview.value = frame }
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
    fun record(context: Context, profileId: String, name: String, startingState: String): GameInputResult {
        val pending = start(context.applicationContext, Intent(context, GameMacroService::class.java).putExtra("mode", "record")
            .putExtra("profile", profileId).putExtra("name", name).putExtra("startingState", startingState), profileId, name)
        return pending.getCompletedOrPreparing()
    }
    /** Settings submits a command, with no waiting coroutine owned by the composable. */
    fun prepareReplay(context: Context, profileId: String, recordingId: String, repeats: Int): GameInputResult {
        if (repeats !in 1..10) return GameInputResult("replay_duration_limit")
        return start(context.applicationContext, replayIntent(context, profileId, recordingId, repeats), profileId, "")
            .getCompletedOrPreparing()
    }
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun CompletableDeferred<GameInputResult>.getCompletedOrPreparing() =
        if (isCompleted) getCompleted() else GameInputResult("preparing")
    private fun replayIntent(context: Context, profileId: String, recordingId: String, repeats: Int) =
        Intent(context, GameMacroService::class.java).putExtra("mode", "replay")
            .putExtra("profile", profileId).putExtra("recording", recordingId).putExtra("repeats", repeats)
    suspend fun replay(context: Context, profileId: String, recordingId: String, repeats: Int): GameInputResult {
        return replay(context, profileId, recordingId, repeats, null)
    }
    internal suspend fun replay(context: Context, profileId: String, recordingId: String, repeats: Int,
                                host: GameReplayHost?): GameInputResult {
        require(repeats in 1..10)
        val awaited = start(context.applicationContext, replayIntent(context, profileId, recordingId, repeats), profileId, "", host)
        return awaitOwnedGameReplay(awaited, if (host == null) null else suspend {
            if (synchronized(this) { completion === awaited }) stop()
        })
    }
    fun confirmReplay() { service?.confirmReplay() }
    fun confirmLayout() { service?.confirmLayout() }
    fun prepareGesture(timeline: GameTimeline) { service?.prepareGesture(timeline) }
    fun finishReview() { service?.finishReview() }
    fun begin() { service?.beginRecording() }
    fun save() { service?.saveRecording() }
    fun stop() { stopPending = true; service?.stopMacro() }
    @Synchronized internal fun finish(result: GameInputResult) {
        val report = result.replay
        mutable.value = mutable.value.copy(status = result.status, events = result.eventsSent,
            elapsedMs = report?.actionElapsedMs ?: mutable.value.elapsedMs,
            maxLateMs = result.maxLateMs, report = report ?: mutable.value.report)
        publishPreview(null)
        completion?.complete(result); completion = null; replayHost = null
    }
}
