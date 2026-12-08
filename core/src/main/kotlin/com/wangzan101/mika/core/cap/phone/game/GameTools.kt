package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.cap.phone.PhoneCapability
import com.wangzan101.mika.core.cap.phone.PhoneTool
import com.wangzan101.mika.core.cap.phone.phone
import com.wangzan101.mika.core.prompt.Prompts
import com.wangzan101.mika.core.tool.*
import kotlinx.serialization.json.*

internal object PhoneGameProfiles : PhoneTool {
    override val verb = Verb.GameProfiles
    override val risk = Risk.Read
    override val label = "游戏配置"
    override val sandboxCallable = false
    override val entry = Entry.Alone
    override val offScreen = true
    override val def = ToolDef("phone_game_profiles", Prompts.tool("phone_game_profiles"))
    override fun available(ctx: ToolContext) = gameAvailable(ctx)
    override suspend fun execute(a: Args, ctx: ToolContext) = ToolExecution(buildJsonObject {
        put("ok", true)
        put("profiles", JsonArray(ctx.phone.game!!.profiles().map { p -> buildJsonObject {
            put("id", p.id); put("name", p.name); put("app", p.packageName); put("landscape", p.landscape)
            put("jev", p.useJev); put("skillMs", p.skillMs); put("realtime", p.realtime)
            put("localRealtime", p.localRealtime); put("localCloudFallback", p.localCloudFallback)
            put("localSkills", JsonArray(p.localSkills.filter { it.confirmed }.map { skill -> buildJsonObject {
                put("id", skill.id); put("name", skill.name); put("goal", skill.goal); put("maxRunMs", skill.maxRunMs)
            } }))
            put("decisionMs", p.decisionMs); put("controlLeaseMs", p.controlLeaseMs); put("observationMs", p.observationMs)
            put("virtualScreenReplay", ctx.phone.game!!.replayAllowed(p.id))
            // Retain the old response key without suggesting that main-screen input is still supported.
            put("mainScreenReplay", false)
            put("replayDisplay", "assistant")
            put("recordings", JsonArray(ctx.phone.game!!.recordings(p.id).map { r -> buildJsonObject {
                put("id", r.id); put("name", r.name); put("startingState", r.startingState)
                put("durationMs", r.durationMs); put("width", r.width); put("height", r.height); put("rotation", r.rotation)
                r.layout?.let { put("layout", Json.encodeToJsonElement(GameReplayLayout.serializer(), it)) }
            } }))
            putJsonObject("skills") { p.skills().forEach { (k, v) -> put(k, v) } }
        } }))
    }, followUpTools = listOf(Verb.GameRun, Verb.GameReplay, Verb.GameTestList))
}

internal object PhoneGameReplay : PhoneTool {
    override val verb = Verb.GameReplay
    override val risk = Risk.Write
    override val label = "回放游戏录制"
    override val offScreen = true // Can prepare the task's virtual display without requiring an observed frame.
    override val showsScreenAfter = false
    override val logged = true
    override val sandboxCallable = false
    override val def = ToolDef("phone_game_replay", Prompts.tool("phone_game_replay"), mapOf(
        "profile" to str("Exact project ID from phone_game_profiles."),
        "recording" to str("Exact saved recording ID from that project. Never invent IDs or generate replacement gestures."),
        "repeats" to int("Explicit user-requested repetitions, default 1; total recorded action time must not exceed 120 seconds.", 1, 10),
    ), listOf("profile", "recording"))
    override fun available(ctx: ToolContext) = gameAvailable(ctx)
    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        if (!available(ctx)) return ToolExecution(buildJsonObject { put("ok", false); put("status", "unavailable") })
        val profile = a.str("profile", max = 80)!!
        val id = a.str("recording", max = 80)!!
        val repeats = a.int("repeats", 1, 10) ?: 1
        val port = ctx.phone.game!!
        val recording = port.recordings(profile).find { it.id == id }
        val result = when {
            !port.replayAllowed(profile) -> GameInputResult("replay_disabled")
            recording == null -> GameInputResult("recording_unavailable")
            recording.durationMs * repeats > GAME_RECORDING_MAX_MS -> GameInputResult("replay_duration_limit")
            else -> port.replay(profile, id, repeats)
        }
        return ToolExecution(buildJsonObject {
            put("ok", result.status == "replay_complete" && result.released)
            put("status", result.status); put("eventsSent", result.eventsSent); put("released", result.released)
            put("maxLateMs", result.maxLateMs)
            result.replay?.let { put("report", Json.encodeToJsonElement(GameReplayReport.serializer(), it)) }
            put("replayDisplay", "assistant")
            put("gameplayVerified", false)
        })
    }
}

