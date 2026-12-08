package com.wangzan101.mika.ui

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.phone.a11y.launchableApps
import com.wangzan101.mika.cap.phone.game.GameRunControls
import com.wangzan101.mika.core.cap.phone.game.*
import com.wangzan101.mika.settings.GameSettings
import com.wangzan101.mika.ui.components.*
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun GameSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { GameSettings.get(context) }
    val saved by settings.state.collectAsState()
    val running by GameRunControls.running.collectAsState()
    val paused by GameRunControls.paused.collectAsState()
    val scope = rememberCoroutineScope()
    var editing by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var recordingProject by rememberSaveable { mutableStateOf<String?>(null) }
    var testingProject by rememberSaveable { mutableStateOf<String?>(null) }
    var localProject by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<GameProfile?>(null) }
    val clipboard = LocalClipboardManager.current
    fun change(block: () -> Unit) { scope.launch { error = withContext(Dispatchers.IO) { runCatching(block).isFailure } } }
    recordingProject?.let { id ->
        saved.profiles.find { it.id == id }?.let { profile ->
            GameRecordingScreen(profile) { recordingProject = null }
            return
        }
    }
    testingProject?.let { id ->
        saved.profiles.find { it.id == id }?.let { profile ->
            GameTestingScreen(profile) { testingProject = null }
            return
        }
    }
    if (editing) {
        GameProfileEditor(saved.profiles.find { it.id == selected }, onBack = { editing = false }) { profile ->
            withContext(Dispatchers.IO) { settings.saveProfile(profile) }
            editing = false
        }
        return
    }
    localProject?.let { id ->
        saved.profiles.find { it.id == id }?.let { profile ->
            GameLocalSkillsScreen(profile) { localProject = null }
            return
        }
    }
    PageScaffold(stringResource(R.string.game_title), onBack) {
        GroupCard {
            ListRow(MikaIcons.Phone, stringResource(R.string.game_enable), stringResource(R.string.game_entry_sub), first = true) {
                MikaSwitch(saved.enabled, { enabled -> change { settings.setEnabled(enabled) } }, Modifier.testTag("game-enabled"))
            }
        }
        FooterNote(stringResource(R.string.game_help))
        MikaButton(stringResource(R.string.game_add), { selected = null; editing = true }, modifier = Modifier.testTag("game-add"))
        if (saved.profiles.isEmpty()) FooterNote(stringResource(R.string.game_empty))
        saved.profiles.forEach { profile ->
            GroupCard {
                ListRow(MikaIcons.Phone, profile.name, profile.packageName, first = true,
                    onClick = { selected = profile.id; editing = true }) { RowChevron() }
                val sample = stringResource(if (profile.jump != null) R.string.game_sample_jump else R.string.game_sample, profile.name)
                TextButton({ clipboard.setText(AnnotatedString(sample)) }) { Text(stringResource(R.string.game_copy_sample)) }
                if (profile.useJev) {
                    val adaptive = stringResource(R.string.game_sample_adaptive, profile.name)
                    TextButton({ clipboard.setText(AnnotatedString(adaptive)) }) { Text(stringResource(R.string.game_copy_adaptive)) }
                    val probe = stringResource(R.string.game_sample_probe, profile.name)
                    TextButton({ clipboard.setText(AnnotatedString(probe)) }) { Text(stringResource(R.string.game_copy_probe)) }
                    if (profile.realtime) {
                        val realtime = stringResource(R.string.game_sample_realtime, profile.name)
                        TextButton({ clipboard.setText(AnnotatedString(realtime)) }) { Text(stringResource(R.string.game_copy_realtime)) }
                    }
                }
                TextButton({ deleting = profile }) { Text(stringResource(R.string.game_delete)) }
                TextButton({ recordingProject = profile.id }) { Text(stringResource(R.string.game_macro_title)) }
                TextButton({ testingProject = profile.id }) { Text(stringResource(R.string.game_test_title)) }
                TextButton({ localProject = profile.id }) { Text(stringResource(R.string.game_local_title)) }
            }
        }
        GroupLabel(stringResource(R.string.game_control))
        if (running > 0) {
            FooterNote(stringResource(R.string.game_running, running))
            MikaButton(stringResource(R.string.game_stop), { GameRunControls.stopAll() }, kind = ButtonKind.Tonal,
                modifier = Modifier.testTag("game-stop"))
        } else FooterNote(stringResource(R.string.game_idle))
        if (paused) {
            FooterNote(stringResource(R.string.game_paused))
            if (running == 0) MikaButton(stringResource(R.string.game_resume), { GameRunControls.resume() },
                kind = ButtonKind.Tonal, modifier = Modifier.testTag("game-resume"))
        }
        if (saved.history.isNotEmpty()) {
            GroupLabel(stringResource(R.string.game_history))
            saved.history.take(5).forEach { result ->
                GroupCard {
                    ListRow(MikaIcons.Clock, stringResource(gameStatusResource(result.status)),
                        saved.profiles.find { it.id == result.profileId }?.name ?: result.profileId, first = true) {
                        RowValue(stringResource(R.string.game_step_count, result.steps.size))
                    }
                    FooterNote(stringResource(R.string.game_run_metrics, result.elapsedMs,
                        result.control?.maxLateMs ?: result.steps.maxOfOrNull { it.maxLateMs } ?: 0))
                    result.decisions?.let { d ->
                        FooterNote(stringResource(R.string.game_decision_metrics, d.samples, d.accepted,
                            d.latencyP50Ms, d.latencyP95Ms, d.frameAgeP95Ms))
                        FooterNote(stringResource(R.string.game_decision_errors, d.timedOut, d.expired))
                        d.providerHttpStatus?.let { FooterNote(stringResource(R.string.game_decision_http, it), color = MikaTheme.colors.bad) }
                    }
                    result.control?.let { c -> FooterNote(stringResource(R.string.game_control_metrics, c.eventsSent, c.sequence)) }
                    result.performance?.let { p ->
                        FooterNote(stringResource(R.string.game_performance_counts, p.localDecisions, p.cloudRequests, p.inputSamples, p.feedbackSamples, p.discarded))
                        FooterNote(stringResource(R.string.game_performance_latency, p.captureReadyP95Ms?.toString() ?: "—",
                            p.decisionP95Ms?.toString() ?: "—", p.captureToInputP95Ms?.toString() ?: "—", p.captureToFeedbackP95Ms?.toString() ?: "—"))
                        FooterNote(stringResource(R.string.game_performance_help))
                    }
                    result.observation?.let { o ->
                        FooterNote(stringResource(R.string.game_observation_metrics, o.attempts, o.missing, o.stale, o.framesAccepted, o.firstFrameWaitMs))
                        FooterNote(stringResource(R.string.game_observation_source, o.displayId, o.taskId, o.producerFrames,
                            o.lastFrameAgeMs ?: -1, o.captureErrors))
                        FooterNote(stringResource(gameObservationReasonResource(o.reason)))
                    }
                    TextButton({ clipboard.setText(AnnotatedString(result.json().toString())) }) {
                        Text(stringResource(R.string.game_macro_copy_report))
                    }
                }
            }
        }
        if (error) FooterNote(stringResource(R.string.game_save_error), color = MikaTheme.colors.bad)
    }
    deleting?.let { profile ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.game_delete)) },
            text = { Text(profile.name) }, confirmButton = {
                TextButton({ change { settings.removeProfile(profile.id); com.wangzan101.mika.settings.GameRecordingStore.get(context).removeProject(profile.id); com.wangzan101.mika.settings.GameTestStore.get(context).removeProject(profile.id) }; deleting = null }) { Text(stringResource(R.string.game_delete)) }
            }, dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } })
    }
}

