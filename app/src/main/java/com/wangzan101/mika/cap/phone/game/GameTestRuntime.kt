package com.wangzan101.mika.cap.phone.game

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import com.wangzan101.mika.core.cap.phone.game.*
import com.wangzan101.mika.settings.GameTestStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable internal data class GameDirectTestRequest(val caseId: String, val rounds: Int,
    val variables: Map<String, String>, val options: GameTestRunOptions)
data class GameDirectTestState(val status: String = "idle", val caseId: String = "", val profileId: String = "",
    val displayId: Int = -1, val taskId: Int = -1, val preparingInput: Boolean = false,
    val reportId: String? = null, val error: String? = null)

/** UI commands are owned by a foreground service, not a composable or a chat/model loop. */
object GameTestRuntime {
    private val mutable = MutableStateFlow(GameDirectTestState())
    val state = mutable.asStateFlow()
    private val frames = MutableStateFlow<Bitmap?>(null)
    val preview = frames.asStateFlow()
    @Volatile internal var service: GameTestService? = null
    private var owner: Any? = null
    internal var request: GameDirectTestRequest? = null; private set
    @Synchronized internal fun token(): Any? = owner
    @Synchronized internal fun publish(value: GameDirectTestState) { mutable.value = value }
    internal fun frame(value: Bitmap?) { frames.value = value }
    @Synchronized fun prepare(context: Context, caseId: String, rounds: Int, variables: Map<String, String>, options: GameTestRunOptions): String {
        // Wait for the previous Service instance to be destroyed before starting another session.
        if (owner != null || service != null || GameRunControls.running.value > 0) return "busy"
        if (GameRunControls.paused.value) return "manual_stop"
        val case = GameTestStore.get(context).state.value.cases.find { it.id == caseId } ?: return "case_unavailable"
        GameTestPreset("validate", caseId, "validate", variables, rounds, options).validate(case)
        val token = Any()
        if (!GameSessionGate.acquire(token)) return "busy"
        owner = token; request = GameDirectTestRequest(caseId, rounds, variables.toMap(), options)
        mutable.value = GameDirectTestState("preparing", caseId, case.profileId)
        try { context.applicationContext.startForegroundService(Intent(context, GameTestService::class.java)) }
        catch (_: Exception) { finish("foreground_service_unavailable"); return "foreground_service_unavailable" }
        return "preparing"
    }
    fun start() { service?.confirmStart() }
    fun prepareGesture(timeline: GameTimeline) { service?.prepareGesture(timeline) }
    fun closeReview() { service?.closeReview() }
    fun stop() { GameRunControls.stopAll() }
    @Synchronized internal fun finish(status: String, error: String? = null) {
        mutable.value = mutable.value.copy(status = status, preparingInput = false, error = error)
        frames.value = null; request = null
        owner?.let { GameSessionGate.release(it) }; owner = null
    }
}
