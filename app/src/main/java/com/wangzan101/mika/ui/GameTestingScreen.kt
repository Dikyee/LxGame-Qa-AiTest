package com.wangzan101.mika.ui

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import com.wangzan101.mika.R
import com.wangzan101.mika.core.cap.phone.game.*
import com.wangzan101.mika.settings.GameRecordingStore
import com.wangzan101.mika.settings.GameTestStore
import com.wangzan101.mika.settings.readTestArchive
import com.wangzan101.mika.ui.components.*
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Composable
internal fun GameTestingScreen(profile: GameProfile, onBack: () -> Unit) {
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    val store = remember { GameTestStore.get(context) }; val saved by store.state.collectAsState()
    val recordings by GameRecordingStore.get(context).state.collectAsState()
    val clipboard = LocalClipboardManager.current
    var editor by remember { mutableStateOf(false) }
    var runningCase by remember { mutableStateOf<GameTestCase?>(null) }
    var editingCase by remember { mutableStateOf<GameTestCase?>(null) }
    var report by remember { mutableStateOf<GameTestReport?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var inspecting by remember { mutableStateOf(false) }
    var nodes by remember { mutableStateOf<PocoSnapshot?>(null) }
    var deleting by remember { mutableStateOf<GameTestCase?>(null) }
    val savedNotice = stringResource(R.string.game_test_saved)
    val config = saved.poco[profile.id] ?: PocoConfig()
    var enabled by rememberSaveable(profile.id) { mutableStateOf(config.enabled) }
    var transport by rememberSaveable(profile.id) { mutableStateOf(config.transport.name) }
    var port by rememberSaveable(profile.id) { mutableStateOf(config.port.toString()) }
    var identity by rememberSaveable(profile.id) { mutableStateOf(config.identityNode) }
    var timeout by rememberSaveable(profile.id) { mutableStateOf(config.timeoutMs.toString()) }
    var exportText by remember { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            try { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(exportText) } }; notice = savedNotice }
            catch (e: CancellationException) { throw e } catch (e: Exception) { notice = testUiError(context, e) }
        }
    }
    val importing = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            try { withContext(Dispatchers.IO) {
                val text = context.contentResolver.openInputStream(uri)!!.use(::readTestArchive)
                store.importArchive(text, profile, recordings.recordings.filter { it.profileId == profile.id })
            }; notice = savedNotice } catch (e: CancellationException) { throw e } catch (e: Exception) { notice = testUiError(context, e) }
        }
    }
    fun operation(block: () -> Unit) { scope.launch {
        try { withContext(Dispatchers.IO) { block() }; notice = savedNotice }
        catch (e: CancellationException) { throw e } catch (e: Exception) { notice = testUiError(context, e) }
    } }
    deleting?.let { c -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.game_delete)) },
        text = { Text(stringResource(R.string.game_test_delete_case, c.name)) },
        confirmButton = { TextButton({ operation { store.removeCase(c.id) }; deleting = null }) { Text(stringResource(R.string.game_delete)) } },
        dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } }) }
    if (editor) {
        GameTestBuilder(profile, recordings.recordings.filter { it.profileId == profile.id }, { editor = false }) { c ->
            withContext(Dispatchers.IO) { c.bind(emptyMap()).references(profile, recordings.recordings); store.saveCase(c) }; editor = false
        }; return
    }
    report?.let { selected -> GameTestReportScreen(selected, store, { report = null }) { outcome -> operation { store.label(selected.id, outcome) } }; return }
    runningCase?.let { c -> GameCaseRunScreen(c, profile, store, { runningCase = null }); return }
    editingCase?.let { c -> GameCaseEditor(c, profile, recordings.recordings.filter { it.profileId == profile.id }, store, { editingCase = null }); return }
    PageScaffold(stringResource(R.string.game_test_title), onBack) {
        FooterNote(stringResource(R.string.game_test_help))
        store.loadError?.let { FooterNote(stringResource(R.string.game_test_archive_error), color = MikaTheme.colors.bad) }
        GroupLabel(stringResource(R.string.game_test_observation))
        GroupCard {
            ListRow(MikaIcons.Phone, stringResource(R.string.game_test_poco), first = true) { MikaSwitch(enabled, { enabled = it }) }
            if (enabled) {
                Row {
                    PocoTransport.entries.forEach { value ->
                        SelectChip(if (value == PocoTransport.UnityTcp) "Unity TCP" else "Cocos WebSocket", transport == value.name, {
                            transport = value.name
                            if (port in setOf("5001", "5003")) port = if (value == PocoTransport.UnityTcp) "5001" else "5003"
                        })
                    }
                }
                InputRow(stringResource(R.string.game_test_port), port, { port = it }, "1024…65535", keyboard = KeyboardType.Number)
                InputRow(stringResource(R.string.game_test_identity), identity, { identity = it }, "LxGameQAIdentity")
                InputRow(stringResource(R.string.game_test_timeout), timeout, { timeout = it }, "250…5000 ms", keyboard = KeyboardType.Number)
                FooterNote(stringResource(R.string.game_test_identity_help))
            }
            TextButton({ operation { store.setPoco(profile.id, PocoConfig(enabled, PocoTransport.valueOf(transport), port.toInt(), timeout.toInt(), identity)) } }) { Text(stringResource(R.string.game_test_save_connection)) }
            if (enabled) TextButton({
                if (!inspecting) scope.launch {
                    inspecting = true
                    try { nodes = PocoClient().inspect(PocoConfig(true, PocoTransport.valueOf(transport), port.toInt(), timeout.toInt(), identity)) }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { notice = testUiError(context, e) }
                    finally { inspecting = false }
                }
            }, enabled = !inspecting) { Text(stringResource(if (inspecting) R.string.game_test_connecting else R.string.game_test_inspect)) }
        }
        nodes?.let { n ->
            val status = stringResource(when (n.status) {
                "available" -> R.string.game_test_node_available; "poco_unbound" -> R.string.game_test_node_unbound
                "poco_disabled" -> R.string.game_test_node_disabled; "poco_timeout" -> R.string.game_test_node_timeout
                else -> R.string.game_test_node_error
            })
            FooterNote(stringResource(R.string.game_test_node_result, status, n.nodes.size))
            FooterNote(stringResource(R.string.game_test_inspect_help))
            TextButton({ clipboard.setText(AnnotatedString(Json.encodeToString(n))) }) { Text(stringResource(R.string.game_test_copy_nodes)) }
            n.nodes.take(12).forEach { node -> FooterNote("${node.path}\n${node.attrs}") }
        }
        GroupLabel(stringResource(R.string.game_test_cases))
        MikaButton(stringResource(R.string.game_test_create), { editor = true })
        val prompt = stringResource(R.string.game_test_plan_sample, profile.name)
        TextButton({ clipboard.setText(AnnotatedString(prompt)) }) { Text(stringResource(R.string.game_test_copy_plan)) }
        val cases = saved.cases.filter { it.profileId == profile.id }
        if (cases.isEmpty()) FooterNote(stringResource(R.string.game_test_empty))
        cases.forEach { c ->
            GroupCard {
                ListRow(MikaIcons.Phone, c.name, stringResource(R.string.game_test_case_summary, c.steps.size, c.assertions.size), first = true) {}
                FooterNote(stringResource(if (c.requiresAi()) R.string.game_flow_needs_ai else R.string.game_flow_deterministic))
                saved.approvals.find { it.context.caseId == c.id }?.let { a ->
                    FooterNote(stringResource(R.string.game_flow_approved_scope, a.context.gameVersion, a.context.device))
                    TextButton({ operation { store.revokeStable(c.id) } }) { Text(stringResource(R.string.game_flow_revoke)) }
                }
                RowActions {
                    MikaButton(stringResource(R.string.game_flow_run), { runningCase = c }, size = ButtonSize.Small)
                    MikaButton(stringResource(R.string.game_flow_edit), { editingCase = c }, size = ButtonSize.Small, kind = ButtonKind.Tonal)
                    MikaButton(stringResource(R.string.game_flow_duplicate), { operation { store.duplicateCase(c.id) } }, size = ButtonSize.Small, kind = ButtonKind.Tonal)
                }
                val sample = stringResource(R.string.game_test_run_sample, c.name)
                TextButton({ clipboard.setText(AnnotatedString(sample)) }) { Text(stringResource(R.string.game_test_copy_run)) }
                TextButton({ clipboard.setText(AnnotatedString(Json.encodeToString(c))) }) { Text(stringResource(R.string.game_test_copy_case)) }
                TextButton({ deleting = c }) { Text(stringResource(R.string.game_delete)) }
            }
        }
        Row {
            TextButton({ exportText = store.export(profile.id); export.launch("LxGameQA-${profile.id}-tests.json") }) { Text(stringResource(R.string.game_test_export)) }
            TextButton({ importing.launch("application/json") }) { Text(stringResource(R.string.game_test_import)) }
        }
        GroupLabel(stringResource(R.string.game_test_reports))
        GameDirectTestPanel(profile.id, store) { report = it }
        saved.progress.find { it.profileId == profile.id }?.let { p ->
            FooterNote(stringResource(R.string.game_test_progress, p.round, p.step,
                if (p.status == "interrupted") stringResource(R.string.game_test_interrupted) else p.status))
        }
        val history = saved.history.filter { it.profileId == profile.id }
        if (history.isEmpty()) FooterNote(stringResource(R.string.game_test_no_reports))
        history.take(10).forEach { r ->
            GroupCard {
                ListRow(MikaIcons.Clock, cases.find { it.id == r.caseId }?.name ?: r.caseId,
                    "${stringResource(outcomeText(r.outcome))} · ${r.rounds.size}/${r.requestedRounds}", first = true, onClick = { report = r }) { RowChevron() }
                FooterNote(r.reason)
                FooterNote(stringResource(R.string.game_test_report_metrics, r.elapsedMs, r.eventsSent, r.modelCalls))
            }
        }
        if (history.isNotEmpty()) TextButton({ clipboard.setText(AnnotatedString(GameTestMetrics.summarize(history).toString())) }) { Text(stringResource(R.string.game_test_copy_metrics)) }
        notice?.let { FooterNote(it, color = if (it == savedNotice) MikaTheme.colors.ink else MikaTheme.colors.bad) }
    }
}

