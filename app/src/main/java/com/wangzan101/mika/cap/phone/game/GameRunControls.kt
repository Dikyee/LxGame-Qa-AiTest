package com.wangzan101.mika.cap.phone.game

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap

/** Settings can stop active game tools without cancelling unrelated tasks or changing saved preferences. */
object GameRunControls {
    private val stops = ConcurrentHashMap<Any, () -> Unit>()
    private val active = MutableStateFlow(0)
    private val latch = MutableStateFlow(false)
    val running = active.asStateFlow()
    val paused = latch.asStateFlow()
    @Synchronized fun register(stop: () -> Unit): Closeable? {
        if (latch.value) return null
        val token = Any()
        stops[token] = stop; active.value = stops.size
        return Closeable { synchronized(this) { stops.remove(token); active.value = stops.size } }
    }
    fun stopAll() {
        val callbacks = synchronized(this) { latch.value = true; stops.values.toList() }
        // One broken run must not prevent the other registered controls from releasing their touches.
        callbacks.forEach { runCatching { it() } }
    }
    /** Only an explicit Settings action re-arms game control; models cannot clear the stop latch. */
    @Synchronized fun resume(): Boolean {
        if (stops.isNotEmpty()) return false
        latch.value = false
        return true
    }
}
