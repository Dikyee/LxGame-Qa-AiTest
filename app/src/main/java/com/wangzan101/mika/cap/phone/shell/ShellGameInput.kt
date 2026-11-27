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

/** One owner per helper-owned display. The stream never crosses into the user's main display. */
internal class ShellGameInput(
    private val targetValid: (Int, Int, String, Int, Int, Int) -> Boolean,
    private val inject: (MotionEvent, Int) -> Boolean,
) {
    private class Session(val owner: IBinder, val cancelled: AtomicBoolean = AtomicBoolean())
    private val sessions = ConcurrentHashMap<Int, Session>()
    // Cancellation may arrive before the worker's execute transaction. Tokens are one-use and bounded.
    private val cancelledOwners = linkedMapOf<IBinder, Long>()

    fun busy(display: Int) = sessions.containsKey(display)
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

    fun execute(display: Int, task: Int, pkg: String, width: Int, height: Int, rotation: Int,
                encoded: String, owner: IBinder): Bundle {
        fun reply(r: GameInputResult) = Bundle().apply {
            putString("status", r.status); putInt("eventsSent", r.eventsSent)
            putLong("maxLateMs", r.maxLateMs); putBoolean("released", r.released)
        }
        if (encoded.length > 65536 || width !in 2..8192 || height !in 2..8192 || rotation !in 0..3)
            return reply(GameInputResult("invalid_timeline"))
        val timeline = runCatching { Json.decodeFromString<GameTimeline>(encoded).also { it.frames() } }.getOrNull()
            ?: return reply(GameInputResult("invalid_timeline"))
        if (!targetValid(display, task, pkg, width, height, rotation)) return reply(GameInputResult("target_changed"))
        val session = Session(owner)
        if (sessions.putIfAbsent(display, session) != null) return reply(GameInputResult("busy"))
        val died = IBinder.DeathRecipient { session.cancelled.set(true) }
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
                })
            return reply(result)
        } catch (_: Exception) { return reply(GameInputResult("cancelled")) }
        finally {
            runCatching { owner.unlinkToDeath(died, 0) }
            sessions.remove(display, session)
        }
    }
}