@Composable
private fun GameTestBuilder(profile: GameProfile, recordings: List<GameRecording>, onBack: () -> Unit, onSave: suspend (GameTestCase) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resetDescription = stringResource(R.string.game_test_reset)
    var name by rememberSaveable { mutableStateOf("") }
    var recording by rememberSaveable { mutableStateOf(recordings.firstOrNull()?.id.orEmpty()) }
    var reset by rememberSaveable { mutableStateOf("") }
    var visual by rememberSaveable { mutableStateOf(true) }
    var start by rememberSaveable { mutableStateOf("") }
    var finish by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    BackHandler(!saving, onBack)
    PageScaffold(stringResource(R.string.game_test_create), { if (!saving) onBack() }) {
        FooterNote(stringResource(R.string.game_test_builder_help))
        GroupCard { InputRow(stringResource(R.string.game_test_name), name, { name = it }, stringResource(R.string.game_test_name), first = true) }
        GroupLabel(stringResource(R.string.game_test_choose_recording))
        if (recordings.isEmpty()) FooterNote(stringResource(R.string.game_test_need_recording))
        recordings.forEach { r -> TextButton({ recording = r.id }) { Text((if (recording == r.id) "✓ " else "") + r.name) } }
        GroupLabel(stringResource(R.string.game_test_reset))
        TextButton({ reset = "" }) { Text(stringResource(R.string.game_test_no_reset)) }
        recordings.forEach { r -> TextButton({ reset = r.id }) { Text((if (reset == r.id) "✓ " else "") + r.name) } }
        GroupCard {
            ListRow(MikaIcons.Phone, stringResource(R.string.game_test_visual_checks), first = true) { MikaSwitch(visual, { visual = it }) }
            InputRow(stringResource(if (visual) R.string.game_test_start_expectation else R.string.game_test_start_node), start, { start = it }, stringResource(R.string.game_test_required))
            InputRow(stringResource(if (visual) R.string.game_test_end_expectation else R.string.game_test_end_node), finish, { finish = it }, stringResource(R.string.game_test_required))
        }
        FooterNote(stringResource(if (visual) R.string.game_test_visual_help else R.string.game_test_poco_check_help))
        error?.let { FooterNote(it, color = MikaTheme.colors.bad) }
        MikaButton(stringResource(if (saving) R.string.game_saving else R.string.game_save), {
            if (!saving) scope.launch {
                saving = true
                try {
                    require(name.isNotBlank() && recording.isNotBlank() && start.isNotBlank() && finish.isNotBlank()) { "expectations_required" }
                    fun check(id: String, value: String) = if (visual) GameCheck(id, GameCheckKind.Visual, description = value)
                        else GameCheck(id, GameCheckKind.Exists, GameSelector(name = value))
                    val c = GameTestCase(UUID.randomUUID().toString(), profile.id, name,
                        steps = listOf(GameTestStep("play", name, GameTestAction.Replay, recording = recording)),
                        start = listOf(check("start", start)), assertions = listOf(check("finish", finish)),
                        reset = if (reset.isBlank()) emptyList() else listOf(GameTestStep("reset", resetDescription, GameTestAction.Replay, recording = reset)),
                        budgetMs = ((recordings.find { it.id == recording }?.durationMs ?: 0) +
                            (recordings.find { it.id == reset }?.durationMs ?: 0) + 30000).coerceIn(60000, 600000).toInt())
                    c.validate(); onSave(c)
                } catch (e: CancellationException) { throw e } catch (e: Exception) { error = testUiError(context, e) }
                finally { saving = false }
            }
        })
    }
}

