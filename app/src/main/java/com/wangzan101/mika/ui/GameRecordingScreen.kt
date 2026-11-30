package com.wangzan101.mika.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.phone.game.GameMacroRuntime
import com.wangzan101.mika.cap.phone.game.GameRunControls
import com.wangzan101.mika.cap.phone.PhoneServices
import com.wangzan101.mika.core.cap.phone.game.GameProfile
import com.wangzan101.mika.core.cap.phone.game.GameRecording
import com.wangzan101.mika.core.cap.phone.game.GAME_RECORDING_MAX_MS
import com.wangzan101.mika.settings.GameRecordingStore
import com.wangzan101.mika.settings.GameSettings
import com.wangzan101.mika.ui.components.*
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Composable
fun GameRecordingScreen(profile: GameProfile, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { GameRecordingStore.get(context) }
    val saved by store.state.collectAsState()
    val gameSettings by remember { GameSettings.get(context) }.state.collectAsState()
    val helper by remember { PhoneServices.of(context).hub }.shell.collectAsState()
    val state by GameMacroRuntime.state.collectAsState()
    val active by GameRunControls.running.collectAsState()
    val paused by GameRunControls.paused.collectAsState()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var name by rememberSaveable(profile.id) { mutableStateOf("") }
    var start by rememberSaveable(profile.id) { mutableStateOf("") }
    var repeats by rememberSaveable(profile.id) { mutableStateOf("1") }
    var error by remember { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf<GameRecording?>(null) }
    var editing by remember { mutableStateOf<GameRecording?>(null) }
    var editedName by remember { mutableStateOf("") }
    var editedStart by remember { mutableStateOf("") }
    var editedLayout by remember { mutableStateOf("") }
    var editSaving by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<GameRecording?>(null) }
    fun operationError(e: Throwable, fallback: Int) = context.getString(
        if (e.message == "duplicate_recording_name") R.string.game_macro_duplicate else fallback)
    fun change(block: () -> Unit) { scope.launch { error = withContext(Dispatchers.IO) {
        runCatching(block).exceptionOrNull()?.let { operationError(it, R.string.game_save_error) }
    } } }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val record = exporting
        if (uri != null && record != null) scope.launch {
            error = withContext(Dispatchers.IO) { runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(Json.encodeToString(record).toByteArray(Charsets.UTF_8)) }
                    ?: error("export_failed")
            }.exceptionOrNull()?.let { operationError(it, R.string.game_macro_export_error) } }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            error = withContext(Dispatchers.IO) { runCatching {
                val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                    val output = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (output.size() <= 1_000_000) {
                        val count = input.read(buffer, 0, minOf(buffer.size, 1_000_001 - output.size()))
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                    output.toByteArray()
                } ?: error("import_failed")
                require(bytes.size <= 1_000_000)
                val r = Json.decodeFromString<GameRecording>(bytes.toString(Charsets.UTF_8)).also { it.validate() }
                require(r.packageName == profile.packageName && (r.width > r.height) == profile.landscape)
                store.saveRecording(r.copy(id = UUID.randomUUID().toString(), profileId = profile.id))
            }.exceptionOrNull()?.let { operationError(it, R.string.game_macro_import_error) } }
        }
    }
    PageScaffold(profile.name, onBack) {
        GroupLabel(stringResource(R.string.game_macro_title))
        FooterNote(stringResource(R.string.game_macro_help))
        if (!gameSettings.enabled) FooterNote(stringResource(R.string.game_macro_enable_first))
        if (helper == null) FooterNote(stringResource(R.string.game_macro_helper))
        GroupCard {
            ListRow(MikaIcons.Phone, stringResource(R.string.game_macro_allow), first = true) {
                MikaSwitch(profile.id in saved.replayProjects, { allowed -> change { store.setReplayAllowed(profile.id, allowed) } },
                    Modifier.testTag("game-macro-allow"))
            }
        }
        GroupLabel(stringResource(R.string.game_macro_new))
        GroupCard {
            InputRow(stringResource(R.string.game_macro_name), name, { name = it.take(80) }, stringResource(R.string.game_macro_name), first = true)
            InputRow(stringResource(R.string.game_macro_start), start, { start = it.take(500) }, stringResource(R.string.game_macro_start))
        }
        MikaButton(stringResource(R.string.game_macro_record), {
            val result = GameMacroRuntime.record(context, profile.id, name.trim(), start.trim())
            error = result.status.takeUnless { it == "preparing" }?.let { context.getString(gameMacroStatusResource(it)) }
        }, modifier = Modifier.testTag("game-macro-record"),
            enabled = name.isNotBlank() && active == 0 && !paused && helper != null && gameSettings.enabled)
        if (state.profileId == profile.id && state.status != "idle") {
            FooterNote(stringResource(gameMacroStatusResource(state.status)))
            if (state.repeats > 0) {
                FooterNote(stringResource(R.string.game_macro_progress, state.repeatIndex.coerceAtLeast(1), state.repeats,
                    state.elapsedMs / 1000, state.totalMs / 1000, state.events, state.eventsExpected))
                FooterNote(stringResource(R.string.game_macro_remaining, (state.totalMs - state.elapsedMs).coerceAtLeast(0)))
                if (state.startingState.isNotBlank()) FooterNote(stringResource(R.string.game_macro_starting_at, state.startingState))
                GameReplayPreview(state)
                if (state.status == "replay_ready") {
                    FooterNote(stringResource(R.string.game_macro_prepare_help))
                    if (state.layoutWarnings.isNotEmpty()) FooterNote(stringResource(
                        if ("game_version_changed" in state.layoutWarnings) R.string.game_macro_version_changed else R.string.game_macro_layout_unknown))
                    MikaButton(stringResource(R.string.game_macro_confirm), { GameMacroRuntime.confirmReplay() },
                        enabled = !state.preparationInput, modifier = Modifier.testTag("game-macro-confirm"))
                    TextButton({ GameMacroRuntime.confirmLayout() }, enabled = !state.preparationInput) {
                        Text(stringResource(R.string.game_macro_confirm_layout))
                    }
                }
                if (state.status == "replay_review") MikaButton(stringResource(R.string.game_macro_close_screen),
                    { GameMacroRuntime.finishReview() }, modifier = Modifier.testTag("game-macro-close"))
                state.preparationError?.let { FooterNote(stringResource(gameMacroStatusResource(it)), color = MikaTheme.colors.bad) }
            } else if (state.elapsedMs > 0) FooterNote(stringResource(R.string.game_macro_metrics, state.elapsedMs / 1000, state.events))
        }
        if (active > 0) MikaButton(stringResource(R.string.game_stop), { GameRunControls.stopAll(); GameMacroRuntime.stop() }, kind = ButtonKind.Tonal)
        if (paused && active == 0) MikaButton(stringResource(R.string.game_resume), { GameRunControls.resume() }, kind = ButtonKind.Tonal)
        GroupLabel(stringResource(R.string.game_macro_saved))
        val recordings = saved.recordings.filter { it.profileId == profile.id }
        if (recordings.isEmpty()) FooterNote(stringResource(R.string.game_macro_empty))
        InputRow(stringResource(R.string.game_macro_repeats), repeats, { repeats = it }, "1…10", keyboard = KeyboardType.Number, first = true)
        recordings.forEach { r ->
            GroupCard {
                ListRow(MikaIcons.Clock, r.name, r.startingState, first = true) {
                    RowValue(stringResource(R.string.game_macro_duration, r.durationMs / 1000.0))
                }
                r.layout?.controlLayout?.takeIf { it.isNotBlank() }?.let {
                    FooterNote(stringResource(R.string.game_macro_layout_label, it))
                }
                TextButton({
                    val count = repeats.toIntOrNull()
                    if (count == null || count !in 1..10 || r.durationMs * count > GAME_RECORDING_MAX_MS)
                        error = context.getString(R.string.game_macro_repeat_error)
                    else {
                        val result = GameMacroRuntime.prepareReplay(context, profile.id, r.id, count)
                        error = result.status.takeUnless { it == "preparing" }?.let { context.getString(gameMacroStatusResource(it)) }
                    }
                }, enabled = active == 0 && !paused && helper != null && gameSettings.enabled && profile.id in saved.replayProjects) {
                    Text(stringResource(R.string.game_macro_prepare_replay))
                }
                val sample = stringResource(R.string.game_macro_sample, profile.name, r.name)
                TextButton({ clipboard.setText(AnnotatedString(sample)) }) { Text(stringResource(R.string.game_copy_sample)) }
                TextButton({ error = null; editing = r; editedName = r.name; editedStart = r.startingState; editedLayout = r.layout?.controlLayout.orEmpty() }, enabled = active == 0) { Text(stringResource(R.string.game_macro_edit)) }
                TextButton({ exporting = r; export.launch("LxGameQA-${r.id}.json") }) { Text(stringResource(R.string.game_macro_export)) }
                TextButton({ deleting = r }, enabled = active == 0) { Text(stringResource(R.string.game_delete)) }
            }
        }
        TextButton({ import.launch(arrayOf("application/json", "text/plain")) }) { Text(stringResource(R.string.game_macro_import)) }
        val reports = saved.history.filter { it.profileId == profile.id }.take(5)
        if (reports.isNotEmpty()) GroupLabel(stringResource(R.string.game_macro_reports))
        reports.forEach { report ->
            GroupCard {
                ListRow(MikaIcons.Clock, saved.recordings.find { it.id == report.recordingId }?.name ?: report.recordingId,
                    stringResource(gameMacroStatusResource(report.status)), first = true) { RowValue("${report.repeatsCompleted}/${report.repeatsRequested}") }
                FooterNote(stringResource(R.string.game_macro_report_metrics, report.eventsSent, report.eventsExpected,
                    report.maxLateMs, if (report.released) stringResource(R.string.game_macro_released) else stringResource(R.string.game_macro_not_released)))
                FooterNote(stringResource(when (report.userOutcome) {
                    "success" -> R.string.game_macro_outcome_success; "failure" -> R.string.game_macro_outcome_failure
                    else -> R.string.game_macro_outcome_unknown
                }))
                TextButton({ change { store.setOutcome(report.sessionId, "success") } }) { Text(stringResource(R.string.game_macro_mark_success)) }
                TextButton({ change { store.setOutcome(report.sessionId, "failure") } }) { Text(stringResource(R.string.game_macro_mark_failure)) }
                TextButton({ clipboard.setText(AnnotatedString(Json.encodeToString(report))) }) { Text(stringResource(R.string.game_macro_copy_report)) }
            }
        }
        error?.let { FooterNote(it, color = MikaTheme.colors.bad) }
    }
    editing?.let { r ->
        androidx.compose.material3.AlertDialog(onDismissRequest = { if (!editSaving) editing = null }, title = { Text(stringResource(R.string.game_macro_edit)) },
            text = { androidx.compose.foundation.layout.Column {
                InputRow(stringResource(R.string.game_macro_name), editedName, { editedName = it.take(80) }, stringResource(R.string.game_macro_name), first = true)
                InputRow(stringResource(R.string.game_macro_start), editedStart, { editedStart = it.take(500) }, stringResource(R.string.game_macro_start))
                InputRow(stringResource(R.string.game_macro_layout_tag), editedLayout, { editedLayout = it.take(80) }, stringResource(R.string.game_macro_layout_tag_hint))
                error?.let { FooterNote(it, color = MikaTheme.colors.bad) }
            } }, confirmButton = { TextButton({
                editSaving = true
                scope.launch {
                    try {
                        val failure = withContext(Dispatchers.IO) { runCatching { store.saveRecording(r.copy(name = editedName.trim(),
                            startingState = editedStart.trim(), layout = (r.layout ?: com.wangzan101.mika.core.cap.phone.game.GameReplayLayout()).copy(controlLayout = editedLayout.trim()))) }.exceptionOrNull() }
                        if (failure == null) editing = null else error = operationError(failure, R.string.game_save_error)
                    } finally { editSaving = false }
                }
            }, enabled = !editSaving && editedName.isNotBlank()) { Text(stringResource(R.string.game_save)) } },
            dismissButton = { TextButton({ editing = null }, enabled = !editSaving) { Text(stringResource(R.string.cancel)) } })
    }
    deleting?.let { r ->
        androidx.compose.material3.AlertDialog(onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.game_delete)) },
            text = { Text(r.name) }, confirmButton = { TextButton({ change { store.remove(r.id) }; deleting = null }) { Text(stringResource(R.string.game_delete)) } },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

