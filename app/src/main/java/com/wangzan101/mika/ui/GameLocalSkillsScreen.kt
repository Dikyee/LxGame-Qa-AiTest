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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import com.wangzan101.mika.R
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

@Composable
fun GameLocalSkillsScreen(profile: GameProfile, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { GameSettings.get(context) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var editing by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<GameLocalSkill?>(null) }
    var error by remember { mutableStateOf(false) }
    fun save(next: GameProfile) { scope.launch {
        error = withContext(Dispatchers.IO) { runCatching { settings.saveProfile(next) }.isFailure }
    } }
    if (editing) {
        GameLocalSkillEditor(profile, selected, { editing = false }) { skill ->
            withContext(Dispatchers.IO) { settings.saveProfile(profile.copy(localSkills = profile.localSkills.filterNot { it.id == skill.id } + skill)) }
            editing = false
        }
        return
    }
    PageScaffold(stringResource(R.string.game_local_title), onBack) {
        FooterNote(stringResource(R.string.game_local_help))
        GroupCard {
            ListRow(MikaIcons.Spark, stringResource(R.string.game_local_enable), first = true) {
                MikaSwitch(profile.localRealtime, { enabled -> save(profile.copy(localRealtime = enabled,
                    realtime = if (enabled) true else profile.realtime && profile.useJev,
                    observationMs = if (enabled) minOf(profile.observationMs, 50) else profile.observationMs)) })
            }
            ListRow(MikaIcons.Spark, stringResource(R.string.game_local_fallback), stringResource(R.string.game_local_fallback_help)) {
                MikaSwitch(profile.localCloudFallback, { enabled -> if (!enabled || profile.useJev) save(profile.copy(localCloudFallback = enabled)) else error = true })
            }
        }
        MikaButton(stringResource(R.string.game_local_add), { selected = null; editing = true })
        if (profile.localSkills.isEmpty()) FooterNote(stringResource(R.string.game_local_empty))
        profile.localSkills.forEach { skill ->
            val command = stringResource(R.string.game_local_sample, profile.name, skill.goal)
            GroupCard {
                ListRow(MikaIcons.Phone, skill.name, skill.goal, first = true, onClick = { selected = skill; editing = true }) { RowChevron() }
                FooterNote(stringResource(if (skill.confirmed) R.string.game_local_confirmed else R.string.game_local_draft))
                TextButton({ clipboard.setText(AnnotatedString(command)) }) { Text(stringResource(R.string.game_copy_realtime)) }
                TextButton({ save(profile.copy(localSkills = profile.localSkills.filterNot { it.id == skill.id })) }) { Text(stringResource(R.string.game_delete)) }
            }
        }
        if (error) FooterNote(stringResource(R.string.game_local_error), color = MikaTheme.colors.bad)
    }
}

