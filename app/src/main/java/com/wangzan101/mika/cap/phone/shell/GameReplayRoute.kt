package com.wangzan101.mika.cap.phone.shell

/** Saved recordings are scoped to the app's Android user and a helper-owned virtual screen. */
internal object GameReplayRoute {
    fun denial(displayId: Int, owned: Boolean, taskUser: Int, appUser: Int): String? = when {
        displayId <= 0 || !owned -> "virtual_display_required"
        taskUser < 0 || taskUser != appUser -> "target_changed"
        else -> null
    }
}