internal fun gameObservationReasonResource(reason: String): Int = when (reason) {
    "frame_available" -> R.string.game_observation_available
    "first_frame_missing", "waiting" -> R.string.game_observation_waiting
    "guarded_frame" -> R.string.game_observation_guarded
    "display_unavailable", "target_changed" -> R.string.game_observation_target
    "decode_failed", "geometry_mismatch" -> R.string.game_observation_decode
    "stale_frame" -> R.string.game_status_stale
    else -> R.string.game_observation_capture
}

internal fun gameStatusResource(status: String): Int = when (status) {
    "sequence_injected" -> R.string.game_status_injected
    "probe_complete" -> R.string.game_status_probe
    "control_expired", "stale_command", "input_ack_timeout" -> R.string.game_status_control_expired
    "realtime_disabled" -> R.string.game_status_realtime_disabled
    "local_skill_unavailable", "local_scene_unmatched", "local_skill_limit" -> R.string.game_local_status
    "helper_restart_required" -> R.string.game_helper_restart
    "decision_auth_failed" -> R.string.game_status_auth
    "goal_appears_done" -> R.string.game_status_done
    "step_limit", "budget_exhausted" -> R.string.game_status_limit
    "low_probability", "low_applicability", "needs_observation" -> R.string.game_status_uncertain
    "stale_frame", "stale_decision", "decision_timeout" -> R.string.game_status_stale
    "target_changed", "orientation_mismatch" -> R.string.game_status_target
    "frame_unavailable" -> R.string.game_status_frame
    "jev_unavailable" -> R.string.game_status_jev
    "stalled" -> R.string.game_status_stalled
    "decision_stopped", "cancelled", "manual_stop", "control_closed" -> R.string.game_status_stopped
    "busy" -> R.string.game_status_busy
    "release_failed", "release_unconfirmed" -> R.string.game_status_release
    else -> R.string.game_status_failed
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameProfileEditor(original: GameProfile?, onBack: () -> Unit, onSave: suspend (GameProfile) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val p = remember(original?.id) { original ?: GameProfile(UUID.randomUUID().toString(), "", "") }
    var name by rememberSaveable(p.id) { mutableStateOf(p.name) }
    var app by rememberSaveable(p.id) { mutableStateOf(p.packageName) }
    var landscape by rememberSaveable(p.id) { mutableStateOf(p.landscape) }
    var joystickX by rememberSaveable(p.id) { mutableStateOf(p.joystick.x.toString()) }
    var joystickY by rememberSaveable(p.id) { mutableStateOf(p.joystick.y.toString()) }
    var radius by rememberSaveable(p.id) { mutableStateOf(p.radius.toString()) }
    var jumpOn by rememberSaveable(p.id) { mutableStateOf(p.jump != null) }
    var jumpX by rememberSaveable(p.id) { mutableStateOf((p.jump?.x ?: 850).toString()) }
    var jumpY by rememberSaveable(p.id) { mutableStateOf((p.jump?.y ?: 750).toString()) }
    var attackOn by rememberSaveable(p.id) { mutableStateOf(p.attack != null) }
    var attackX by rememberSaveable(p.id) { mutableStateOf((p.attack?.x ?: 750).toString()) }
    var attackY by rememberSaveable(p.id) { mutableStateOf((p.attack?.y ?: 650).toString()) }
    var cameraOn by rememberSaveable(p.id) { mutableStateOf(p.camera != null) }
    var cameraX by rememberSaveable(p.id) { mutableStateOf((p.camera?.x ?: 600).toString()) }
    var cameraY by rememberSaveable(p.id) { mutableStateOf((p.camera?.y ?: 500).toString()) }
    var cameraRadius by rememberSaveable(p.id) { mutableStateOf(p.cameraRadius.toString()) }
    var skillMs by rememberSaveable(p.id) { mutableStateOf(p.skillMs.toString()) }
    var buttonMs by rememberSaveable(p.id) { mutableStateOf(p.buttonMs.toString()) }
    var jumpAtMs by rememberSaveable(p.id) { mutableStateOf(p.jumpAtMs.toString()) }
    var jev by rememberSaveable(p.id) { mutableStateOf(p.useJev) }
    var realtime by rememberSaveable(p.id) { mutableStateOf(p.realtime) }
    var observationMs by rememberSaveable(p.id) { mutableStateOf(p.observationMs.toString()) }
    var leaseMs by rememberSaveable(p.id) { mutableStateOf(p.controlLeaseMs.toString()) }
    var cooldownMs by rememberSaveable(p.id) { mutableStateOf(p.buttonCooldownMs.toString()) }
    var deadline by rememberSaveable(p.id) { mutableStateOf(p.decisionMs.toString()) }
    var threshold by rememberSaveable(p.id) { mutableStateOf((p.minProbability * 100).roundToInt().toString()) }
    var calibration by rememberSaveable(p.id) { mutableStateOf("joystick") }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var notice by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    var pickingApp by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    LaunchedEffect(pickingApp) {
        if (pickingApp && apps == null) apps = withContext(Dispatchers.IO) { launchableApps(context.packageManager, context.packageName) }
    }
    DisposableEffect(image) { val owned = image; onDispose { owned?.recycle() } }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val loaded = withContext(Dispatchers.IO) { runCatching {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    require(info.size.width > 0 && info.size.height > 0)
                    val scale = minOf(1.0, 1600.0 / maxOf(info.size.width, info.size.height))
                    decoder.setTargetSize((info.size.width * scale).roundToInt().coerceAtLeast(1),
                        (info.size.height * scale).roundToInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            }.getOrNull() }
            if (loaded == null) notice = R.string.game_image_error else { image = loaded; notice = null }
        }
    }
    BackHandler(enabled = !saving, onBack = onBack)
    PageScaffold(stringResource(R.string.game_profile), { if (!saving) onBack() }, viewportModifier = Modifier.imePadding()) {
        GroupCard {
            InputRow(stringResource(R.string.game_name), name, { name = it }, stringResource(R.string.game_name), first = true)
            InputRow(stringResource(R.string.game_package), app, { app = it }, "com.example.game")
            TextButton({ pickingApp = true }) { Text(stringResource(R.string.game_choose_app)) }
            ListRow(MikaIcons.Phone, stringResource(R.string.game_landscape)) { MikaSwitch(landscape, { landscape = it }) }
        }
        GroupLabel(stringResource(R.string.game_calibration))
        FooterNote(stringResource(R.string.game_calibration_help))
        MikaButton(stringResource(R.string.game_pick_image), { pick.launch("image/*") }, kind = ButtonKind.Tonal)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(MikaSpace.S8)) {
            listOf("joystick" to R.string.game_joystick, "radius" to R.string.game_radius,
                "jump" to R.string.game_jump, "attack" to R.string.game_attack).forEach { (id, label) ->
                SelectChip(stringResource(label), calibration == id, { calibration = id })
            }
        }
        image?.let { bmp ->
            val marker = when (calibration) {
                "jump" -> GamePoint(jumpX.toIntOrNull() ?: 0, jumpY.toIntOrNull() ?: 0)
                "attack" -> GamePoint(attackX.toIntOrNull() ?: 0, attackY.toIntOrNull() ?: 0)
                else -> GamePoint(joystickX.toIntOrNull() ?: 0, joystickY.toIntOrNull() ?: 0)
            }
            CalibrationImage(bmp, marker) { point ->
                when (calibration) {
                    "jump" -> { jumpOn = true; jumpX = point.x.toString(); jumpY = point.y.toString() }
                    "attack" -> { attackOn = true; attackX = point.x.toString(); attackY = point.y.toString() }
                    "radius" -> {
                        val x = joystickX.toIntOrNull(); val y = joystickY.toIntOrNull()
                        val r = runCatching { GameCalibration.radius(GamePoint(x!!, y!!), point, bmp.width, bmp.height) }.getOrNull()
                        if (r == null) notice = R.string.game_validation_error else radius = r.toString()
                    }
                    else -> { joystickX = point.x.toString(); joystickY = point.y.toString() }
                }
            }
            if ((bmp.width > bmp.height) != landscape) FooterNote(stringResource(R.string.game_status_target), color = MikaTheme.colors.bad)
        }
        GroupCard {
            InputRow(stringResource(R.string.game_joystick_x), joystickX, { joystickX = it }, "0…999", first = true, keyboard = KeyboardType.Number)
            InputRow(stringResource(R.string.game_joystick_y), joystickY, { joystickY = it }, "0…999", keyboard = KeyboardType.Number)
            InputRow(stringResource(R.string.game_radius), radius, { radius = it }, "1…300", keyboard = KeyboardType.Number)
            ListRow(MikaIcons.Phone, stringResource(R.string.game_jump)) { MikaSwitch(jumpOn, { jumpOn = it }) }
            if (jumpOn) {
                InputRow(stringResource(R.string.game_jump_x), jumpX, { jumpX = it }, "0…999", keyboard = KeyboardType.Number)
                InputRow(stringResource(R.string.game_jump_y), jumpY, { jumpY = it }, "0…999", keyboard = KeyboardType.Number)
            }
            ListRow(MikaIcons.Phone, stringResource(R.string.game_attack)) { MikaSwitch(attackOn, { attackOn = it }) }
            if (attackOn) {
                InputRow(stringResource(R.string.game_attack_x), attackX, { attackX = it }, "0…999", keyboard = KeyboardType.Number)
                InputRow(stringResource(R.string.game_attack_y), attackY, { attackY = it }, "0…999", keyboard = KeyboardType.Number)
            }
            ListRow(MikaIcons.Phone, stringResource(R.string.game_camera)) { MikaSwitch(cameraOn, { cameraOn = it }) }
            if (cameraOn) {
                InputRow(stringResource(R.string.game_camera_center_x), cameraX, { cameraX = it }, "0…999", keyboard = KeyboardType.Number)
                InputRow(stringResource(R.string.game_camera_center_y), cameraY, { cameraY = it }, "0…999", keyboard = KeyboardType.Number)
                InputRow(stringResource(R.string.game_radius), cameraRadius, { cameraRadius = it }, "1…300", keyboard = KeyboardType.Number)
            }
        }
        GroupLabel(stringResource(R.string.game_timing))
        GroupCard {
            InputRow(stringResource(R.string.game_skill_ms), skillMs, { skillMs = it }, "200…5000 ms", first = true, keyboard = KeyboardType.Number)
            InputRow(stringResource(R.string.game_button_ms), buttonMs, { buttonMs = it }, "40…500 ms", keyboard = KeyboardType.Number)
            InputRow(stringResource(R.string.game_jump_at), jumpAtMs, { jumpAtMs = it }, "ms", keyboard = KeyboardType.Number)
        }
        GroupLabel(stringResource(R.string.game_jev))
        FooterNote(stringResource(R.string.game_jev_help))
        GroupCard {
            ListRow(MikaIcons.Spark, stringResource(R.string.game_jev), first = true) { MikaSwitch(jev, { jev = it; if (!it && !p.localRealtime) realtime = false }) }
            InputRow(stringResource(R.string.game_deadline), deadline, { deadline = it }, "250…5000 ms", keyboard = KeyboardType.Number)
            InputRow(stringResource(R.string.game_threshold), threshold, { threshold = it }, "50…100 %", keyboard = KeyboardType.Number)
        }
        if (jev || p.localRealtime) {
            GroupLabel(stringResource(R.string.game_realtime))
            FooterNote(stringResource(if (p.localRealtime) R.string.game_local_help else R.string.game_realtime_help))
            GroupCard {
                ListRow(MikaIcons.Spark, stringResource(R.string.game_realtime), first = true) {
                    MikaSwitch(realtime, { realtime = it }, Modifier.testTag("game-realtime"))
                }
                if (realtime) {
                    InputRow(stringResource(R.string.game_observation_ms), observationMs, { observationMs = it }, "33…1000 ms", keyboard = KeyboardType.Number)
                    InputRow(stringResource(R.string.game_lease_ms), leaseMs, { leaseMs = it }, "250…3000 ms", keyboard = KeyboardType.Number)
                    InputRow(stringResource(R.string.game_cooldown_ms), cooldownMs, { cooldownMs = it }, "100…5000 ms", keyboard = KeyboardType.Number)
                }
            }
        }
        notice?.let { FooterNote(stringResource(it), color = MikaTheme.colors.bad) }
        MikaButton(stringResource(if (saving) R.string.game_saving else R.string.game_save), {
            if (!saving) {
                val next = runCatching {
                    p.copy(name = name.trim(), packageName = app.trim(), landscape = landscape,
                        joystick = GamePoint(joystickX.toInt(), joystickY.toInt()), radius = radius.toInt(),
                        jump = if (jumpOn) GamePoint(jumpX.toInt(), jumpY.toInt()) else null,
                        attack = if (attackOn) GamePoint(attackX.toInt(), attackY.toInt()) else null,
                        skillMs = skillMs.toInt(), buttonMs = buttonMs.toInt(), jumpAtMs = jumpAtMs.toInt(),
                        useJev = jev, decisionMs = deadline.toInt(), minProbability = threshold.toInt() / 100.0,
                        realtime = realtime && (jev || p.localRealtime), observationMs = observationMs.toInt(), controlLeaseMs = leaseMs.toInt(),
                        camera = if (cameraOn) GamePoint(cameraX.toInt(), cameraY.toInt()) else null, cameraRadius = cameraRadius.toInt(),
                        localCloudFallback = p.localCloudFallback && jev,
                        buttonCooldownMs = cooldownMs.toInt()).also { it.validate() }
                }.getOrNull()
                if (next == null) {
                    notice = if (realtime) R.string.game_realtime_validation else R.string.game_validation_error
                } else scope.launch {
                    saving = true
                    try { onSave(next) } catch (_: Exception) { notice = R.string.game_save_error }
                    finally { saving = false }
                }
            }
        }, modifier = Modifier.testTag("game-save"))
        Spacer(Modifier.height(MikaSpace.S16))
    }
    if (pickingApp) AlertDialog(onDismissRequest = { pickingApp = false }, title = { Text(stringResource(R.string.game_choose_app)) },
        text = {
            if (apps == null) Text(stringResource(R.string.game_loading))
            else LazyColumn { items(apps.orEmpty()) { (pkg, label) ->
                ListRow(MikaIcons.Phone, label, pkg, onClick = { app = pkg; if (name.isBlank()) name = label; pickingApp = false }) {}
            } }
        }, confirmButton = { TextButton({ pickingApp = false }) { Text(stringResource(R.string.cancel)) } })
}

@Composable
private fun CalibrationImage(bmp: Bitmap, marker: GamePoint, onPoint: (GamePoint) -> Unit) {
    val color = MikaTheme.colors.accent
    Box(Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height).testTag("game-calibration")
        .pointerInput(bmp, onPoint) { detectTapGestures { offset ->
            if (size.width >= 2 && size.height >= 2) onPoint(GameCalibration.point(offset.x.toDouble(), offset.y.toDouble(), size.width, size.height))
        } }) {
        Image(bmp.asImageBitmap(), stringResource(R.string.game_image_description), Modifier.matchParentSize())
        Canvas(Modifier.matchParentSize()) {
            val point = Offset(marker.x.coerceIn(0, 999) * size.width / 999, marker.y.coerceIn(0, 999) * size.height / 999)
            drawCircle(color, radius = size.minDimension / 32, center = point, style = Stroke(width = size.minDimension / 128))
        }
    }
}