private data class ImportedGameFrame(val bitmap: Bitmap, val width: Int, val height: Int, val pixels: GamePixels)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameLocalSkillEditor(profile: GameProfile, original: GameLocalSkill?, onBack: () -> Unit,
                                 onSave: suspend (GameLocalSkill) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val id = remember { original?.id ?: UUID.randomUUID().toString() }
    var name by remember { mutableStateOf(original?.name ?: "") }
    var goal by remember { mutableStateOf(original?.goal ?: "") }
    var direction by remember { mutableStateOf(original?.direction?.name ?: "stop") }
    var customAxis by remember { mutableStateOf(original?.joystick != null) }
    var axisX by remember { mutableStateOf(original?.joystick?.x?.toString() ?: "0.0") }
    var axisY by remember { mutableStateOf(original?.joystick?.y?.toString() ?: "0.0") }
    var jump by remember { mutableStateOf(original?.jump ?: false) }
    var attack by remember { mutableStateOf(original?.attack ?: false) }
    var cameraX by remember { mutableStateOf(original?.camera?.x?.toString() ?: "0.0") }
    var cameraY by remember { mutableStateOf(original?.camera?.y?.toString() ?: "0.0") }
    var maxRun by remember { mutableStateOf((original?.maxRunMs ?: 15000).toString()) }
    var threshold by remember { mutableStateOf(((original?.scene?.threshold ?: .97) * 100).toInt().toString()) }
    var confirmed by remember { mutableStateOf(original?.confirmed ?: false) }
    var scene by remember { mutableStateOf(original?.scene) }
    var feedback by remember { mutableStateOf(original?.feedback) }
    var width by remember { mutableStateOf(original?.width ?: 0) }
    var height by remember { mutableStateOf(original?.height ?: 0) }
    var image by remember { mutableStateOf<ImportedGameFrame?>(null) }
    var first by remember { mutableStateOf<GamePoint?>(null) }
    var selection by remember { mutableStateOf("scene") }
    var message by remember { mutableStateOf<Int?>(null) }
    var saving by remember { mutableStateOf(false) }
    DisposableEffect(image) { val owned = image; onDispose { owned?.bitmap?.recycle() } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val loaded = withContext(Dispatchers.IO) { runCatching {
                var w = 0; var h = 0
                val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    w = info.size.width; h = info.size.height
                    require(w in 2..8192 && h in 2..8192 && (w > h) == profile.landscape)
                    val scale = minOf(1.0, 640.0 / maxOf(w, h))
                    decoder.setTargetSize((w * scale).toInt().coerceAtLeast(2), (h * scale).toInt().coerceAtLeast(2))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                val pixels = IntArray(bmp.width * bmp.height)
                bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                ImportedGameFrame(bmp, w, h, GamePixels(bmp.width, bmp.height, pixels))
            }.getOrNull() }
            if (loaded == null || selection == "feedback" && width > 0 && (width != loaded.width || height != loaded.height)) {
                loaded?.bitmap?.recycle(); message = R.string.game_image_error
            } else { image = loaded; first = null; message = null }
        }
    }
    BackHandler(enabled = !saving, onBack = onBack)
    PageScaffold(stringResource(R.string.game_local_add), { if (!saving) onBack() }, viewportModifier = Modifier.imePadding()) {
        FooterNote(stringResource(R.string.game_local_teach_help))
        GroupCard {
            InputRow(stringResource(R.string.game_name), name, { name = it; confirmed = false }, "", first = true)
            InputRow(stringResource(R.string.game_local_goal), goal, { goal = it; confirmed = false }, "")
            InputRow(stringResource(R.string.game_local_threshold), threshold, { threshold = it; confirmed = false }, "90…100", keyboard = KeyboardType.Number)
            InputRow(stringResource(R.string.game_local_limit), maxRun, { maxRun = it; confirmed = false }, "1000…60000", keyboard = KeyboardType.Number)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(MikaSpace.S8)) {
            SelectChip(stringResource(R.string.game_local_scene), selection == "scene", { selection = "scene"; first = null; image = null })
            SelectChip(stringResource(R.string.game_local_feedback), selection == "feedback", { selection = "feedback"; first = null; image = null })
        }
        MikaButton(stringResource(R.string.game_pick_image), { picker.launch("image/*") }, kind = ButtonKind.Tonal)
        FooterNote(stringResource(R.string.game_local_anchor_state, if (scene != null) 1 else 0, if (feedback != null) 1 else 0, width, height))
        TextButton({ feedback = null; confirmed = false }) { Text(stringResource(R.string.game_local_clear_feedback)) }
        image?.let { frame ->
            val color = MikaTheme.colors.accent
            Box(Modifier.fillMaxWidth().aspectRatio(frame.bitmap.width.toFloat() / frame.bitmap.height)
                .pointerInput(frame, first, selection) { detectTapGestures { offset ->
                    val point = GameCalibration.point(offset.x.toDouble(), offset.y.toDouble(), size.width, size.height)
                    val from = first
                    if (from == null) first = point else {
                        val anchor = runCatching { GameVisualAnchor(minOf(from.x, point.x), minOf(from.y, point.y),
                            maxOf(from.x, point.x), maxOf(from.y, point.y), GameVisualAnchor.sample(frame.pixels,
                                minOf(from.x, point.x), minOf(from.y, point.y), maxOf(from.x, point.x), maxOf(from.y, point.y)),
                            (threshold.toIntOrNull() ?: 97) / 100.0).also { it.validate() } }.getOrNull()
                        if (anchor == null) message = R.string.game_local_error
                        else if (selection == "scene") {
                            if (width != frame.width || height != frame.height) feedback = null
                            scene = anchor; width = frame.width; height = frame.height; message = null; confirmed = false
                        } else { feedback = anchor; message = null; confirmed = false }
                        first = null
                    }
                } }) {
                Image(frame.bitmap.asImageBitmap(), stringResource(R.string.game_image_description), Modifier.matchParentSize())
                Canvas(Modifier.matchParentSize()) {
                    first?.let { drawCircle(color, size.minDimension / 40,
                        Offset(it.x * size.width / 999, it.y * size.height / 999), style = Stroke(2f)) }
                    (if (selection == "scene") scene else feedback)?.let { anchor ->
                        drawRect(color, Offset(anchor.left * size.width / 999, anchor.top * size.height / 999),
                            Size((anchor.right - anchor.left) * size.width / 999, (anchor.bottom - anchor.top) * size.height / 999), style = Stroke(2f))
                    }
                }
            }
        }
        GroupLabel(stringResource(R.string.game_local_action))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(MikaSpace.S8)) {
            (listOf("stop") + GameDirection.entries.map { it.name }).forEach { key ->
                SelectChip(key, !customAxis && direction == key, { direction = key; customAxis = false; confirmed = false })
            }
        }
        GroupCard {
            ListRow(MikaIcons.Phone, stringResource(R.string.game_local_axis), first = true) {
                MikaSwitch(customAxis, { customAxis = it; confirmed = false })
            }
            if (customAxis) {
                InputRow("X", axisX, { axisX = it; confirmed = false }, "-1…1", keyboard = KeyboardType.Decimal)
                InputRow("Y", axisY, { axisY = it; confirmed = false }, "-1…1", keyboard = KeyboardType.Decimal)
            }
            if (profile.jump != null) ListRow(MikaIcons.Phone, stringResource(R.string.game_jump)) { MikaSwitch(jump, { jump = it; confirmed = false }) }
            if (profile.attack != null) ListRow(MikaIcons.Phone, stringResource(R.string.game_attack)) { MikaSwitch(attack, { attack = it; confirmed = false }) }
            if (profile.camera != null) {
                InputRow(stringResource(R.string.game_camera_x), cameraX, { cameraX = it; confirmed = false }, "-1…1", keyboard = KeyboardType.Decimal)
                InputRow(stringResource(R.string.game_camera_y), cameraY, { cameraY = it; confirmed = false }, "-1…1", keyboard = KeyboardType.Decimal)
            }
            ListRow(MikaIcons.Spark, stringResource(R.string.game_local_confirm), stringResource(R.string.game_local_confirm_help)) { MikaSwitch(confirmed, { confirmed = it }) }
        }
        message?.let { FooterNote(stringResource(it), color = MikaTheme.colors.bad) }
        MikaButton(stringResource(if (saving) R.string.game_saving else R.string.game_save), {
            if (!saving) {
                val next = runCatching { GameLocalSkill(id, name.trim(), goal.trim(), width, height,
                    scene!!.copy(threshold = threshold.toInt() / 100.0),
                    direction = if (customAxis || direction == "stop") null else GameDirection.valueOf(direction),
                    joystick = if (customAxis) GameAxis(axisX.toDouble(), axisY.toDouble()) else null,
                    jump = jump, attack = attack, camera = if (profile.camera == null) null else GameAxis(cameraX.toDouble(), cameraY.toDouble()).takeUnless { it.stopped },
                    feedback = feedback, maxRunMs = maxRun.toInt(), confirmed = confirmed).also { it.validate(profile) } }.getOrNull()
                if (next == null) message = R.string.game_local_error else scope.launch {
                    saving = true
                    try { onSave(next) } catch (_: Exception) { message = R.string.game_save_error }
                    finally { saving = false }
                }
            }
        })
    }
}
