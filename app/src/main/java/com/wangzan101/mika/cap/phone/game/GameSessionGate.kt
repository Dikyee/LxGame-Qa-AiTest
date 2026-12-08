package com.wangzan101.mika.cap.phone.game

/** Shared by settings recordings, ordinary game actions and a test's nested actions. */
internal object GameSessionGate {
    private var owner: Any? = null
    private var depth = 0
    @Synchronized fun acquire(token: Any): Boolean {
        if (owner != null && owner !== token) return false
        owner = token; depth++; return true
    }
    @Synchronized fun release(token: Any) {
        if (owner === token && --depth == 0) owner = null
    }
    @Synchronized fun owns(token: Any?) = token != null && owner === token
}
