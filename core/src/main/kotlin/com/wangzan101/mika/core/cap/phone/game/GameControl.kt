package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** The helper receives calibrated geometry once. Updates contain intent, never arbitrary coordinates. */
@Serializable data class GameControlSpec(val sessionId: String, val profile: GameProfile, val budgetMs: Int) {
    fun validate(width: Int, height: Int) {
        require(sessionId.matches(Regex("[A-Za-z0-9_-]{1,80}"))) { "session" }
        profile.validate()
        require(profile.realtime && profile.useJev && budgetMs in 1000..60000) { "control_config" }
        GameDirection.entries.forEach { GamePlanner.joystickPoint(profile, it, width, height) }
    }
}

@Serializable data class GameControlCommand(
    val sessionId: String, val sequence: Long, val capturedAtMs: Long,
    val issuedAtMs: Long, val expiresAtMs: Long,
    val direction: GameDirection? = null, val jump: Boolean = false, val attack: Boolean = false,
)

interface GameControlChannel {
    suspend fun update(command: GameControlCommand): GameInputResult
    suspend fun state(): GameInputResult
    suspend fun close(): GameInputResult
}

/** One-slot mailbox: no growing queue, no duplicate pulse and no renewal from the local tick loop. */
class GameControlMailbox(val spec: GameControlSpec, private val clock: () -> Long) {
    private var latest: GameControlCommand? = null
    private var highest = 0L
    private var closed = false
    @Synchronized fun offer(command: GameControlCommand): String {
        if (closed) return "control_closed"
        if (command.sessionId != spec.sessionId) return "wrong_session"
        if (command.sequence <= highest || command.sequence <= 0) return "superseded_command"
        val now = clock()
        if (command.capturedAtMs < 0 || command.capturedAtMs > command.issuedAtMs || command.issuedAtMs > now ||
            command.expiresAtMs <= now || command.expiresAtMs <= command.issuedAtMs ||
            command.expiresAtMs - command.issuedAtMs > spec.profile.controlLeaseMs ||
            command.expiresAtMs - command.capturedAtMs > spec.profile.decisionMs) return "stale_command"
        if (command.jump && spec.profile.jump == null || command.attack && spec.profile.attack == null) return "uncalibrated_button"
        highest = command.sequence
        latest = command
        return "control_queued"
    }
    @Synchronized fun take(): GameControlCommand? = latest.also { latest = null }
    @Synchronized fun close() { closed = true; latest = null }
}

/** Runs inside the helper without coroutine or network scheduling. The helper owns lease expiry. */
object GameControlRunner {
    const val TICK_MS = 16L
    const val TURN_MS = 80L
    fun run(mailbox: GameControlMailbox, width: Int, height: Int,
            clock: () -> Long, sleep: (Long) -> Unit, valid: () -> Boolean, cancelled: () -> Boolean,
            send: (GameTouchFrame, Long) -> Boolean, release: (List<GameFinger>, Long) -> Boolean,
            progress: (GameInputResult) -> Unit = {}): GameInputResult {
        val spec = mailbox.spec
        spec.validate(width, height)
        val profile = spec.profile
        val start = clock()
        var nextTick = start
        var down = start
        var expiry = start + minOf(profile.controlLeaseMs, spec.budgetMs)
        var active = linkedMapOf<Int, GamePoint>()
        val buttonUntil = mutableMapOf<Int, Long>()
        val buttonLast = mutableMapOf<Int, Long>()
        var from = profile.joystick
        var destination = profile.joystick
        var blendAt = start
        var direction: GameDirection? = null
        var sent = 0
        var late = 0L
        var status = "running"
        var released = true
        var sequence = 0L
        fun fingers() = active.map { GameFinger(it.key, it.value) }
        fun emit(id: Int, touch: GameTouch, point: GamePoint): Boolean {
            if (status != "running") return false
            if (cancelled()) { status = "cancelled"; return false }
            if (!valid()) { status = "target_changed"; return false }
            // Target checks can involve a slow system Binder. Never act on the clock read before it.
            val checked = clock()
            late = maxOf(late, checked - nextTick)
            if (checked - start >= spec.budgetMs) { status = "budget_exhausted"; return false }
            if (checked >= expiry) { status = "control_expired"; return false }
            if (late > 120) { status = "timing_overrun"; return false }
            if (touch == GameTouch.Down && active.isEmpty()) down = clock()
            active[id] = point // Also track uncertain input for CANCEL on a rejected injection.
            val frame = GameTouchFrame(clock() - start, touch, active.keys.indexOf(id), fingers())
            if (!send(frame, down)) { status = "input_failed"; return false }
            sent++
            if (touch == GameTouch.Up) active.remove(id)
            return true
        }
        fun button(id: Int, point: GamePoint?, requested: Boolean, now: Long) {
            if (!requested || point == null || id in active) return
            if (buttonLast[id]?.let { now - it < maxOf(profile.buttonCooldownMs, profile.buttonMs) } == true) return
            if (emit(id, GameTouch.Down, point)) {
                buttonUntil[id] = now + profile.buttonMs
                buttonLast[id] = now
            }
        }
        try {
            while (status == "running") {
                if (cancelled()) { status = "cancelled"; break }
                if (!valid()) { status = "target_changed"; break }
                val now = clock()
                late = maxOf(late, now - nextTick)
                when {
                    cancelled() -> { status = "cancelled"; break }
                    now - start >= spec.budgetMs -> { status = "budget_exhausted"; break }
                    late > 120 -> { status = "timing_overrun"; break }
                }
                // A command arriving after the previous lease ended cannot resurrect this gesture.
                if (now >= expiry) { status = "control_expired"; break }
                for (id in buttonUntil.keys.toList()) if (now >= buttonUntil.getValue(id)) {
                    active[id]?.let { emit(id, GameTouch.Up, it) }
                    buttonUntil.remove(id)
                }
                if (status != "running") break
                mailbox.take()?.let { command ->
                    if (command.expiresAtMs <= now) { status = "stale_command"; return@let }
                    expiry = minOf(command.expiresAtMs, start + spec.budgetMs)
                    if (command.direction == null) {
                        active[0]?.let { emit(0, GameTouch.Up, it) }
                        direction = null
                    } else if (direction != command.direction) {
                        if (0 !in active && !emit(0, GameTouch.Down, profile.joystick)) return@let
                        from = active.getValue(0)
                        destination = GamePlanner.joystickPoint(profile, command.direction, width, height)
                        blendAt = now
                        direction = command.direction
                    }
                    if (status == "running") button(1, profile.jump, command.jump, now)
                    if (status == "running") button(2, profile.attack, command.attack, now)
                    if (status == "running") sequence = command.sequence
                }
                if (status != "running") break
                active[0]?.let { old ->
                    val fraction = ((now - blendAt).toDouble() / TURN_MS).coerceIn(0.0, 1.0)
                    val point = GamePoint((from.x + (destination.x - from.x) * fraction).roundToInt(),
                        (from.y + (destination.y - from.y) * fraction).roundToInt())
                    if (point != old) emit(0, GameTouch.Move, point)
                }
                if (status != "running") break
                progress(GameInputResult("running", sent, late, active.isEmpty(), sequence))
                nextTick += TICK_MS
                if (clock() < nextTick) sleep(nextTick - clock())
            }
        } catch (_: Exception) { status = "input_failed" }
        finally {
            mailbox.close()
            if (active.isNotEmpty()) released = runCatching { release(fingers(), down) }.getOrDefault(false)
        }
        return GameInputResult(status, sent, late, released, sequence)
    }
}
