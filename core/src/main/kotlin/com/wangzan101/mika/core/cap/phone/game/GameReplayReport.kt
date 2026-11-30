package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.Serializable

/** Task app bounds, not a claim to detect letterboxing inside a game's rendered surface. */
@Serializable data class GameViewport(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    fun validate(width: Int, height: Int) {
        require(left >= 0 && top >= 0 && right in (left + 1)..width && bottom in (top + 1)..height) { "viewport" }
    }
}

@Serializable data class GameReplayLayout(
    val densityDpi: Int? = null,
    val appBounds: GameViewport? = null,
    val gameVersionCode: Long? = null,
    val controlLayout: String = "",
) {
    fun validate(width: Int, height: Int) {
        require(densityDpi == null || densityDpi in 72..1600) { "density" }
        require(gameVersionCode == null || gameVersionCode >= 0) { "game_version" }
        require(controlLayout.length <= 80 && controlLayout.none(Char::isISOControl)) { "control_layout" }
        appBounds?.validate(width, height)
    }
    /** Dimensions remain strict; unavailable optional metadata needs explicit preparation, not stretching. */
    fun compare(current: GameReplayLayout?): GameLayoutCheck {
        val errors = buildList {
            if (densityDpi != null && current?.densityDpi != null && densityDpi != current.densityDpi) add("density_mismatch")
            if (appBounds != null && current?.appBounds != null && appBounds != current.appBounds) add("viewport_mismatch")
        }
        val warnings = buildList {
            if (densityDpi == null || current?.densityDpi == null) add("density_unknown")
            if (appBounds == null || current?.appBounds == null) add("viewport_unknown")
            if (gameVersionCode == null || current?.gameVersionCode == null) add("game_version_unknown")
            else if (gameVersionCode != current.gameVersionCode) add("game_version_changed")
        }
        return GameLayoutCheck(errors, warnings)
    }
}

data class GameLayoutCheck(val errors: List<String> = emptyList(), val warnings: List<String> = emptyList())

@Serializable data class GameReplayReport(
    val sessionId: String,
    val profileId: String,
    val recordingId: String,
    val startedAtMs: Long,
    val status: String,
    val repeatsRequested: Int,
    val repeatsCompleted: Int = 0,
    val actionElapsedMs: Long = 0,
    val totalActionMs: Long = 0,
    val eventsSent: Int = 0,
    val eventsExpected: Int = 0,
    val maxLateMs: Long = 0,
    val released: Boolean = true,
    val displayId: Int = -1,
    val taskId: Int = -1,
    val layoutWarnings: List<String> = emptyList(),
    val userOutcome: String = "unverified",
) {
    fun validate() {
        require(listOf(sessionId, profileId, recordingId).all { it.matches(Regex("[A-Za-z0-9_-]{1,80}")) })
        require(startedAtMs > 0 && status.matches(Regex("[a-z_]{1,80}")))
        require(repeatsRequested in 1..10 && repeatsCompleted in 0..repeatsRequested)
        require(totalActionMs in 0..GAME_RECORDING_MAX_MS && actionElapsedMs in 0..totalActionMs)
        require(eventsExpected in 0..(GAME_RECORDING_MAX_EVENTS * 10) && eventsSent in 0..eventsExpected && maxLateMs >= 0)
        require(layoutWarnings.size <= 8 && layoutWarnings.all { it.matches(Regex("[a-z_]{1,80}")) })
        require(userOutcome in setOf("unverified", "success", "failure"))
    }
}
