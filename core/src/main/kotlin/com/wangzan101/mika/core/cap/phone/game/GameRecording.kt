package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

const val GAME_RECORDING_MAX_MS = 120_000L
const val GAME_RECORDING_MAX_EVENTS = 6000

@Serializable data class GameRecording(
    val id: String, val profileId: String, val name: String, val packageName: String,
    val width: Int, val height: Int, val rotation: Int, val createdAtMs: Long,
    val timeline: GameTimeline, val startingState: String = "", val layout: GameReplayLayout? = null,
) {
    val durationMs get() = timeline.events.last().atMs
    fun validate() {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,80}")) && profileId.matches(Regex("[A-Za-z0-9_-]{1,80}"))) { "recording_id" }
        require(name.isNotBlank() && name.length <= 80 && name.none(Char::isISOControl)) { "recording_name" }
        require(startingState.length <= 500 && startingState.none(Char::isISOControl)) { "starting_state" }
        require(com.wangzan101.mika.core.tool.PACKAGE_NAME_RE.matches(packageName)) { "package" }
        require(width in 2..8192 && height in 2..8192 && rotation in 0..3 && createdAtMs > 0) { "geometry" }
        layout?.validate(width, height)
        timeline.frames(GAME_RECORDING_MAX_MS, GAME_RECORDING_MAX_EVENTS)
    }
    fun matches(profile: GameProfile, w: Int, h: Int, r: Int) =
        profileId == profile.id && packageName == profile.packageName && width == w && height == h && rotation == r &&
            (w > h) == profile.landscape

    // Stored points already use the upright screen axes. A virtual display can have a different
    // natural rotation from the physical touchscreen; require the same logical pixels, not that rotation.
    fun matchesReplay(profile: GameProfile, w: Int, h: Int) =
        profileId == profile.id && packageName == profile.packageName && width == w && height == h &&
            (w > h) == profile.landscape
}

/** Linux type-B multitouch parser. Only SYN_REPORT commits a complete hardware report. */
class GameTouchRecorder(
    private val minX: Int, private val maxX: Int, private val minY: Int, private val maxY: Int,
    private val rotation: Int, private val excluded: List<Int> = emptyList(),
) {
    private data class Slot(var tracking: Int = -1, var x: Int? = null, var y: Int? = null)
    private data class Active(val tracking: Int, val pointer: Int, val point: GamePoint)
    private val slots = linkedMapOf<Int, Slot>()
    private val active = linkedMapOf<Int, Active>()
    private val ignored = mutableSetOf<Int>()
    private val events = mutableListOf<GameEvent>()
    private var slot = 0
    private var epoch: Long? = null
    private var lastReport = -1L
    init { require(minX < maxX && minY < maxY && rotation in 0..3 && (excluded.isEmpty() || excluded.size == 4)) }
    val eventCount get() = events.size
    val durationMs get() = events.lastOrNull()?.atMs ?: 0

    fun accept(atUs: Long, type: Int, code: Int, value: Int) {
        require(atUs >= 0) { "event_time" }
        if (type == 0 && code == 3) throw IllegalArgumentException("input_dropped")
        if (type == 3) {
            if (code == 0x2f) { require(value in 0..31) { "slot" }; slot = value }
            else {
                val s = slots.getOrPut(slot) { Slot() }
                when (code) {
                    0x39 -> s.tracking = value
                    0x35 -> s.x = value
                    0x36 -> s.y = value
                }
            }
        } else if (type == 0 && code == 0) report(atUs)
    }

    private fun point(s: Slot): GamePoint {
        require(s.x != null && s.y != null) { "position_missing" }
        val x = ((s.x!! - minX).toDouble() / (maxX - minX)).coerceIn(0.0, 1.0)
        val y = ((s.y!! - minY).toDouble() / (maxY - minY)).coerceIn(0.0, 1.0)
        val (u, v) = when (rotation) { 1 -> y to 1 - x; 2 -> 1 - x to 1 - y; 3 -> 1 - y to x; else -> x to y }
        return GamePoint((u * 999).roundToInt(), (v * 999).roundToInt())
    }
    private fun append(t: Long, touch: GameTouch, pointer: Int, point: GamePoint) {
        require(events.size < GAME_RECORDING_MAX_EVENTS - 3) { "event_limit" }
        events += GameEvent(t, touch, pointer, point)
    }
    private fun report(atUs: Long) {
        require(atUs >= lastReport) { "event_order" }; lastReport = atUs
        val t = epoch?.let { (atUs - it) / 1000 } ?: 0
        require(t < GAME_RECORDING_MAX_MS) { "duration_limit" }
        // Release old tracking IDs before adding their replacements; slots may be reused in one report.
        active.toMap().forEach { (id, a) ->
            if (slots[id]?.tracking != a.tracking) {
                append(t, GameTouch.Up, a.pointer, a.point); active.remove(id)
            }
        }
        ignored.removeAll { slots[it]?.tracking == -1 }
        slots.forEach { (id, s) ->
            if (s.tracking < 0 || id in ignored) return@forEach
            val p = point(s)
            val a = active[id]
            if (a == null) {
                if (excluded.size == 4 && p.x in excluded[0]..excluded[2] && p.y in excluded[1]..excluded[3]) {
                    ignored += id; return@forEach
                }
                val pointer = (0..2).firstOrNull { n -> active.values.none { it.pointer == n } }
                    ?: throw IllegalArgumentException("too_many_pointers")
                if (epoch == null) epoch = atUs
                active[id] = Active(s.tracking, pointer, p)
                append(t, GameTouch.Down, pointer, p)
            } else if (a.point != p) {
                append(t, GameTouch.Move, a.pointer, p); active[id] = a.copy(point = p)
            }
        }
    }
    /** Explicit stop releases held fingers; no partial stream is ever saved as a successful recording. */
    fun finish(atUs: Long? = null): GameTimeline {
        val end = maxOf(1L, durationMs, epoch?.let { ((atUs ?: lastReport) - it) / 1000 } ?: 0)
        require(end <= GAME_RECORDING_MAX_MS) { "duration_limit" }
        active.values.forEach { events += GameEvent(end, GameTouch.Up, it.pointer, it.point) }
        active.clear()
        return GameTimeline(events.toList()).also { it.frames(GAME_RECORDING_MAX_MS, GAME_RECORDING_MAX_EVENTS) }
    }

    companion object {
        private val raw = Regex("\\[\\s*(\\d+)\\.(\\d{1,6})\\]\\s+(?:/dev/input/event\\d+:\\s+)?([0-9a-fA-F]{4})\\s+([0-9a-fA-F]{4})\\s+([0-9a-fA-F]{8})")
        fun parseLine(line: String): LongArray? = raw.find(line)?.let { m ->
            longArrayOf(m.groupValues[1].toLong() * 1_000_000 + m.groupValues[2].padEnd(6, '0').toLong(),
                m.groupValues[3].toLong(16), m.groupValues[4].toLong(16), m.groupValues[5].toLong(16).toInt().toLong())
        }
    }
}
