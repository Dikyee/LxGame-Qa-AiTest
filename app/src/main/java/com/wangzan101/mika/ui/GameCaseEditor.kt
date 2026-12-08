package com.wangzan101.mika.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.cap.phone.game.*
import com.wangzan101.mika.settings.GameTestStore
import com.wangzan101.mika.ui.components.*
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Composable
internal fun GameCaseEditor(case: GameTestCase, profile: GameProfile, recordings: List<GameRecording>, store: GameTestStore, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val json = remember { Json { prettyPrint = true; encodeDefaults = true } }
    var text by remember(case.id) { mutableStateOf(json.encodeToString(case)) }
    val parsed = remember(text) { runCatching { Json.decodeFromString<GameTestCase>(text) }.getOrNull() }
    var key by remember { mutableStateOf("") }; var default by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(GameParameterType.Text) }
    var choices by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }; var saving by remember { mutableStateOf(false) }
    fun update(transform: (GameTestCase) -> GameTestCase) {
        try { text = json.encodeToString(transform(parsed ?: error("invalid_json"))); notice = null }
        catch (e: Exception) { notice = e.message }
    }
    PageScaffold(stringResource(R.string.game_flow_edit), { if (!saving) onBack() }) {
        FooterNote(stringResource(R.string.game_flow_editor_help))
        GroupLabel(stringResource(R.string.game_flow_parameters))
        GroupCard {
            InputRow(stringResource(R.string.game_flow_parameter_key), key, { key = it }, "minimumScore", first = true)
            InputRow(stringResource(R.string.game_flow_parameter_default), default, { default = it }, "100")
            RowActions { GameParameterType.entries.forEach { t -> SelectChip(t.name, type == t, { type = t }) } }
            if (type == GameParameterType.Choice) InputRow(stringResource(R.string.game_flow_choices), choices, { choices = it }, "easy|normal|hard")
        }
        TextButton({ update { c ->
            require(key.matches(Regex("[A-Za-z][A-Za-z0-9_]{0,39}"))) { "variable" }
            val spec = GameParameterSpec(type, choices = if (type == GameParameterType.Choice) choices.split('|') else emptyList())
            spec.validate(); require(spec.accepts(default)) { "parameter_value" }
            c.copy(variables = c.variables + (key to default), parameters = c.parameters + (key to spec)).also { it.validate() }
        } }, enabled = parsed != null) { Text(stringResource(R.string.game_flow_add_parameter)) }
        parsed?.variables?.forEach { (name, value) -> FooterNote("$name = $value · ${parsed.parameters[name]?.type ?: GameParameterType.Text}") }
        FooterNote(stringResource(R.string.game_flow_placeholder_help))
        GroupLabel(stringResource(R.string.game_flow_takeover))
        FooterNote(stringResource(R.string.game_flow_takeover_help))
        parsed?.steps?.filter { it.action in setOf(GameTestAction.Tap, GameTestAction.Replay, GameTestAction.Skill) }?.forEach { step ->
            fun change(value: GameTakeover?) = update { c -> c.copy(steps = c.steps.map { if (it.id == step.id) it.copy(takeover = value) else it }) }
            GroupCard {
                ListRow(MikaIcons.Phone, step.description, first = true) { MikaSwitch(step.takeover != null, {
                    change(if (it) GameTakeover(step.description, emptyList()) else null)
                }) }
                step.takeover?.let { recovery ->
                    InputRow(stringResource(R.string.game_flow_takeover_goal), recovery.goal, { change(recovery.copy(goal = it)) }, step.description)
                    recordings.filter { it.packageName == profile.packageName }.forEach { r ->
                        TextButton({ change(recovery.copy(candidates = if (r.id in recovery.candidates) recovery.candidates - r.id else recovery.candidates + r.id)) }) {
                            Text((if (r.id in recovery.candidates) "✓ " else "") + r.name)
                        }
                    }
                }
            }
        }
        GroupLabel(stringResource(R.string.game_flow_plan_json))
        BasicTextField(text, { if (it.length <= 120000) text = it }, Modifier.fillMaxWidth().heightIn(min = 240.dp).padding(12.dp),
            textStyle = MikaType.Caption.copy(color = MikaTheme.colors.ink), cursorBrush = SolidColor(MikaTheme.colors.accent))
        notice?.let { FooterNote(it, color = MikaTheme.colors.bad) }
        MikaButton(stringResource(if (saving) R.string.game_saving else R.string.game_save), {
            if (!saving) scope.launch {
                saving = true
                try {
                    val next = parsed ?: error("invalid_json")
                    require(next.id == case.id && next.profileId == case.profileId) { "case_identity" }
                    next.bind(emptyMap()).references(profile, recordings)
                    withContext(Dispatchers.IO) {
                        require(store.state.value.cases.find { it.id == case.id } == case) { "case_changed" }
                        store.saveCase(next)
                    }
                    onBack()
                } catch (e: CancellationException) { throw e } catch (e: Exception) { notice = e.message ?: e.javaClass.simpleName }
                finally { saving = false }
            }
        }, enabled = !saving && parsed != null)
    }
}