@Composable
private fun GameTestReportScreen(report: GameTestReport, store: GameTestStore, onBack: () -> Unit, label: (GameTestOutcome?) -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current; val scope = rememberCoroutineScope()
    var notice by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf(false) }
    val savedNotice = stringResource(R.string.game_test_saved)
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            try { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)!!.use { store.exportReport(report.id, it) } }; notice = savedNotice }
            catch (e: CancellationException) { throw e } catch (e: Exception) { notice = testUiError(context, e) }
        }
    }
    val saved by store.state.collectAsState()
    val current = saved.history.find { it.id == report.id } ?: report
    if (confirming) AlertDialog(onDismissRequest = { confirming = false },
        title = { Text(stringResource(R.string.game_flow_confirm_stable)) },
        text = { Text(stringResource(R.string.game_flow_confirm_help)) },
        confirmButton = { TextButton({
            confirming = false
            scope.launch {
                try { withContext(Dispatchers.IO) { store.confirmStable(current.id) }; notice = savedNotice }
                catch (e: CancellationException) { throw e } catch (e: Exception) { notice = testUiError(context, e) }
            }
        }) { Text(stringResource(R.string.game_flow_confirm_stable)) } },
        dismissButton = { TextButton({ confirming = false }) { Text(stringResource(R.string.cancel)) } })
    PageScaffold(stringResource(R.string.game_test_report_details), onBack) {
        FooterNote("${stringResource(outcomeText(current.outcome))}: ${current.reason}")
        FooterNote(stringResource(R.string.game_test_report_metrics, current.elapsedMs, current.eventsSent, current.modelCalls))
        FooterNote("SHA-256: ${current.configHash}")
        if (current.outcome == GameTestOutcome.Passed && current.modelCalls == 0 && gameStableContext(current.snapshot) != null) {
            TextButton({ confirming = true }) { Text(stringResource(R.string.game_flow_confirm_stable)) }
            FooterNote(stringResource(R.string.game_flow_confirm_help))
        }
        TextButton({ clipboard.setText(AnnotatedString(Json.encodeToString(current))) }) { Text(stringResource(R.string.game_macro_copy_report)) }
        TextButton({ export.launch("LxGameQA-${current.id}-report.zip") }) { Text(stringResource(R.string.game_test_export_report)) }
        notice?.let { FooterNote(it) }
        FooterNote(stringResource(R.string.game_test_manual_label, stringResource(current.labelledOutcome?.let(::outcomeText) ?: R.string.game_test_unlabelled)))
        Row {
            TextButton({ label(GameTestOutcome.Passed) }) { Text(stringResource(R.string.game_test_label_pass)) }
            TextButton({ label(GameTestOutcome.Failed) }) { Text(stringResource(R.string.game_test_label_fail)) }
            TextButton({ label(null) }) { Text(stringResource(R.string.game_test_label_clear)) }
        }
        current.events.forEach { event ->
            GroupCard {
                FooterNote("${event.round} · ${event.step} · ${event.phase}: ${event.status}")
                event.checks.forEach { check -> FooterNote("${check.id}: ${stringResource(outcomeText(check.outcome))} · ${check.source} · ${check.reason}\n${check.actual.orEmpty()}") }
            }
        }
        val evidence = current.events.flatMap { it.checks }.mapNotNull { it.evidence }.distinct().take(8)
        evidence.forEach { name ->
            val bitmap = remember(name) { store.evidenceFile(name)?.let { BitmapFactory.decodeFile(it.absolutePath) } }
            DisposableEffect(bitmap) { onDispose { bitmap?.recycle() } }
            if (bitmap != null) Image(bitmap.asImageBitmap(), name, Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height))
            else FooterNote(stringResource(R.string.game_test_evidence_missing))
        }
    }
}

private fun outcomeText(value: GameTestOutcome): Int = when (value) {
    GameTestOutcome.Passed -> R.string.game_test_passed; GameTestOutcome.Failed -> R.string.game_test_failed
    GameTestOutcome.Unverified -> R.string.game_test_unverified; GameTestOutcome.Error -> R.string.game_test_error
    GameTestOutcome.Cancelled -> R.string.game_test_cancelled
}
private fun testUiError(context: android.content.Context, e: Exception): String = when {
    e is NumberFormatException || e.message in setOf("poco_endpoint", "poco_identity") -> context.getString(R.string.game_test_invalid_connection)
    e.message in setOf("expectations_required", "test_case", "id") -> context.getString(R.string.game_test_missing_fields)
    else -> context.getString(R.string.game_test_operation_error, e.message?.take(120) ?: e.javaClass.simpleName)
}
