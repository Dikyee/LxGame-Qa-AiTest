package com.wangzan101.mika.cap.phone.game

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.Closeable
import java.util.concurrent.ConcurrentHashMap

/** Settings can stop active game tools without cancelling unrelated tasks or changing saved preferences. */
object GameRunControls {
    private val stops = ConcurrentHashMap<Any, () -> Unit>()
    private val active = MutableStateFlow(0)
    val running = active.asStateFlow()
    @Synchronized fun register(stop: () -> Unit): Closeable {
        val token = Any()
        stops[token] = stop; active.value = stops.size
        return Closeable { synchronized(this) { stops.remove(token); active.value = stops.size } }
    }
    fun stopAll() { stops.values.toList().forEach { it() } }
}