internal object PhoneGameRun : PhoneTool {
    override val verb = Verb.GameRun
    override val risk = Risk.Write
    override val label = "游戏连续动作"
    override val sandboxCallable = false
    override val showsScreenAfter = true
    override val logged = true
    override val def = ToolDef("phone_game_run", Prompts.tool("phone_game_run"), mapOf(
        "profile" to str("ID returned by phone_game_profiles. Launch that exact app before using this tool."),
        "mode" to str("skill, move, adaptive short skills, realtime continuous local skills (when localRealtime) or Jev control, or probe without touches.", listOf("skill", "move", "adaptive", "realtime", "probe")),
        "skill" to str("A configured skill key. Required only for skill mode."),
        "direction" to str("Required only for move mode; joystick direction.", GameDirection.entries.map { it.name }),
        "durationMs" to int("Move duration in milliseconds, default 1200; one uninterrupted joystick hold.", 200, 5000),
        "jumpAtMs" to int("Optional jump DOWN offset within a move, before its end minus button hold.", 0, 4960),
        "attackAtMs" to int("Optional attack DOWN offset within a move, before its end minus button hold.", 0, 4960),
        "goal" to str("Required for adaptive/realtime/probe; max 2000 characters. For localRealtime use the exact saved goal returned in localSkills."),
        "steps" to int("Adaptive skill or cloud/probe request limit, default 5. Local updates use budgetMs and saved skill limits instead.", 1, 20),
        "repeats" to int("Explicit skill/move repetitions, default 1. Other modes require 1.", 1, 10),
        "budgetMs" to int("Whole call deadline including observations and decisions, default 15000.", 1000, 60000),
    ), listOf("profile", "mode"))
    override fun available(ctx: ToolContext) = gameAvailable(ctx)
    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        if (!available(ctx)) return ToolExecution(buildJsonObject { put("ok", false); put("status", "unavailable") })
        val request = GameRequest(a.str("profile", max = 80)!!, a.str("mode")!!, a.str("skill", max = 80),
            a.str("direction")?.let { raw -> GameDirection.entries.find { it.name == raw } ?: throw ArgError("direction", "unknown") },
            a.int("durationMs", 200, 5000) ?: 1200, a.int("jumpAtMs", 0, 4960), a.int("attackAtMs", 0, 4960),
            a.str("goal", max = 2000), a.int("steps", 1, 20) ?: 5, a.int("repeats", 1, 10) ?: 1,
            a.int("budgetMs", 1000, 60000) ?: 15000)
        try { request.validate() } catch (e: IllegalArgumentException) { throw ArgError("game", e.message ?: "invalid request") }
        return ToolExecution(ctx.phone.game!!.run(request).json())
    }
}

internal object PhoneGameStop : PhoneTool {
    override val verb = Verb.GameStop
    override val risk = Risk.Write
    override val offScreen = true // Releasing touches must also work while the task gate is paused.
    override val label = "停止游戏控制"
    override val sandboxCallable = false
    override val def = ToolDef("phone_game_stop", Prompts.tool("phone_game_stop"))
    override fun available(ctx: ToolContext) = gameAvailable(ctx)
    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        ctx.phone.game?.stop()
        return ToolExecution(buildJsonObject { put("ok", true); put("status", "stop_requested") })
    }
}

internal fun gameAvailable(ctx: ToolContext): Boolean {
    val run = ctx.config.runSpec ?: return false
    return ctx[PhoneCapability.KEY]?.game?.enabled() == true && !run.readOnly && run.parent == null &&
        run.provenance.origin == com.wangzan101.mika.core.run.RunOrigin.Ui
}
