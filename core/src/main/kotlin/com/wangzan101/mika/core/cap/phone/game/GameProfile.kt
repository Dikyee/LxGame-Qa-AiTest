package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.tool.PACKAGE_NAME_RE
import kotlinx.serialization.Serializable
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.hypot

/** Coordinates are calibrated against an upright screenshot, in the same 0..999 space as phone tools. */
@Serializable data class GamePoint(val x: Int, val y: Int) {
    fun validate() { require(x in 0..999 && y in 0..999) { "coordinate" } }
}

@Serializable data class GameProfile(
    val id: String,
    val name: String,
    val packageName: String,
    val landscape: Boolean = true,
    val joystick: GamePoint = GamePoint(170, 780),
    /** Radius measured as a fraction of the shorter screen dimension, not separately per axis. */
    val radius: Int = 100,
    val jump: GamePoint? = GamePoint(850, 750),
    val attack: GamePoint? = null,
    val skillMs: Int = 1200,
    val buttonMs: Int = 80,
    val jumpAtMs: Int = 400,
    val useJev: Boolean = false,
    val decisionMs: Int = 2000,
    val minProbability: Double = 0.85,
    val revision: Long = 1,
    val realtime: Boolean = false,
    val observationMs: Int = 150,
    val controlLeaseMs: Int = 1500,
    val buttonCooldownMs: Int = 500,
    val localRealtime: Boolean = false,
    val localSkills: List<GameLocalSkill> = emptyList(),
    val localStableFrames: Int = 2,
    val localCloudFallback: Boolean = false,
    val camera: GamePoint? = null,
    val cameraRadius: Int = 100,
) {
    fun validate() {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,80}"))) { "id" }
        require(name.isNotBlank() && name.length <= 80 && name.none(Char::isISOControl)) { "name" }
        require(PACKAGE_NAME_RE.matches(packageName) && packageName.length <= 200) { "package" }
        joystick.validate(); jump?.validate(); attack?.validate()
        require(radius in 1..300) { "radius" }
        require(skillMs in 200..5000 && buttonMs in 40..500 && jumpAtMs in 0..skillMs - buttonMs) { "timing" }
        require(decisionMs in 250..5000 && minProbability.isFinite() && minProbability in 0.5..1.0) { "decision" }
        require(revision > 0) { "revision" }
        require(!realtime || useJev || localRealtime) { "realtime_requires_jev" }
        require(observationMs in 33..1000 && controlLeaseMs in 250..3000 && buttonCooldownMs in 100..5000) { "realtime_timing" }
        camera?.validate(); require(cameraRadius in 1..300)
        require(localStableFrames in 1..3 && localSkills.size <= 32 && localSkills.map { it.id }.distinct().size == localSkills.size)
        require(!localCloudFallback || useJev) { "fallback_requires_jev" }
        localSkills.forEach { it.validate(this) }
    }

    fun skills(): Map<String, String> = buildMap {
        put("left", "Hold the joystick left for $skillMs ms")
        put("right", "Hold the joystick right for $skillMs ms")
        put("up", "Hold the joystick up for $skillMs ms")
        put("down", "Hold the joystick down for $skillMs ms")
        if (jump != null) {
            put("jump", "Press the calibrated jump button for $buttonMs ms")
            put("left_jump", "Move left for $skillMs ms and jump at $jumpAtMs ms while moving")
            put("right_jump", "Move right for $skillMs ms and jump at $jumpAtMs ms while moving")
            put("up_jump", "Move up for $skillMs ms and jump at $jumpAtMs ms while moving")
        }
        if (attack != null) put("attack", "Press the calibrated attack button for $buttonMs ms")
    }
}

@Serializable enum class GameDirection(val dx: Double, val dy: Double) {
    left(-1.0, 0.0), right(1.0, 0.0), up(0.0, -1.0), down(0.0, 1.0),
    up_left(-0.70710678, -0.70710678), up_right(0.70710678, -0.70710678),
    down_left(-0.70710678, 0.70710678), down_right(0.70710678, 0.70710678),
}

object GameCalibration {
    fun point(x: Double, y: Double, width: Int, height: Int): GamePoint {
        require(x.isFinite() && y.isFinite() && width >= 2 && height >= 2) { "calibration_dimensions" }
        return GamePoint((x.coerceIn(0.0, width - 1.0) * 999 / (width - 1)).roundToInt(),
            (y.coerceIn(0.0, height - 1.0) * 999 / (height - 1)).roundToInt())
    }
    fun radius(center: GamePoint, edge: GamePoint, width: Int, height: Int): Int {
        center.validate(); edge.validate()
        require(width >= 2 && height >= 2) { "calibration_dimensions" }
        val radius = (hypot((edge.x - center.x) * (width - 1) / 999.0,
            (edge.y - center.y) * (height - 1) / 999.0) * 999 / (min(width, height) - 1)).roundToInt()
        require(radius in 1..300) { "radius" }
        return radius
    }
}

object GamePlanner {
    fun joystickPoint(profile: GameProfile, direction: GameDirection, width: Int, height: Int): GamePoint {
        require(width >= 2 && height >= 2 && (width > height) == profile.landscape) { "orientation_mismatch" }
        val r = profile.radius / 999.0 * (min(width, height) - 1)
        return GamePoint(
            (profile.joystick.x + direction.dx * r * 999 / (width - 1)).roundToInt(),
            (profile.joystick.y + direction.dy * r * 999 / (height - 1)).roundToInt(),
        ).also { it.validate() }
    }
    fun skill(profile: GameProfile, skill: String, width: Int, height: Int): GameTimeline {
        profile.validate()
        require(skill in profile.skills()) { "unknown_skill" }
        if (skill == "jump" || skill == "attack") {
            val point = (if (skill == "jump") profile.jump else profile.attack)!!
            return GameTimeline(listOf(GameEvent(0, GameTouch.Down, 0, point),
                GameEvent(profile.buttonMs.toLong(), GameTouch.Up, 0, point)))
        }
        return move(profile, GameDirection.valueOf(skill.removeSuffix("_jump")), profile.skillMs,
            profile.jumpAtMs.takeIf { skill.endsWith("_jump") }, null, width, height)
    }

    fun move(profile: GameProfile, direction: GameDirection, durationMs: Int,
             jumpAtMs: Int?, attackAtMs: Int?, width: Int, height: Int): GameTimeline {
        profile.validate()
        require(width >= 2 && height >= 2) { "dimensions" }
        require((width > height) == profile.landscape) { "orientation_mismatch" }
        require(durationMs in 200..5000) { "duration" }
        val end = joystickPoint(profile, direction, width, height)
        val events = mutableListOf(GameEvent(0, GameTouch.Down, 0, profile.joystick),
            GameEvent(24, GameTouch.Move, 0, end), GameEvent(durationMs.toLong(), GameTouch.Up, 0, end))
        fun button(at: Int?, point: GamePoint?, pointer: Int) {
            if (at == null) return
            require(point != null) { "button_not_calibrated" }
            require(at in 0..durationMs - profile.buttonMs) { "button_time" }
            events += GameEvent(at.toLong(), GameTouch.Down, pointer, point)
            events += GameEvent((at + profile.buttonMs).toLong(), GameTouch.Up, pointer, point)
        }
        button(jumpAtMs, profile.jump, 1); button(attackAtMs, profile.attack, 2)
        return GameTimeline(events.sortedBy { it.atMs }).also { it.frames() }
    }
}
