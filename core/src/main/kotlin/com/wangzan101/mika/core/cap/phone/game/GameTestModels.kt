package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.security.MessageDigest

@Serializable enum class PocoTransport { UnityTcp, CocosWebSocket }
@Serializable data class PocoConfig(
    val enabled: Boolean = false, val transport: PocoTransport = PocoTransport.UnityTcp,
    val port: Int = 5001, val timeoutMs: Int = 2000, val identityNode: String = "LxGameQAIdentity",
) {
    fun validate() {
        require(port in 1024..65535 && timeoutMs in 250..5000) { "poco_endpoint" }
        require(identityNode.isNotBlank() && identityNode.length <= 120) { "poco_identity" }
    }
}

@Serializable data class GameNode(val path: String, val name: String, val attrs: JsonObject)
@Serializable data class GameSelector(val name: String = "", val path: String = "", val text: String = "") {
    fun validate() { require(listOf(name, path, text).any { it.isNotBlank() } && name.length <= 120 && path.length <= 1000 && text.length <= 200) { "selector" } }
    fun matches(n: GameNode) = (name.isEmpty() || name == n.name) && (path.isEmpty() || path == n.path) &&
        (text.isEmpty() || (n.attrs["text"] as? JsonPrimitive)?.content == text)
}
@Serializable data class PocoSnapshot(val status: String, val atMs: Long, val nodes: List<GameNode> = emptyList(),
                                     val complete: Boolean = false, val bound: Boolean = false)
@Serializable data class GameTestObservation(
    val id: String, val profileId: String, val packageName: String, val displayId: Int, val taskId: Int,
    val atMs: Long, val frameAtMs: Long? = null, val frameStatus: String = "frame_unavailable",
    val evidence: String? = null, val poco: PocoSnapshot? = null, val stateFile: String? = null,
)
/** Context-sized public sample; the full internal tree is retained for assertions and evidence. */
fun GameTestObservation.summary(limit: Int = 32, query: String = ""): JsonObject {
    require(limit in 1..32)
    val nodes = poco?.nodes.orEmpty()
    val keywords = query.lowercase().split(Regex("[^\\p{L}\\p{N}_]+" )).filter { it.length >= 2 }
    val selected = nodes.sortedByDescending { n -> keywords.count { n.name.contains(it, true) ||
        (n.attrs["text"] as? JsonPrimitive)?.content?.contains(it, true) == true } }.take(limit).map { n ->
        val attrs = n.attrs.entries.sortedBy { if (it.key in setOf("text", "pos", "size", "visible", "clickable", "anchorPoint")) 0 else 1 }
            .take(16).associate { (k, v) -> k.take(80) to when (v) {
                is JsonPrimitive -> if (v.isString) JsonPrimitive(v.content.take(300)) else v
                is JsonArray -> JsonArray(v.take(8).map { JsonPrimitive(it.toString().take(80)) })
                else -> JsonPrimitive(v.toString().take(300))
            } }
        n.copy(attrs = JsonObject(attrs))
    }
    val reduced = copy(poco = poco?.copy(nodes = selected, complete = false))
    return buildJsonObject {
        put("observation", Json { encodeDefaults = true }.encodeToJsonElement(GameTestObservation.serializer(), reduced))
        put("totalNodes", nodes.size); put("sampled", true); put("sourceComplete", poco?.complete == true)
        put("note", "Node and attribute sample only. Do not infer absence or perform assertions from it. Saved test assertions query the full fresh tree.")
    }
}
fun GameTestObservation.decisionState(goal: String, image: JsonObject? = null): JsonElement {
    val metadata = JsonPrimitive(buildJsonObject { put("goal", goal); put("state", summary(24, goal)) }.toString())
    // Text-only System One gateways require string state, not an array containing one string.
    return if (image == null) metadata else JsonArray(listOf(metadata, image))
}

