package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.Serializable

@Serializable enum class GameTouch { Down, Move, Up }
@Serializable data class GameEvent(val atMs: Long, val touch: GameTouch, val pointer: Int, val point: GamePoint)
@Serializable data class GameTimeline(val events: List<GameEvent>) {
    /** Validate the entire stream before sending its first DOWN. Every frame contains ALL active fingers. */
    fun frames(maxDurationMs: Long = 5000, maxEvents: Int = 512): List<GameTouchFrame> {
        require(events.size in 2..maxEvents && events.first().atMs == 0L) { "event_count" }
        require(events.last().atMs in 1..maxDurationMs) { "timeline_duration" }
        val active = linkedMapOf<Int, GamePoint>()
        var previous = -1L
        return events.map { e ->
            require(e.atMs >= previous && e.atMs >= 0) { "event_order" }; previous = e.atMs
            require(e.pointer in 0..2) { "pointer_id" }; e.point.validate()
            when (e.touch) {
                GameTouch.Down -> { require(e.pointer !in active) { "duplicate_down" }; active[e.pointer] = e.point }
                GameTouch.Move, GameTouch.Up -> { require(e.pointer in active) { "missing_down" }; active[e.pointer] = e.point }
            }
            val frame = GameTouchFrame(e.atMs, e.touch, active.keys.indexOf(e.pointer), active.map { GameFinger(it.key, it.value) })
            if (e.touch == GameTouch.Up) active.remove(e.pointer)
            frame
        }.also { require(active.isEmpty()) { "unreleased_pointer" } }
    }
}

data class GameFinger(val id: Int, val point: GamePoint)
data class GameTouchFrame(val atMs: Long, val touch: GameTouch, val actionIndex: Int, val fingers: List<GameFinger>)
@Serializable data class GameInputResult(val status: String, val eventsSent: Int = 0, val maxLateMs: Long = 0,
                                       val released: Boolean = true, val sequence: Long = 0,
                                       val replay: GameReplayReport? = null,
                                       val queuedAtMs: Long? = null, val consumedAtMs: Long? = null,
                                       val inputAtMs: Long? = null)

/** Clock and sink are injectable: the privileged helper runs this without coroutine scheduling or model latency. */
object GameTimelineRunner {
    fun run(timeline: GameTimeline, clock: () -> Long, sleep: (Long) -> Unit,
            valid: () -> Boolean, cancelled: () -> Boolean,
            send: (GameTouchFrame, Long) -> Boolean, release: (List<GameFinger>, Long) -> Boolean,
            maxDurationMs: Long = 5000, maxEvents: Int = 512,
            progress: (GameInputResult) -> Unit = {}): GameInputResult {
        val frames = timeline.frames(maxDurationMs, maxEvents)
        val start = clock()
        var down = start
        var active = emptyList<GameFinger>()
        var sent = 0
        var late = 0L
        var status = "injected"
        var released = true
        var lastProgress = Long.MIN_VALUE
        fun publish(force: Boolean = false) {
            val now = clock()
            if (force || lastProgress == Long.MIN_VALUE || now - lastProgress >= 100) {
                lastProgress = now
                progress(GameInputResult("running", sent, late, active.isEmpty()))
            }
        }
        try {
            for (frame in frames) {
                while (clock() < start + frame.atMs) {
                    if (cancelled()) { status = "cancelled"; break }
                    if (!valid()) { status = "target_changed"; break }
                    publish()
                    sleep(minOf(16L, start + frame.atMs - clock()).coerceAtLeast(1))
                }
                if (status != "injected") break
                if (cancelled()) { status = "cancelled"; break }
                if (!valid()) { status = "target_changed"; break }
                late = maxOf(late, clock() - start - frame.atMs)
                if (late > 120) { status = "timing_overrun"; break }
                if (active.isEmpty()) down = clock()
                // Include even an uncertain DOWN/UP in cleanup if injection fails.
                active = frame.fingers
                if (!send(frame, down)) { status = "input_failed"; break }
                sent++
                if (frame.touch == GameTouch.Up) active = frame.fingers.filterIndexed { i, _ -> i != frame.actionIndex }
                publish(force = true)
            }
        } catch (_: Exception) { status = "input_failed" }
        finally {
            if (active.isNotEmpty()) released = runCatching { release(active, down) }.getOrDefault(false)
        }
        return GameInputResult(status, sent, late, released)
    }
}
