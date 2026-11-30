package com.wangzan101.mika.core.cap.phone.game

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal data class GameObservedFrame(val frame: GameObservation?, val status: String, val diagnostics: GameObservationDiagnostics)

/** Bounded observation for Jev short-skill mode. Never retries an input or extends a controller lease. */
internal suspend fun awaitGameObservation(environment: GameEnvironment, profile: GameProfile,
    clock: () -> Long, after: Long? = null): GameObservedFrame {
    val started = clock()
    var info = GameObservationDiagnostics(stage = if (after == null) "first_frame" else "new_frame")
    val frame = withTimeoutOrNull(if (after == null) 5000L else 1200L) {
        while (true) {
            if (!environment.valid(profile) || environment.currentProfile(profile.id) != profile)
                return@withTimeoutOrNull GameObservedFrame(null, "target_changed", info.copy(reason = "target_changed"))
            val capture = withTimeoutOrNull(750) { environment.observe(profile) }
            val old = capture != null && (clock() - capture.capturedAtMs !in 0..350 || after?.let { capture.capturedAtMs <= it } == true)
            info = (environment.observationDiagnostics() ?: info).copy(stage = info.stage, attempts = info.attempts + 1,
                missing = info.missing + if (capture == null) 1 else 0, stale = info.stale + if (old) 1 else 0,
                firstFrameWaitMs = (clock() - started).coerceAtLeast(0))
            if (old) info = info.copy(reason = "stale_frame")
            if (capture != null && !old) {
                val status = if ((capture.width > capture.height) != profile.landscape) "orientation_mismatch" else "observed"
                return@withTimeoutOrNull GameObservedFrame(capture.takeIf { status == "observed" }, status,
                    info.copy(reason = "frame_available", framesAccepted = 1))
            }
            delay(profile.observationMs.toLong())
        }
        @Suppress("UNREACHABLE_CODE") null
    }
    return frame ?: GameObservedFrame(null, if (info.stale > 0 && info.missing == 0) "stale_frame" else "frame_unavailable", info)
}