@Serializable enum class GameCheckKind { Exists, Absent, Equals, Contains, GreaterOrEqual, LessOrEqual, Visual }
@Serializable data class GameCheck(
    val id: String, val kind: GameCheckKind, val selector: GameSelector? = null,
    val attribute: String = "text", val expected: String = "", val description: String = "",
    val timeoutMs: Int = 3000, val maxAgeMs: Int = 1500,
) {
    fun validate() {
        testId(id); require(timeoutMs in 0..15000 && maxAgeMs in 250..5000) { "check_timing" }
        require(attribute.matches(Regex("[A-Za-z_][A-Za-z0-9_.-]{0,79}")) && expected.length <= 2000 && description.length <= 2000) { "check_value" }
        if (kind == GameCheckKind.Visual) require(description.isNotBlank() && selector == null) { "visual_check" }
        else require(selector != null).also { selector!!.validate() }
    }
}
@Serializable enum class GameTestAction { Replay, Skill, Tap, Wait, Adaptive }
@Serializable data class GameTestStep(
    val id: String, val description: String, val action: GameTestAction,
    val recording: String? = null, val skill: String? = null, val selector: GameSelector? = null,
    val goal: String? = null, val candidates: List<String> = emptyList(),
    val before: List<GameCheck> = emptyList(), val after: List<GameCheck> = emptyList(),
    val fallback: String? = null,
    val takeover: GameTakeover? = null,
) {
    fun validate() {
        testId(id); require(description.isNotBlank() && description.length <= 500 && before.size <= 8 && after.size <= 8) { "step" }
        (before + after).forEach(GameCheck::validate)
        require((before + after).map { it.id }.distinct().size == before.size + after.size) { "duplicate_check" }
        require(candidates.size <= 8 && candidates.distinct().size == candidates.size) { "candidates" }
        when (action) {
            GameTestAction.Replay -> require(recording != null && skill == null && selector == null && goal == null && candidates.isEmpty()) { "replay_step" }
            GameTestAction.Skill -> require(skill != null && recording == null && selector == null && goal == null && candidates.isEmpty()) { "skill_step" }
            GameTestAction.Tap -> require(selector != null && recording == null && skill == null && goal == null && candidates.isEmpty()).also { selector!!.validate() }
            GameTestAction.Wait -> require(after.isNotEmpty() && recording == null && skill == null && selector == null && goal == null && candidates.isEmpty()) { "wait_step" }
            GameTestAction.Adaptive -> require(!goal.isNullOrBlank() && goal.length <= 2000 && candidates.isNotEmpty() && recording == null && skill == null && selector == null) { "adaptive_step" }
        }
        recording?.let(::testId); fallback?.let(::testId); candidates.forEach(::testId)
        skill?.let { require(it.matches(Regex("[a-z_]{1,40}"))) { "skill" } }
        require(fallback == null || action == GameTestAction.Replay) { "fallback_action" }
        takeover?.validate()
        require(takeover == null || action in setOf(GameTestAction.Tap, GameTestAction.Replay, GameTestAction.Skill)) { "takeover_action" }
    }
}
@Serializable data class GameTestCase(
    val id: String, val profileId: String, val name: String, val revision: Long = 1,
    val variables: Map<String, String> = emptyMap(), val steps: List<GameTestStep>,
    val start: List<GameCheck>, val reset: List<GameTestStep> = emptyList(),
    val assertions: List<GameCheck>, val failureChecks: List<GameCheck> = emptyList(),
    val budgetMs: Int = 60000, val resetEachRound: Boolean = true, val retryObservation: Int = 1,
    val parameters: Map<String, GameParameterSpec> = emptyMap(),
) {
    fun validate() {
        testId(id); testId(profileId)
        require(name.isNotBlank() && name.length <= 120 && revision > 0 && budgetMs in 1000..600000) { "test_case" }
        require(steps.size in 1..40 && reset.size <= 12 && start.size in 1..8 && assertions.size in 1..16 && failureChecks.size <= 8) { "test_checks" }
        require(retryObservation in 0..2 && variables.size <= 16) { "test_retry" }
        variables.forEach { (k, v) -> require(k.matches(Regex("[A-Za-z][A-Za-z0-9_]{0,39}")) && v.length <= 200) { "variable" } }
        require(parameters.keys.all { it in variables }) { "unknown_parameter" }
        parameters.forEach { (key, spec) -> spec.validate(); require(spec.accepts(variables.getValue(key))) { "parameter_value:$key" } }
        (steps + reset).forEach(GameTestStep::validate)
        require((steps + reset).map { it.id }.distinct().size == steps.size + reset.size) { "duplicate_step" }
        (start + assertions + failureChecks).forEach(GameCheck::validate)
        val all = start + assertions + failureChecks + (steps + reset).flatMap { it.before + it.after }
        require(all.map { it.id }.distinct().size == all.size) { "duplicate_check" }
    }
    fun bind(overrides: Map<String, String>): GameTestCase {
        require(overrides.keys.all { it in variables } && overrides.values.all { it.length <= 200 }) { "unknown_variable" }
        val values = variables + overrides
        parameters.forEach { (key, spec) -> require(spec.accepts(values.getValue(key))) { "parameter_value:$key" } }
        fun text(s: String) = PLACEHOLDER.replace(s) { m -> values[m.groupValues[1]] ?: error("missing_variable") }
        fun selector(s: GameSelector?) = s?.copy(name = text(s.name), path = text(s.path), text = text(s.text))
        fun check(c: GameCheck) = c.copy(selector = selector(c.selector), expected = text(c.expected), description = text(c.description)).also {
            if (it.kind in setOf(GameCheckKind.GreaterOrEqual, GameCheckKind.LessOrEqual)) require(it.expected.toDoubleOrNull()?.isFinite() == true) { "numeric_expectation_invalid" }
        }
        fun step(s: GameTestStep) = s.copy(description = text(s.description), selector = selector(s.selector), goal = s.goal?.let(::text), before = s.before.map(::check), after = s.after.map(::check), takeover = s.takeover?.copy(goal = text(s.takeover.goal)))
        return copy(variables = values, steps = steps.map(::step), reset = reset.map(::step), start = start.map(::check), assertions = assertions.map(::check), failureChecks = failureChecks.map(::check)).also(GameTestCase::validate)
    }
    fun references(profile: GameProfile, recordings: List<GameRecording>) {
        require(profile.id == profileId) { "test_profile" }
        (steps + reset).forEach { s ->
            s.skill?.let { require(it in profile.skills()) { "unknown_skill" } }
            listOfNotNull(s.recording, s.fallback).plus(s.candidates).plus(s.takeover?.candidates.orEmpty()).forEach { id ->
                require(recordings.any { it.id == id && it.profileId == profileId && it.packageName == profile.packageName }) { "recording_unavailable" }
            }
        }
    }
    companion object { private val PLACEHOLDER = Regex("\\$\\{([A-Za-z][A-Za-z0-9_]*)\\}") }
}

