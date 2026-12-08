package com.wangzan101.mika.cap.phone.shell

import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import com.wangzan101.mika.core.cap.phone.game.*
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/** One owner per display, with target and injection policy supplied by the caller. Virtual and main-screen routes use separate instances. */
internal class ShellGameInput(
    private val targetValid: (Int, Int, String, Int, Int, Int) -> Boolean,
    private val inject: (MotionEvent, Int) -> Boolean,
) {
    private class Session(val owner: IBinder, val cancelled: AtomicBoolean = AtomicBoolean(),
                          val mailbox: GameControlMailbox? = null) {
        @Volatile var state = GameInputResult("running")
        val changed = Object()
    }
    private val sessions = ConcurrentHashMap<Int, Session>()
    private val completed = linkedMapOf<IBinder, Pair<Long, GameInputResult>>()
    // Cancellation may arrive before the worker's execute transaction. Tokens are one-use and bounded.
    private val cancelledOwners = linkedMapOf<IBinder, Long>()

    fun busy(display: Int) = sessions.containsKey(display)
    fun busy() = sessions.isNotEmpty()
    fun cancelDisplay(display: Int) { sessions[display]?.cancelled?.set(true) }
    fun cancelAll() { sessions.values.forEach { it.cancelled.set(true) } }
    fun cancel(owner: IBinder) {
        synchronized(cancelledOwners) {
            prune()
            cancelledOwners[owner] = SystemClock.elapsedRealtime()
            if (cancelledOwners.size > 128) cancelledOwners.remove(cancelledOwners.keys.first())
        }
        sessions.values.filter { it.owner == owner }.forEach { it.cancelled.set(true) }
    }
    private fun prune() { cancelledOwners.entries.removeAll { SystemClock.elapsedRealtime() - it.value > 60000 } }

    private fun reply(r: GameInputResult) = Bundle().apply {
        putString("status", r.status); putInt("eventsSent", r.eventsSent); putLong("maxLateMs", r.maxLateMs)
        putBoolean("released", r.released); putLong("sequence", r.sequence)
        r.queuedAtMs?.let { putLong("queuedAtMs", it) }
        r.consumedAtMs?.let { putLong("consumedAtMs", it) }
        r.inputAtMs?.let { putLong("inputAtMs", it) }
    }

    fun updateControl(owner: IBinder, encoded: String): Bundle {
        if (encoded.length > 4096) return reply(GameInputResult("invalid_command"))
        val command = runCatching { Json.decodeFromString<GameControlCommand>(encoded) }.getOrNull()
            ?: return reply(GameInputResult("invalid_command"))
        val session = sessions.values.find { it.owner == owner && it.mailbox != null }
            ?: return controlState(owner)
        if (session.cancelled.get() || !owner.isBinderAlive) return reply(GameInputResult("cancelled", released = false))
        return reply(session.state.copy(status = session.mailbox!!.offer(command), queuedAtMs = System.nanoTime() / 1_000_000))
    }

    fun awaitControl(owner: IBinder, sequence: Long, timeoutMs: Int): Bundle {
        if (sequence <= 0 || timeoutMs !in 1..350) return reply(GameInputResult("invalid_command"))
        val session = sessions.values.find { it.owner == owner && it.mailbox != null } ?: return controlState(owner)
        val deadline = System.nanoTime() / 1_000_000 + timeoutMs
        synchronized(session.changed) {
            while (true) {
                val state = session.state
                val now = System.nanoTime() / 1_000_000
                if (state.status != "running") return reply(state)
                if (state.sequence >= sequence && (state.inputAtMs != null ||
                        state.consumedAtMs?.let { now - it >= GameControlRunner.TICK_MS } == true)) return reply(state)
                val remaining = deadline - now
                if (remaining <= 0) return reply(state.copy(status = "input_ack_timeout"))
                session.changed.wait(remaining)
            }
        }
    }

    fun controlState(owner: IBinder): Bundle {
        sessions.values.find { it.owner == owner && it.mailbox != null }?.let { return reply(it.state) }
        synchronized(completed) {
            completed.entries.removeAll { SystemClock.elapsedRealtime() - it.value.first > 60000 }
            return reply(completed[owner]?.second ?: GameInputResult("control_unavailable"))
        }
    }

    fun playbackState(owner: IBinder): Bundle {
        sessions.values.find { it.owner == owner && it.mailbox == null }?.let { return reply(it.state) }
        synchronized(completed) {
            completed.entries.removeAll { SystemClock.elapsedRealtime() - it.value.first > 60000 }
            return reply(completed[owner]?.second ?: GameInputResult("playback_pending"))
        }
    }

    fun executeControl(display: Int, task: Int, pkg: String, width: Int, height: Int, rotation: Int,
                       encoded: String, owner: IBinder): Bundle {
        if (encoded.length > 16384 || width !in 2..8192 || height !in 2..8192 || rotation !in 0..3)
            return reply(GameInputResult("invalid_configuration"))
        val spec = runCatching { Json.decodeFromString<GameControlSpec>(encoded).also { it.validate(width, height) } }.getOrNull()
            ?: return reply(GameInputResult("invalid_configuration"))
        if (pkg != spec.profile.packageName || !targetValid(display, task, pkg, width, height, rotation))
            return reply(GameInputResult("target_changed"))
        val clock = { System.nanoTime() / 1_000_000 }
        val session = Session(owner, mailbox = GameControlMailbox(spec, clock))
        if (sessions.putIfAbsent(display, session) != null) return reply(GameInputResult("busy"))
        val died = IBinder.DeathRecipient { session.cancelled.set(true) }
        var result = GameInputResult("cancelled")
        try {
            owner.linkToDeath(died, 0)
            synchronized(cancelledOwners) { prune(); if (owner in cancelledOwners) session.cancelled.set(true) }
            var checkedAt = Long.MIN_VALUE
            var isValid = true
            fun valid(): Boolean {
                val now = clock()
                if (checkedAt == Long.MIN_VALUE || now - checkedAt >= 80) {
                    checkedAt = now
                    isValid = targetValid(display, task, pkg, width, height, rotation)
                }
                return isValid
            }
            var gestureDown = Long.MIN_VALUE
            var eventDown = 0L
            fun send(fingers: List<GameFinger>, action: Int, down: Long): Boolean {
                val props = fingers.map { MotionEvent.PointerProperties().apply { id = it.id; toolType = MotionEvent.TOOL_TYPE_FINGER } }.toTypedArray()
                val coords = fingers.map { finger -> MotionEvent.PointerCoords().apply {
                    x = (finger.point.x * (width - 1) / 999.0).roundToInt().toFloat()
                    y = (finger.point.y * (height - 1) / 999.0).roundToInt().toFloat(); pressure = 1f; size = 1f
                } }.toTypedArray()
                // Both clocks are Android monotonic uptime; MotionEvent times must use uptimeMillis.
                val eventNow = SystemClock.uptimeMillis()
                if (gestureDown != down) {
                    gestureDown = down
                    eventDown = eventNow - (clock() - down).coerceAtLeast(0)
                }
                val event = MotionEvent.obtain(eventDown, eventNow, action, fingers.size, props, coords,
                    0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
                return try { inject(event, display) } finally { event.recycle() }
            }
            result = GameControlRunner.run(session.mailbox!!, width, height, clock, SystemClock::sleep, ::valid,
                cancelled = { session.cancelled.get() || !owner.isBinderAlive }, send = { frame, down ->
                    val action = when (frame.touch) {
                        GameTouch.Down -> if (frame.fingers.size == 1) MotionEvent.ACTION_DOWN else
                            MotionEvent.ACTION_POINTER_DOWN or (frame.actionIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                        GameTouch.Move -> MotionEvent.ACTION_MOVE
                        GameTouch.Up -> if (frame.fingers.size == 1) MotionEvent.ACTION_UP else
                            MotionEvent.ACTION_POINTER_UP or (frame.actionIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                    }
                    send(frame.fingers, action, down)
                }, release = { fingers, down ->
                    send(fingers, MotionEvent.ACTION_CANCEL, down) || send(fingers, MotionEvent.ACTION_CANCEL, down)
                }, progress = { synchronized(session.changed) { session.state = it; session.changed.notifyAll() } })
        } catch (_: Exception) { result = GameInputResult("cancelled") }
        finally {
            session.mailbox?.close()
            synchronized(session.changed) { session.state = result; session.changed.notifyAll() }
            runCatching { owner.unlinkToDeath(died, 0) }
            synchronized(completed) {
                completed[owner] = SystemClock.elapsedRealtime() to result
                if (completed.size > 128) completed.remove(completed.keys.first())
            }
            sessions.remove(display, session)
        }
        return reply(result)
    }

    fun execute(display: Int, task: Int, pkg: String, width: Int, height: Int, rotation: Int,
                encoded: String, owner: IBinder, recording: Boolean = false): Bundle {
        fun reply(r: GameInputResult) = Bundle().apply {
            putString("status", r.status); putInt("eventsSent", r.eventsSent)
            putLong("maxLateMs", r.maxLateMs); putBoolean("released", r.released)
        }
        val maxDuration = if (recording) GAME_RECORDING_MAX_MS else 5000L
        val maxEvents = if (recording) GAME_RECORDING_MAX_EVENTS else 512
        if (encoded.length > (if (recording) 480000 else 65536) || width !in 2..8192 || height !in 2..8192 || rotation !in 0..3)
            return reply(GameInputResult("invalid_timeline"))
        val timeline = runCatching { Json.decodeFromString<GameTimeline>(encoded).also { it.frames(maxDuration, maxEvents) } }.getOrNull()
            ?: return reply(GameInputResult("invalid_timeline"))
        if (!targetValid(display, task, pkg, width, height, rotation)) return reply(GameInputResult("target_changed"))
        val session = Session(owner)
        if (sessions.putIfAbsent(display, session) != null) return reply(GameInputResult("busy"))
        val died = IBinder.DeathRecipient { session.cancelled.set(true) }
        var finalResult = GameInputResult("cancelled")
        try {
            owner.linkToDeath(died, 0)
            synchronized(cancelledOwners) { prune(); if (owner in cancelledOwners) session.cancelled.set(true) }
            var checkedAt = Long.MIN_VALUE
            var valid = true
            fun target(): Boolean {
                val now = SystemClock.uptimeMillis()
                if (checkedAt == Long.MIN_VALUE || now - checkedAt >= 80) {
                    checkedAt = now
                    valid = targetValid(display, task, pkg, width, height, rotation)
                }
                return valid
            }
            fun event(fingers: List<GameFinger>, action: Int, down: Long): MotionEvent {
                val props = fingers.map { f -> MotionEvent.PointerProperties().apply { id = f.id; toolType = MotionEvent.TOOL_TYPE_FINGER } }.toTypedArray()
                val coords = fingers.map { f -> MotionEvent.PointerCoords().apply {
                    x = (f.point.x * (width - 1) / 999.0).roundToInt().toFloat()
                    y = (f.point.y * (height - 1) / 999.0).roundToInt().toFloat()
                    pressure = 1f; size = 1f
                } }.toTypedArray()
                return MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, fingers.size, props, coords,
                    0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
            }
            fun send(fingers: List<GameFinger>, action: Int, down: Long): Boolean {
                val e = event(fingers, action, down)
                return try { inject(e, display) } finally { e.recycle() }
            }
            val result = GameTimelineRunner.run(timeline, SystemClock::uptimeMillis, SystemClock::sleep,
                ::target, { session.cancelled.get() || !owner.isBinderAlive },
                send = { frame, down ->
                    val action = when (frame.touch) {
                        GameTouch.Down -> if (frame.fingers.size == 1) MotionEvent.ACTION_DOWN else
                            MotionEvent.ACTION_POINTER_DOWN or (frame.actionIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                        GameTouch.Move -> MotionEvent.ACTION_MOVE
                        GameTouch.Up -> if (frame.fingers.size == 1) MotionEvent.ACTION_UP else
                            MotionEvent.ACTION_POINTER_UP or (frame.actionIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
                    }
                    send(frame.fingers, action, down)
                }, release = { fingers, down ->
                    // CANCEL is valid even if the original task moved away; it releases this display's old gesture.
                    send(fingers, MotionEvent.ACTION_CANCEL, down) || send(fingers, MotionEvent.ACTION_CANCEL, down)
                }, maxDurationMs = maxDuration, maxEvents = maxEvents, progress = { session.state = it })
            finalResult = result
            return reply(result)
        } catch (_: Exception) { return reply(finalResult) }
        finally {
            runCatching { owner.unlinkToDeath(died, 0) }
            synchronized(completed) {
                completed[owner] = SystemClock.elapsedRealtime() to finalResult
                if (completed.size > 128) completed.remove(completed.keys.first())
            }
            sessions.remove(display, session)
        }
    }
}
