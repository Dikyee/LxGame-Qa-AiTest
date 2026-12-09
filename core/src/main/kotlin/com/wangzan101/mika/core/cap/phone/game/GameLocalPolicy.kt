package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt

/** Owns its pixels. A cached fingerprint is only a rejection hint, never an equality proof. */
class GamePixels(val width: Int, val height: Int, rgb: IntArray) {
    init { require(width in 2..640 && height in 2..640 && rgb.size == width * height) }
    private val data = rgb.copyOf()
    val rgb: IntArray get() = data.copyOf()
    private val hash by lazy { data.contentHashCode() }
    fun pixel(x: Int, y: Int) = data[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]
    internal fun pixelAt(index: Int) = data[index]
    fun signature(): Int = hash
    fun sameContent(other: GamePixels) = this === other || width == other.width && height == other.height &&
        signature() == other.signature() && data.contentEquals(other.data)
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
    fun score(frame: GamePixels): Double = GameAnchorMatcher(this).score(frame)
    internal fun offsets(width: Int, height: Int) = IntArray(SIDE * SIDE) { index ->
        val x = ((left + (right - left) * (index % SIDE + .5) / SIDE) * (width - 1) / 999).roundToInt().coerceIn(0, width - 1)
        val y = ((top + (bottom - top) * (index / SIDE + .5) / SIDE) * (height - 1) / 999).roundToInt().coerceIn(0, height - 1)
        y * width + x
    }
    companion object {
        const val SIDE = 16
        fun sample(frame: GamePixels, left: Int, top: Int, right: Int, bottom: Int): List<Int> =
            GameVisualAnchor(left, top, right, bottom, emptyList()).offsets(frame.width, frame.height)
                .map { frame.pixelAt(it) and 0xffffff }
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
    // The profile is a run snapshot. Filter goals once, cache primitive templates and sampling geometry.
    private val skills = profile.localSkills.filter { it.confirmed && normalize(it.goal) == this.goal }
        .map { it to GameAnchorMatcher(it.scene) }
    private var previousId: String? = null
    private var previousAt = -1L
    private var count = 0
    private var firstMatchAt: Long? = null
    private var firstFrameId = -1L
    fun match(frame: GameObservation): GameLocalMatch? {
        if (frame.capturedAtMs < 0 || frame.capturedAtMs <= previousAt) return null
        previousAt = frame.capturedAtMs
        val pixels = frame.pixels ?: return reset()
        var best: GameLocalSkill? = null
        var bestScore = -1.0
        var secondScore = -1.0
        for ((skill, matcher) in skills) {
            if (skill.width != frame.width || skill.height != frame.height) continue
            val score = matcher.matchScore(pixels) ?: continue
            if (score > bestScore) { secondScore = bestScore; bestScore = score; best = skill }
            else if (score > secondScore) secondScore = score
        }
        val skill = best ?: return reset()
        if (secondScore >= 0 && bestScore - secondScore < .03) return reset()
        if (skill.id != previousId) {
            previousId = skill.id; count = 0; firstMatchAt = frame.capturedAtMs; firstFrameId = frame.frameId
        }
        count = minOf(count + 1, profile.localStableFrames)
        if (frame.capturedAtMs - firstMatchAt!! >= skill.maxRunMs) return reset()
        return if (count >= profile.localStableFrames) GameLocalMatch(skill, bestScore, firstFrameId, firstMatchAt!!) else null
    }
    private fun reset(): GameLocalMatch? { previousId = null; count = 0; firstMatchAt = null; return null }
    companion object {
        private val whitespace = Regex("\\s+")
        fun normalize(goal: String) = goal.trim().replace(whitespace, " ")
    }
}

/** One bounded geometry cache per anchor. Call from one controller; no growing per-frame maps. */
internal class GameAnchorMatcher(anchor: GameVisualAnchor) {
    private val anchor = anchor
    private val expected = anchor.rgb.toIntArray()
    private var width = -1
    private var height = -1
    private var offsets = IntArray(0)
    fun score(frame: GamePixels): Double = evaluate(frame, false)!!
    fun matchScore(frame: GamePixels): Double? = evaluate(frame, true)
    private fun evaluate(frame: GamePixels, prune: Boolean): Double? {
        require(expected.size == GameVisualAnchor.SIDE * GameVisualAnchor.SIDE) { "anchor_pixels" }
        if (width != frame.width || height != frame.height) {
            offsets = anchor.offsets(frame.width, frame.height); width = frame.width; height = frame.height
        }
        var error = 0L
        var mismatches = 0
        val denominator = expected.size * 3.0 * 255
        for (index in expected.indices) {
            val actual = frame.pixelAt(offsets[index])
            val target = expected[index]
            val r = abs(((actual shr 16) and 255) - ((target shr 16) and 255))
            val g = abs(((actual shr 8) and 255) - ((target shr 8) and 255))
            val b = abs((actual and 255) - (target and 255))
            error += r + g + b
            if (maxOf(r, g, b) > 32) mismatches++
            // Remaining samples can add only error/mismatches. These bounds never reject a match.
            if (prune && (1.0 - error / denominator < anchor.threshold ||
                    (expected.size - mismatches).toDouble() / expected.size < anchor.threshold)) return null
        }
        val score = minOf(1.0 - error / denominator, (expected.size - mismatches).toDouble() / expected.size)
        return score.takeIf { !prune || it >= anchor.threshold }
    }
}