@Serializable data class GameProjectKnowledge(val profileId: String, val revision: Long = 1,
    val aliases: Map<String, GameSelector> = emptyMap(), val notes: List<String> = emptyList()) {
    fun validate() {
        testId(profileId); require(revision > 0 && aliases.size <= 32 && notes.size <= 32) { "knowledge" }
        aliases.forEach { (k, v) -> require(k.isNotBlank() && k.length <= 80); v.validate() }
        require(notes.all { it.isNotBlank() && it.length <= 500 }) { "knowledge_note" }
    }
    fun relevant(query: String) = notes.filter { query.isBlank() || it.contains(query, true) }.take(8)
}
@Serializable enum class GameTestOutcome { Passed, Failed, Unverified, Error, Cancelled }
@Serializable data class GameCheckResult(val id: String, val outcome: GameTestOutcome, val reason: String,
    val observationId: String? = null, val evidence: String? = null, val actual: String? = null, val source: String = "poco", val modelCalls: Int = 0,
    val stateEvidence: JsonObject? = null)
@Serializable data class GameTestProgress(val runId: String, val caseId: String, val profileId: String,
    val startedAtMs: Long, val round: Int, val step: String, val phase: String, val status: String,
    val elapsedMs: Long, val configHash: String, val active: Boolean = true) {
    fun validate() { testId(runId); testId(caseId); testId(profileId); require(round in 1..10 && elapsedMs >= 0 &&
        listOf(step, phase, status).all { it.length <= 2000 } && configHash.matches(Regex("[a-f0-9]{64}"))) { "progress" } }
}
@Serializable data class GameTestEvent(val round: Int, val step: String, val phase: String, val atMs: Long,
    val status: String, val checks: List<GameCheckResult> = emptyList(), val eventsSent: Int = 0,
    val modelCalls: Int = 0, val latencyMs: Long = 0, val recovered: Boolean = false)
