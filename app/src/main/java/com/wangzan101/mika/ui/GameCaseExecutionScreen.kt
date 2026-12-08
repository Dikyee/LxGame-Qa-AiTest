package com.wangzan101.mika.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.phone.game.GameRunControls
import com.wangzan101.mika.cap.phone.game.GameTestRuntime
import com.wangzan101.mika.core.cap.phone.game.*
import com.wangzan101.mika.settings.GameTestStore
import com.wangzan101.mika.ui.components.*
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import java.util.UUID

@Composable
internal fun GameCaseRunScreen(case: GameTestCase, profile: GameProfile, store: GameTestStore, onBack: () -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val saved by store.state.collectAsState()
    val state by GameTestRuntime.state.collectAsState()
    val running by GameRunControls.running.collectAsState()
    val paused by GameRunControls.paused.collectAsState()
    var values by remember(case.id, case.revision) { mutableStateOf(case.variables) }
    var rounds by rememberSaveable(case.id) { mutableStateOf("1") }
    var allowAi by rememberSaveable(case.id) { mutableStateOf(false) }
    var maxCalls by rememberSaveable(case.id) { mutableStateOf("8") }
    var takeovers by rememberSaveable(case.id) { mutableStateOf("1") }
    var stable by rememberSaveable(case.id) { mutableStateOf(false) }
    var presetName by rememberSaveable(case.id) { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val savedNotice = stringResource(R.string.game_test_saved)
    fun options() = GameTestRunOptions(allowAi, if (allowAi) maxCalls.toInt() else 0,
        if (allowAi) takeovers.toInt() else 0, stable)
    fun validate(): GameTestPreset = GameTestPreset("validate", case.id, "validate", values, rounds.toInt(), options()).also {
        it.validate(case)
        require(saved.cases.find { c -> c.id == case.id } == case) { "case_changed" }
    }
    PageScaffold(case.name, onBack) {
        FooterNote(stringResource(R.string.game_flow_run_help))
        FooterNote(stringResource(if (case.requiresAi()) R.string.game_flow_needs_ai else R.string.game_flow_deterministic))
        GroupLabel(stringResource(R.string.game_flow_parameters))
        if (values.isEmpty()) FooterNote(stringResource(R.string.game_flow_no_parameters))
        GroupCard {
            values.toSortedMap().forEach { (key, value) ->
                val spec = case.parameters[key]
                InputRow(key, value, { values = values + (key to it) }, case.variables[key].orEmpty(),
                    keyboard = if (spec?.type in setOf(GameParameterType.Integer, GameParameterType.Number)) KeyboardType.Decimal else KeyboardType.Text)
                spec?.description?.takeIf { it.isNotBlank() }?.let { FooterNote(it) }
                if (spec?.type == GameParameterType.Choice) RowActions {
                    spec.choices.forEach { choice -> SelectChip(choice, value == choice, { values = values + (key to choice) }) }
                }
            }
            InputRow(stringResource(R.string.game_flow_rounds), rounds, { rounds = it }, "1…10", keyboard = KeyboardType.Number)
            ListRow(MikaIcons.Phone, stringResource(R.string.game_flow_allow_ai)) { MikaSwitch(allowAi, { allowAi = it; if (it) stable = false }) }
            if (allowAi) {
                InputRow(stringResource(R.string.game_flow_model_limit), maxCalls, { maxCalls = it }, "1…100", keyboard = KeyboardType.Number)
                InputRow(stringResource(R.string.game_flow_takeover_limit), takeovers, { takeovers = it }, "0…3", keyboard = KeyboardType.Number)
                FooterNote(stringResource(R.string.game_flow_ai_help))
            } else {
                ListRow(MikaIcons.Phone, stringResource(R.string.game_flow_require_stable)) { MikaSwitch(stable, { stable = it }) }
                FooterNote(stringResource(R.string.game_flow_stable_help))
            }
        }
        GroupLabel(stringResource(R.string.game_flow_presets))
        saved.presets.filter { it.caseId == case.id }.forEach { preset ->
            RowActions {
                MikaButton(preset.name, {
                    values = case.variables + preset.variables; rounds = preset.rounds.toString(); allowAi = preset.options.allowAi
                    maxCalls = preset.options.maxModelCalls.coerceAtLeast(1).toString(); takeovers = preset.options.maxTakeovers.toString()
                    stable = preset.options.requireStable
                }, size = ButtonSize.Small, kind = ButtonKind.Tonal)
                MikaButton(stringResource(R.string.game_delete), {
                    scope.launch { try { withContext(Dispatchers.IO) { store.removePreset(preset.id) } }
                    catch (e: CancellationException) { throw e } catch (e: Exception) { notice = e.message } }
                }, size = ButtonSize.Small, kind = ButtonKind.Text)
            }
        }
        GroupCard { InputRow(stringResource(R.string.game_flow_preset_name), presetName, { presetName = it }, stringResource(R.string.game_flow_preset_name), first = true) }
        TextButton({
            if (!saving) scope.launch {
                saving = true
                try {
                    val validated = validate()
                    val existing = saved.presets.find { it.caseId == case.id && it.name == presetName }
                    withContext(Dispatchers.IO) { store.savePreset(validated.copy(id = existing?.id ?: UUID.randomUUID().toString(), name = presetName)) }
                    notice = savedNotice
                } catch (e: CancellationException) { throw e } catch (e: Exception) { notice = e.message ?: e.javaClass.simpleName }
                finally { saving = false }
            }
        }, enabled = !saving && presetName.isNotBlank()) { Text(stringResource(R.string.game_flow_save_preset)) }
        MikaButton(stringResource(R.string.game_flow_prepare), {
            try {
                val validated = validate()
                val result = GameTestRuntime.prepare(context, case.id, validated.rounds, validated.variables, validated.options)
                notice = if (result == "preparing") null else context.getString(gameMacroStatusResource(result))
            } catch (e: Exception) { notice = e.message ?: e.javaClass.simpleName }
        }, enabled = !paused && running == 0 && state.status !in setOf("preparing", "ready", "running", "review") && !saving && (!case.requiresAi() || allowAi))
        if (paused) FooterNote(stringResource(R.string.game_flow_paused), color = MikaTheme.colors.bad)
        if (case.requiresAi() && !allowAi) FooterNote(stringResource(R.string.game_flow_ai_required), color = MikaTheme.colors.warn)
        GameDirectTestPanel(profile.id, store)
        notice?.let { FooterNote(it, color = if (it == savedNotice) MikaTheme.colors.ink else MikaTheme.colors.bad) }
    }
}

@Composable
internal fun GameDirectTestPanel(profileId: String, store: GameTestStore, onReport: ((GameTestReport) -> Unit)? = null) {
    val state by GameTestRuntime.state.collectAsState()
    val frame by GameTestRuntime.preview.collectAsState()
    val saved by store.state.collectAsState()
    if (state.profileId != profileId || state.status == "idle") return
    FooterNote(stringResource(when (state.status) {
        "preparing" -> R.string.game_flow_preparing; "ready" -> R.string.game_flow_ready
        "running" -> R.string.game_flow_running; "review" -> R.string.game_flow_review
        "closed" -> R.string.game_flow_closed; "cancelled" -> R.string.game_test_cancelled
        else -> R.string.game_test_error
    }))
    if (state.status in setOf("ready", "running", "review")) {
        FooterNote("Display ${state.displayId} · Task ${state.taskId}")
        GameTouchPreview(frame, state.displayId, state.status == "ready" && !state.preparingInput, GameTestRuntime::prepareGesture)
    }
    if (state.status == "ready") MikaButton(stringResource(R.string.game_flow_start), GameTestRuntime::start, enabled = !state.preparingInput)
    if (state.status in setOf("preparing", "ready", "running", "review")) TextButton(GameTestRuntime::stop) { Text(stringResource(R.string.game_stop)) }
    val report = saved.history.find { it.id == state.reportId }
    if (report != null) {
        FooterNote("${report.outcome}: ${report.reason}")
        FooterNote(stringResource(R.string.game_test_report_metrics, report.elapsedMs, report.eventsSent, report.modelCalls))
        if (onReport != null) TextButton({ onReport(report) }) { Text(stringResource(R.string.game_test_report_details)) }
    }
    if (state.status == "review") TextButton(GameTestRuntime::closeReview) { Text(stringResource(R.string.game_flow_close_review)) }
    state.error?.let { FooterNote(it, color = MikaTheme.colors.bad) }
}
