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
import com.wangzan101.mika.core.cap.phone.game.GameProfile
import com.wangzan101.mika.core.cap.phone.game.GameRecording
import com.wangzan101.mika.core.cap.phone.game.GAME_RECORDING_MAX_MS
import com.wangzan101.mika.settings.GameRecordingStore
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
    var deleting by remember { mutableStateOf<GameRecording?>(null) }
    val emptyName = stringResource(R.string.game_macro_invalid)
    fun change(block: () -> Unit) { scope.launch { error = withContext(Dispatchers.IO) {
        runCatching(block).exceptionOrNull()?.let { emptyName }
    } } }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val record = exporting
        if (uri != null && record != null) scope.launch {
            error = withContext(Dispatchers.IO) { runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(Json.encodeToString(record).toByteArray(Charsets.UTF_8)) }
                    ?: error("export_failed")
            }.exceptionOrNull()?.let { emptyName } }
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
            }.exceptionOrNull()?.let { emptyName } }
        }
    }
    PageScaffold(profile.name, onBack) {
        GroupLabel(stringResource(R.string.game_macro_title))
        FooterNote(stringResource(R.string.game_macro_help))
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
            if (name.isBlank() || active > 0) error = emptyName
            else { error = null; GameMacroRuntime.record(context, profile.id, name.trim(), start.trim()) }
        }, modifier = Modifier.testTag("game-macro-record"))
        if (state.profileId == profile.id && state.status != "idle") {
            FooterNote(stringResource(gameMacroStatusResource(state.status)))
            if (state.elapsedMs > 0) FooterNote(stringResource(R.string.game_macro_metrics, state.elapsedMs / 1000, state.events))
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
                TextButton({
                    val count = repeats.toIntOrNull()
                    if (count == null || count !in 1..10 || r.durationMs * count > GAME_RECORDING_MAX_MS) error = emptyName
                    else scope.launch { GameMacroRuntime.replay(context, profile.id, r.id, count) }
                }) { Text(stringResource(R.string.game_macro_replay)) }
                val sample = stringResource(R.string.game_macro_sample, profile.name, r.name)
                TextButton({ clipboard.setText(AnnotatedString(sample)) }) { Text(stringResource(R.string.game_copy_sample)) }
                TextButton({ editing = r; editedName = r.name; editedStart = r.startingState }) { Text(stringResource(R.string.game_macro_edit)) }
                TextButton({ exporting = r; export.launch("LxGameQA-${r.id}.json") }) { Text(stringResource(R.string.game_macro_export)) }
                TextButton({ deleting = r }) { Text(stringResource(R.string.game_delete)) }
            }
        }
        TextButton({ import.launch(arrayOf("application/json", "text/plain")) }) { Text(stringResource(R.string.game_macro_import)) }
        error?.let { FooterNote(it, color = MikaTheme.colors.bad) }
    }
    editing?.let { r ->
        androidx.compose.material3.AlertDialog(onDismissRequest = { editing = null }, title = { Text(stringResource(R.string.game_macro_edit)) },
            text = { androidx.compose.foundation.layout.Column {
                InputRow(stringResource(R.string.game_macro_name), editedName, { editedName = it.take(80) }, stringResource(R.string.game_macro_name), first = true)
                InputRow(stringResource(R.string.game_macro_start), editedStart, { editedStart = it.take(500) }, stringResource(R.string.game_macro_start))
            } }, confirmButton = { TextButton({ change { store.saveRecording(r.copy(name = editedName.trim(), startingState = editedStart.trim())) }; editing = null }) { Text(stringResource(R.string.game_save)) } },
            dismissButton = { TextButton({ editing = null }) { Text(stringResource(R.string.cancel)) } })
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
    "replay_complete" -> R.string.game_macro_replayed
    "recording_permission_denied", "touchscreen_unsupported", "input_stream_closed" -> R.string.game_macro_permission
    "recording_empty" -> R.string.game_macro_empty_recording
    "layout_mismatch" -> R.string.game_macro_layout
    "replay_disabled" -> R.string.game_macro_disabled
    "game_on_virtual_display" -> R.string.game_macro_virtual
    "virtual_display_required" -> R.string.game_macro_helper
    "app_in_use_by_user" -> R.string.game_macro_main_busy
    "app_in_use_by_other_task" -> R.string.game_macro_other_busy
    "helper_unavailable", "overlay_unavailable", "foreground_service_unavailable", "transport_failed" -> R.string.game_macro_helper
    "duration_limit", "event_limit", "replay_duration_limit" -> R.string.game_macro_limit
    "duplicate_recording_name", "recording_save_failed", "invalid_configuration", "input_invalid", "input_dropped",
    "too_many_pointers", "position_missing", "slot", "event_order", "event_time" -> R.string.game_macro_invalid
    else -> gameStatusResource(status)
}