internal fun gameMacroStatusResource(status: String): Int = when (status) {
    "preparing", "replay_countdown", "record_countdown" -> R.string.game_macro_preparing
    "armed" -> R.string.game_macro_armed
    "recording" -> R.string.game_macro_recording
    "saving" -> R.string.game_saving
    "recording_complete" -> R.string.game_macro_complete
    "replaying" -> R.string.game_macro_replaying
    "replay_ready" -> R.string.game_macro_ready
    "replay_review" -> R.string.game_macro_review
    "preparation_timeout" -> R.string.game_macro_preparation_timeout
    "report_save_failed" -> R.string.game_macro_report_save_error
    "timing_overrun" -> R.string.game_macro_timing_error
    "input_failed" -> R.string.game_macro_input_error
    "profile_unavailable" -> R.string.game_macro_profile_error
    "recording_unavailable" -> R.string.game_macro_recording_error
    "helper_upgrade_required" -> R.string.game_macro_helper
    "replay_complete" -> R.string.game_macro_replayed
    "recording_permission_denied", "touchscreen_unsupported", "input_stream_closed" -> R.string.game_macro_permission
    "recording_empty" -> R.string.game_macro_empty_recording
    "layout_mismatch", "density_mismatch", "viewport_mismatch" -> R.string.game_macro_layout
    "game_version_changed" -> R.string.game_macro_version_changed
    "replay_disabled" -> R.string.game_macro_disabled
    "game_on_virtual_display" -> R.string.game_macro_virtual
    "virtual_display_required" -> R.string.game_macro_helper
    "app_in_use_by_user" -> R.string.game_macro_main_busy
    "app_in_use_by_other_task" -> R.string.game_macro_other_busy
    "helper_unavailable", "overlay_unavailable", "foreground_service_unavailable", "transport_failed" -> R.string.game_macro_helper
    "duration_limit", "event_limit", "replay_duration_limit" -> R.string.game_macro_limit
    "duplicate_recording_name" -> R.string.game_macro_duplicate
    "recording_save_failed", "invalid_configuration", "input_invalid", "input_dropped",
    "too_many_pointers", "position_missing", "slot", "event_order", "event_time" -> R.string.game_macro_invalid
    else -> gameStatusResource(status)
}