@Serializable data class GameTestRound(val number: Int, val outcome: GameTestOutcome, val reason: String)
@Serializable data class GameTestReport(val id: String, val caseId: String, val profileId: String,
    val startedAtMs: Long, val elapsedMs: Long, val outcome: GameTestOutcome, val reason: String,
    val requestedRounds: Int, val rounds: List<GameTestRound>, val events: List<GameTestEvent>,
    val configHash: String, val snapshot: JsonObject, val labelledOutcome: GameTestOutcome? = null,
    val modelCalls: Int = 0, val eventsSent: Int = 0) {
    fun validate() { testId(id); testId(caseId); testId(profileId); require(requestedRounds in 1..10 && rounds.size <= requestedRounds &&
        rounds.map { it.number }.distinct().size == rounds.size && rounds.all { it.number in 1..requestedRounds } &&
        events.size <= 2500 && elapsedMs >= 0 && modelCalls >= 0 && eventsSent >= 0 && snapshot.toString().length <= 300000 &&
        configHash.matches(Regex("[a-f0-9]{64}")) && labelledOutcome in setOf(null, GameTestOutcome.Passed, GameTestOutcome.Failed)) { "test_report" } }
}

object GameCheckEvaluator {
    fun evaluate(check: GameCheck, observation: GameTestObservation, now: Long): GameCheckResult {
        val p = observation.poco
        val matches = p?.nodes?.filter { check.selector?.matches(it) == true }.orEmpty()
        val evidence = p?.let { buildJsonObject {
            put("package", observation.packageName); put("displayId", observation.displayId); put("taskId", observation.taskId)
            put("capturedAtMs", it.atMs); put("bound", it.bound); put("complete", it.complete); put("status", it.status)
            observation.stateFile?.let { file -> put("stateFile", file) }
            put("nodeCount", it.nodes.size); put("matchedCount", matches.size)
            put("treeHash", testHash(Json.encodeToJsonElement(PocoSnapshot.serializer(), it).toString()))
            check.selector?.let { s -> put("selector", Json.encodeToJsonElement(GameSelector.serializer(), s)) }
            put("matchedNodes", JsonArray(matches.take(4).map { n -> buildJsonObject { put("path", n.path); put("name", n.name); put("attrs", n.attrs) } }))
        } }
        fun result(o: GameTestOutcome, reason: String, actual: String? = null) = GameCheckResult(check.id, o, reason, observation.id, observation.evidence, actual, stateEvidence = evidence)
        if (p == null) return result(GameTestOutcome.Unverified, "poco_unavailable")
        if (!p.complete || !p.bound || p.status != "available") return result(GameTestOutcome.Unverified, p.status)
        if (now - p.atMs !in 0..check.maxAgeMs.toLong()) return result(GameTestOutcome.Unverified, "stale_state")
        val nodes = matches
        if (check.kind == GameCheckKind.Exists) return result(if (nodes.isNotEmpty()) GameTestOutcome.Passed else GameTestOutcome.Failed, if (nodes.isEmpty()) "node_missing" else "node_present")
        if (check.kind == GameCheckKind.Absent) return result(if (nodes.isEmpty()) GameTestOutcome.Passed else GameTestOutcome.Failed, if (nodes.isEmpty()) "node_absent" else "node_present")
        if (nodes.size != 1) return result(if (nodes.isEmpty()) GameTestOutcome.Failed else GameTestOutcome.Unverified, if (nodes.isEmpty()) "node_missing" else "ambiguous_node")
        val value = nodes.single().attrs[check.attribute] as? JsonPrimitive ?: return result(GameTestOutcome.Unverified, "attribute_missing")
        if (value is JsonNull) return result(GameTestOutcome.Unverified, "attribute_missing")
        val actual = value.content
        val pass = when (check.kind) {
            GameCheckKind.Equals -> actual == check.expected
            GameCheckKind.Contains -> actual.contains(check.expected)
            GameCheckKind.GreaterOrEqual, GameCheckKind.LessOrEqual -> {
                val a = actual.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return result(GameTestOutcome.Unverified, "numeric_state_missing")
                val b = check.expected.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return result(GameTestOutcome.Error, "numeric_expectation_invalid")
                if (check.kind == GameCheckKind.GreaterOrEqual) a >= b else a <= b
            }
            else -> return result(GameTestOutcome.Error, "unsupported_check")
        }
        return result(if (pass) GameTestOutcome.Passed else GameTestOutcome.Failed, if (pass) "expectation_met" else "expectation_failed", actual.take(2000))
    }
}
fun testId(id: String) { require(id.matches(Regex("[A-Za-z0-9_-]{1,80}"))) { "id" } }
fun testHash(value: String): String = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
