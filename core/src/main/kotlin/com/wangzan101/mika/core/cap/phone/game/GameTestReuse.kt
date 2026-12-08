package com.wangzan101.mika.core.cap.phone.game

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

@Serializable enum class GameParameterType { Text, Integer, Number, Choice }
@Serializable data class GameParameterSpec(val type: GameParameterType = GameParameterType.Text,
    val description: String = "", val choices: List<String> = emptyList(), val min: Double? = null, val max: Double? = null) {
    fun validate() {
        require(description.length <= 200 && choices.size <= 24 && choices.distinct().size == choices.size &&
            choices.all { it.isNotEmpty() && it.length <= 200 } && min?.isFinite() != false && max?.isFinite() != false &&
            (min == null || max == null || min <= max)) { "parameter_spec" }
        require((type == GameParameterType.Choice) == choices.isNotEmpty() &&
            (type in setOf(GameParameterType.Integer, GameParameterType.Number) || min == null && max == null)) { "parameter_spec" }
    }
    fun accepts(value: String): Boolean {
        if (value.length > 200) return false
        return when (type) {
            GameParameterType.Text -> true
            GameParameterType.Choice -> value in choices
            GameParameterType.Integer, GameParameterType.Number -> {
                if (type == GameParameterType.Integer && value.toLongOrNull() == null) return false
                val n = value.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return false
                (min == null || n >= min) && (max == null || n <= max)
            }
        }
    }
}

/** The user authorizes one selected complete recording before the original step sends any input. */
@Serializable data class GameTakeover(val goal: String, val candidates: List<String>) {
    fun validate() {
        require(goal.isNotBlank() && goal.length <= 2000 && candidates.size in 1..8 && candidates.distinct().size == candidates.size) { "takeover" }
        candidates.forEach(::testId)
    }
}

@Serializable data class GameTestRunOptions(val allowAi: Boolean = true, val maxModelCalls: Int = 32,
    val maxTakeovers: Int = 1, val requireStable: Boolean = false) {
    fun validate() {
        require(maxModelCalls in 0..100 && maxTakeovers in 0..3 && (!allowAi || maxModelCalls > 0)) { "model_budget" }
        require(!requireStable || !allowAi) { "stable_requires_deterministic" }
    }
}

/** Claimed immediately before each actual request, shared by assertions and Jev selection. */
class GameTestModelBudget(val options: GameTestRunOptions) : AbstractCoroutineContextElement(Key) {
    var used: Int = 0; private set
    @Synchronized fun claim(): Boolean {
        if (!options.allowAi || used >= options.maxModelCalls) return false
        used++; return true
    }
    @Synchronized fun available() = options.allowAi && used < options.maxModelCalls
    companion object Key : CoroutineContext.Key<GameTestModelBudget>
}
suspend fun claimGameTestModelCall(): Boolean = currentCoroutineContext()[GameTestModelBudget]?.claim() ?: true

fun GameTestCase.requiresAi(): Boolean = (start + assertions + failureChecks + (steps + reset).flatMap { it.before + it.after })
    .any { it.kind == GameCheckKind.Visual } || (steps + reset).any { it.action == GameTestAction.Adaptive }
private val templateJson = Json { encodeDefaults = true }
fun GameTestCase.templateHash(): String = testHash(templateJson.encodeToJsonElement(GameTestCase.serializer(), this).toString())

@Serializable data class GameTestPreset(val id: String, val caseId: String, val name: String,
    val variables: Map<String, String> = emptyMap(), val rounds: Int = 1,
    val options: GameTestRunOptions = GameTestRunOptions(allowAi = false, maxModelCalls = 0, maxTakeovers = 0)) {
    fun validate(case: GameTestCase) {
        testId(id); require(caseId == case.id && name.isNotBlank() && name.length <= 80) { "preset" }
        options.validate(); case.bind(variables)
        require(rounds in 1..10 && (rounds == 1 || case.resetEachRound && case.reset.isNotEmpty())) { "repeat_requires_reset" }
        require(options.allowAi || !case.requiresAi()) { "ai_required" }
    }
}

@Serializable data class GameStableContext(val caseId: String, val profileId: String, val templateHash: String,
    val gameVersion: Long, val device: String, val androidSdk: Int, val layoutHash: String,
    val recordingHash: String, val profileHash: String, val pocoHash: String, val variablesHash: String) {
    fun validate() {
        testId(caseId); testId(profileId)
        require(gameVersion > 0 && device.isNotBlank() && device.length <= 200 && androidSdk > 0 &&
            listOf(templateHash, layoutHash, recordingHash, profileHash, pocoHash, variablesHash).all { it.matches(Regex("[a-f0-9]{64}")) }) { "stable_context" }
    }
}
@Serializable data class GameFlowApproval(val context: GameStableContext, val reportId: String, val confirmedAtMs: Long) {
    fun validate() { context.validate(); testId(reportId); require(confirmedAtMs > 0) { "stable_confirmation" } }
}

/** Requires concrete frozen game/device/layout data; a report or AI label alone is insufficient. */
fun gameStableContext(snapshot: JsonObject): GameStableContext? = runCatching {
    val case = Json.decodeFromJsonElement<GameTestCase>(snapshot.getValue("case"))
    val target = snapshot.getValue("target").jsonObject
    require(target.getValue("displayId").jsonPrimitive.int > 0 && target.getValue("taskId").jsonPrimitive.int >= 0)
    require(target.getValue("width").jsonPrimitive.int > 0 && target.getValue("height").jsonPrimitive.int > 0)
    require(target.getValue("rotation").jsonPrimitive.int in 0..3)
    val layout = Json.decodeFromJsonElement<GameReplayLayout>(target.getValue("layout"))
    require(layout.densityDpi != null && layout.appBounds != null)
    layout.validate(target.getValue("width").jsonPrimitive.int, target.getValue("height").jsonPrimitive.int)
    val geometry = JsonObject(target.filterKeys { it !in setOf("displayId", "taskId") })
    GameStableContext(case.id, case.profileId, snapshot.getValue("templateHash").jsonPrimitive.content,
        snapshot.getValue("gameVersion").jsonPrimitive.long, snapshot.getValue("device").jsonPrimitive.content,
        snapshot.getValue("androidSdk").jsonPrimitive.int, testHash(geometry.toString()),
        testHash(snapshot.getValue("recordings").toString()), testHash(snapshot.getValue("profile").toString()),
        testHash(snapshot.getValue("poco").toString()), testHash(Json.encodeToJsonElement<Map<String, String>>(case.variables.toSortedMap()).toString())).also { it.validate() }
}.getOrNull()
