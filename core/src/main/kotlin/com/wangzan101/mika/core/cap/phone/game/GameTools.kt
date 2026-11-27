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
    override val def = ToolDef("phone_game_profiles", Prompts.tool("phone_game_profiles"))
    override fun available(ctx: ToolContext) = gameAvailable(ctx)
    override suspend fun execute(a: Args, ctx: ToolContext) = ToolExecution(buildJsonObject {
        put("ok", true)
        put("profiles", JsonArray(ctx.phone.game!!.profiles().map { p -> buildJsonObject {
            put("id", p.id); put("name", p.name); put("app", p.packageName); put("landscape", p.landscape)
            put("jev", p.useJev); put("skillMs", p.skillMs)
            putJsonObject("skills") { p.skills().forEach { (k, v) -> put(k, v) } }
        } }))
    }, followUpTools = listOf(Verb.GameRun))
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
        "mode" to str("skill, explicit move, or bounded Jev adaptive selection.", listOf("skill", "move", "adaptive")),
        "skill" to str("A configured skill key. Required only for skill mode."),
        "direction" to str("Required only for move mode; joystick direction.", GameDirection.entries.map { it.name }),
        "durationMs" to int("Move duration in milliseconds, default 1200; one uninterrupted joystick hold.", 200, 5000),
        "jumpAtMs" to int("Optional jump DOWN offset within a move, before its end minus button hold.", 0, 4960),
        "attackAtMs" to int("Optional attack DOWN offset within a move, before its end minus button hold.", 0, 4960),
        "goal" to str("Required only for adaptive mode; user's gameplay goal, at most 2000 characters."),
        "steps" to int("Adaptive skill limit, default 5.", 1, 20),
        "repeats" to int("Explicit skill/move repetitions, default 1. Adaptive requires 1.", 1, 10),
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

private fun gameAvailable(ctx: ToolContext): Boolean {
    val run = ctx.config.runSpec ?: return false
    return ctx[PhoneCapability.KEY]?.game?.enabled() == true && !run.readOnly && run.parent == null &&
        run.provenance.origin == com.wangzan101.mika.core.run.RunOrigin.Ui
}
