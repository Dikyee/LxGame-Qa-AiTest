package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.cap.phone.PhoneTool
import com.wangzan101.mika.core.cap.phone.phone
import com.wangzan101.mika.core.prompt.Prompts
import com.wangzan101.mika.core.tool.*
import kotlinx.serialization.json.*

interface GameTestPort {
    fun catalog(): JsonObject
    fun read(caseId: String?, profileId: String?, query: String): JsonObject
    suspend fun save(case: GameTestCase?, knowledge: GameProjectKnowledge?): JsonObject
    suspend fun observe(profileId: String): GameTestObservation
    suspend fun run(caseId: String, rounds: Int, variables: Map<String, String>, variant: String,
                    options: GameTestRunOptions = GameTestRunOptions()): GameTestReport
    suspend fun report(id: String?, caseId: String?, label: GameTestOutcome?): JsonObject
}
private fun port(ctx: ToolContext) = ctx.phone.game?.testing()
private fun testAvailable(ctx: ToolContext) = gameAvailable(ctx) && port(ctx) != null

internal object PhoneGameTestList : PhoneTool {
    override val verb = Verb.GameTestList
    override val risk = Risk.Read
    override val offScreen = true
    override val sandboxCallable = false
    override val def = ToolDef("phone_game_test_list", Prompts.tool("phone_game_test_list"))
    override fun available(ctx: ToolContext) = testAvailable(ctx)
    override suspend fun execute(a: Args, ctx: ToolContext) = ToolExecution(port(ctx)!!.catalog(),
        followUpTools = listOf(Verb.GameTestRead, Verb.GameTestSave, Verb.GameTestRun, Verb.GameObserve))
}
internal object PhoneGameTestRead : PhoneTool {
    override val verb = Verb.GameTestRead
    override val risk = Risk.Read
    override val offScreen = true
    override val sandboxCallable = false
    override val def = ToolDef("phone_game_test_read", Prompts.tool("phone_game_test_read"), mapOf(
        "caseId" to str("Exact case ID from phone_game_test_list."),
        "profile" to str("Exact project ID for relevant knowledge."), "query" to str("Optional short keyword to filter project notes.")))
    override fun available(ctx: ToolContext) = testAvailable(ctx)
    override suspend fun execute(a: Args, ctx: ToolContext) = ToolExecution(port(ctx)!!.read(a.str("caseId", max = 80), a.str("profile", max = 80), a.str("query", max = 100) ?: ""))
}
internal object PhoneGameTestSave : PhoneTool {
    override val verb = Verb.GameTestSave
    override val risk = Risk.Write
    override val offScreen = true
    override val sandboxCallable = false
    override val logged = true
    override val def = ToolDef("phone_game_test_save", Prompts.tool("phone_game_test_save"), mapOf(
        "caseJson" to str("Serialized GameTestCase JSON, using the schema returned by phone_game_test_list."),
        "knowledgeJson" to str("Serialized project knowledge JSON. Exactly one JSON argument is required.")))
    override fun available(ctx: ToolContext) = testAvailable(ctx)
    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val c = a.str("caseJson", max = 120000); val k = a.str("knowledgeJson", max = 30000)
        if ((c == null) == (k == null)) throw ArgError("caseJson", "provide exactly one of caseJson and knowledgeJson")
        val case = c?.let { runCatching { Json.decodeFromString<GameTestCase>(it).also(GameTestCase::validate) }.getOrElse { e -> throw ArgError("caseJson", e.message?.take(300) ?: "invalid case") } }
        val knowledge = k?.let { runCatching { Json.decodeFromString<GameProjectKnowledge>(it).also(GameProjectKnowledge::validate) }.getOrElse { e -> throw ArgError("knowledgeJson", e.message?.take(300) ?: "invalid knowledge") } }
        return ToolExecution(port(ctx)!!.save(case, knowledge))
    }
}
internal object PhoneGameObserve : PhoneTool {
    override val verb = Verb.GameObserve
    override val risk = Risk.Read
    override val sandboxCallable = false
    override val def = ToolDef("phone_game_observe", Prompts.tool("phone_game_observe"), mapOf(
        "profile" to str("Exact project ID. Open its game on this task's virtual display first.")), listOf("profile"))
    override fun available(ctx: ToolContext) = testAvailable(ctx)
    override suspend fun execute(a: Args, ctx: ToolContext) = ToolExecution(port(ctx)!!.observe(a.str("profile", max = 80)!!).summary())
}
internal object PhoneGameTestRun : PhoneTool {
    override val verb = Verb.GameTestRun
    override val risk = Risk.Write
    override val offScreen = true
    override val sandboxCallable = false
    override val logged = true
    override val def = ToolDef("phone_game_test_run", Prompts.tool("phone_game_test_run"), mapOf(
        "caseId" to str("Exact saved case ID. Read the case first."),
        "rounds" to int("Explicit repetitions, default 1. More than one requires saved reset steps.", 1, 10),
        "variablesJson" to str("JSON string map of declared variable overrides; do not change assertions."),
        "variant" to str("Optional experiment label for this frozen configuration; default baseline."),
        "allowAi" to bool("Permit saved visual/Adaptive actions and explicitly configured takeovers. Set false for zero model requests inside execution."),
        "maxModelCalls" to int("Total assertion and Jev request cap, default 32. Zero requires allowAi=false; never infer unlimited permission.", 0, 100),
        "maxTakeovers" to int("Explicit saved candidate takeover cap per run, default 1.", 0, 3),
        "requireStable" to bool("Require a matching human-confirmed deterministic flow; requires allowAi=false.")), listOf("caseId"))
    override fun available(ctx: ToolContext) = testAvailable(ctx)
    override suspend fun execute(a: Args, ctx: ToolContext): ToolExecution {
        val variables = a.str("variablesJson", max = 4000)?.let {
            runCatching { Json.decodeFromString<Map<String, String>>(it) }.getOrElse { throw ArgError("variablesJson", "must be a string map") }
        }.orEmpty()
        val options = GameTestRunOptions(a.bool("allowAi", true), a.int("maxModelCalls", 0, 100) ?: 32,
            a.int("maxTakeovers", 0, 3) ?: 1, a.bool("requireStable", false))
        options.validate()
        val report = port(ctx)!!.run(a.str("caseId", max = 80)!!, a.int("rounds", 1, 10) ?: 1, variables, a.str("variant", max = 80) ?: "baseline", options)
        return ToolExecution(buildJsonObject {
            put("ok", report.outcome == GameTestOutcome.Passed); put("reportId", report.id)
            put("outcome", report.outcome.name); put("reason", report.reason)
            put("gameplayVerified", report.outcome in setOf(GameTestOutcome.Passed, GameTestOutcome.Failed))
            put("rounds", Json.encodeToJsonElement(report.rounds)); put("configHash", report.configHash)
        }, followUpTools = listOf(Verb.GameTestReport))
    }
}
internal object PhoneGameTestReport : PhoneTool {
    override val verb = Verb.GameTestReport
    override val risk = Risk.Read
    override val offScreen = true
    override val sandboxCallable = false
    override val def = ToolDef("phone_game_test_report", Prompts.tool("phone_game_test_report"), mapOf(
        "reportId" to str("Read a specific report and its evidence references."),
        "caseId" to str("Read comparison summaries for a saved case; do not claim causal improvement from small samples.")))
    override fun available(ctx: ToolContext) = testAvailable(ctx)
    override suspend fun execute(a: Args, ctx: ToolContext) = ToolExecution(port(ctx)!!.report(a.str("reportId", max = 80), a.str("caseId", max = 80), null))
}
