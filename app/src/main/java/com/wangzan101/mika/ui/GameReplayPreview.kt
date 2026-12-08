package com.wangzan101.mika.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.phone.game.GameMacroRuntime
import com.wangzan101.mika.cap.phone.game.GameMacroState
import com.wangzan101.mika.core.cap.phone.game.*
import com.wangzan101.mika.ui.components.FooterNote
import kotlin.math.roundToInt

/** Image and gesture axes share the same upright aspect ratio; no cropping or letterbox coordinate scaling. */
@Composable
internal fun GameReplayPreview(state: GameMacroState) {
    val frame by GameMacroRuntime.preview.collectAsState()
    val interactive = state.status == "replay_ready" && !state.preparationInput
    GameTouchPreview(frame, state.displayId, interactive, GameMacroRuntime::prepareGesture,
        state.status in setOf("replay_ready", "replay_review"))
}

@Composable
internal fun GameTouchPreview(frame: android.graphics.Bitmap?, displayId: Int, interactive: Boolean,
                              onGesture: (GameTimeline) -> Unit, showMissing: Boolean = true) {
    var gestureTooLong by remember(displayId) { mutableStateOf(false) }
    val bmp = frame
    if (bmp == null) {
        if (showMissing) FooterNote(stringResource(R.string.game_macro_preview_missing))
        return
    }
    Image(bmp.asImageBitmap(), stringResource(R.string.game_macro_preview),
        Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height).testTag("game-macro-preview")
            .then(if (!interactive) Modifier else Modifier.pointerInput(displayId, interactive) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false); down.consume()
                    fun point(x: Float, y: Float) = GamePoint((x / size.width * 999).roundToInt().coerceIn(0, 999),
                        (y / size.height * 999).roundToInt().coerceIn(0, 999))
                    var lastPoint = point(down.position.x, down.position.y)
                    val events = mutableListOf(GameEvent(0, GameTouch.Down, 0, lastPoint))
                    var ended = false
                    var invalid = false
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.id != down.id && it.pressed }) invalid = true
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        val elapsed = (change.uptimeMillis - down.uptimeMillis).coerceAtLeast(0)
                        if (elapsed > 5000 || events.size >= 510) invalid = true
                        val next = point(change.position.x, change.position.y)
                        if (!change.pressed) {
                            events += GameEvent(elapsed.coerceIn(40, 5000), GameTouch.Up, 0, next); ended = true; break
                        }
                        if (!invalid && next != lastPoint) events += GameEvent(elapsed, GameTouch.Move, 0, next)
                        lastPoint = next
                    }
                    gestureTooLong = invalid
                    if (ended && !invalid) onGesture(GameTimeline(events))
                }
            }), contentScale = ContentScale.Fit)
    if (gestureTooLong) FooterNote(stringResource(R.string.game_macro_gesture_limit))
}
