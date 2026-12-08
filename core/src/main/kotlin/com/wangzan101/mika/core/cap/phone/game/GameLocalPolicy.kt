package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

/** Immutable, bounded RGB snapshot. Logical dimensions remain in GameObservation. */
class GamePixels(val width: Int, val height: Int, val rgb: IntArray) {
    init { require(width in 2..640 && height in 2..640 && rgb.size == width * height) }
    fun pixel(x: Int, y: Int) = rgb[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]
    fun signature(): Int = rgb.contentHashCode()
}

@Serializable data class GameAxis(val x: Double = 0.0, val y: Double = 0.0) {
    fun validate() { require(x.isFinite() && y.isFinite() && x * x + y * y <= 1.000001) { "control_axis" } }
    val stopped get() = x == 0.0 && y == 0.0
}

/** A deliberately taught fixed-position anchor, not an inferred game semantic or a learned model. */
@Serializable data class GameVisualAnchor(
    val left: Int, val top: Int, val right: Int, val bottom: Int,
    val rgb: List<Int>, val threshold: Double = 0.97,
) {
    fun validate() {
        require(left in 0..999 && top in 0..999 && right in 0..999 && bottom in 0..999 &&
            right - left >= 32 && bottom - top >= 32) { "anchor_bounds" }
        require(rgb.size == SIDE * SIDE && rgb.all { it in 0..0xffffff }) { "anchor_pixels" }
        require(threshold.isFinite() && threshold in 0.90..1.0) { "anchor_threshold" }
        val luma = rgb.map { (((it shr 16) and 255) + ((it shr 8) and 255) + (it and 255)) / 3 }
        require(luma.max() - luma.min() >= 24) { "anchor_flat" }
    }
    fun score(frame: GamePixels): Double {
        var error = 0L
        var close = 0
        rgb.indices.forEach { index ->
            val x = ((left + (right - left) * (index % SIDE + .5) / SIDE) * (frame.width - 1) / 999).roundToInt()
            val y = ((top + (bottom - top) * (index / SIDE + .5) / SIDE) * (frame.height - 1) / 999).roundToInt()
            val actual = frame.pixel(x, y)
            var largest = 0
            var shift = 16
            while (shift >= 0) {
                val delta = abs(((actual shr shift) and 255) - ((rgb[index] shr shift) and 255))
                error += delta; largest = maxOf(largest, delta)
                shift -= 8
            }
            if (largest <= 32) close++
        }
        // An average alone can hide a small but significant changed part of an anchor.
        return minOf(1.0 - error / (rgb.size * 3.0 * 255), close.toDouble() / rgb.size)
    }
    companion object {
        const val SIDE = 16
        fun sample(frame: GamePixels, left: Int, top: Int, right: Int, bottom: Int): List<Int> =
            (0 until SIDE * SIDE).map { index ->
                val x = (left + (right - left) * (index % SIDE + .5) / SIDE) * (frame.width - 1) / 999
                val y = (top + (bottom - top) * (index / SIDE + .5) / SIDE) * (frame.height - 1) / 999
                frame.pixel(x.roundToInt(), y.roundToInt()) and 0xffffff
            }
    }
}

@Serializable data class GameLocalSkill(
    val id: String, val name: String, val goal: String,
    val width: Int, val height: Int, val scene: GameVisualAnchor,
    val direction: GameDirection? = null, val joystick: GameAxis? = null,
    val jump: Boolean = false, val attack: Boolean = false, val camera: GameAxis? = null,
    val feedback: GameVisualAnchor? = null,
    val maxRunMs: Int = 15000, val confirmed: Boolean = false,
) {
    fun validate(profile: GameProfile) {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,80}")) && name.isNotBlank() && name.length <= 80) { "local_skill_id" }
        require(goal.isNotBlank() && goal.length <= 2000 && width in 2..8192 && height in 2..8192 &&
            (width > height) == profile.landscape && maxRunMs in 1000..60000) { "local_skill_scope" }
        scene.validate(); feedback?.validate(); joystick?.validate(); camera?.validate()
        require(!(direction != null && joystick != null)) { "local_skill_direction" }
        require(!jump || profile.jump != null); require(!attack || profile.attack != null)
        require(camera == null || profile.camera != null) { "camera_not_calibrated" }
        require(feedback == null || feedback != scene) { "feedback_same_as_start" }
    }
}

data class GameLocalMatch(val skill: GameLocalSkill, val score: Double,
                          val onsetFrameId: Long = -1, val onsetCapturedAtMs: Long = -1)

class GameLocalPolicy(private val profile: GameProfile, goal: String) {
    private val goal = normalize(goal)
    private var previousId: String? = null
    private var previousAt = -1L
    private var count = 0
    private var firstMatchAt: Long? = null
    private var firstFrameId = -1L
    fun match(frame: GameObservation): GameLocalMatch? {
        val pixels = frame.pixels ?: return reset()
        val candidates = profile.localSkills.filter { it.confirmed && normalize(it.goal) == goal &&
            it.width == frame.width && it.height == frame.height }.map { GameLocalMatch(it, it.scene.score(pixels)) }
            .filter { it.score >= it.skill.scene.threshold }.sortedByDescending { it.score }
        if (candidates.isEmpty() || candidates.size > 1 && candidates[0].score - candidates[1].score < .03) return reset()
        val best = candidates.first()
        if (best.skill.id != previousId) {
            previousId = best.skill.id; count = 0; firstMatchAt = frame.capturedAtMs; firstFrameId = frame.frameId
        }
        if (frame.capturedAtMs > previousAt) { count++; previousAt = frame.capturedAtMs }
        if (frame.capturedAtMs - (firstMatchAt ?: frame.capturedAtMs) >= best.skill.maxRunMs) return reset()
        return best.copy(onsetFrameId = firstFrameId, onsetCapturedAtMs = firstMatchAt!!).takeIf { count >= profile.localStableFrames }
    }
    private fun reset(): GameLocalMatch? { previousId = null; count = 0; firstMatchAt = null; return null }
    companion object { fun normalize(goal: String) = goal.trim().replace(Regex("\\s+"), " ") }
}
