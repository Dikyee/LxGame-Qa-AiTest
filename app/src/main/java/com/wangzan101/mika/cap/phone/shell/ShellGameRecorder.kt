package com.wangzan101.mika.cap.phone.shell

import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import com.wangzan101.mika.core.cap.phone.game.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Opt-in, bounded read-only capture of one physical touchscreen; never capture keys or other devices. */
internal class ShellGameRecorder(private val valid: (String, Int, Int, Int) -> Boolean) {
    private class Session(val owner: IBinder, val pkg: String, val width: Int, val height: Int, val rotation: Int,
                          val process: Process, val parser: GameTouchRecorder) {
        @Volatile var status = "recording"
        var hardwareUs = 0L
        var receivedNs = 0L
        val started = SystemClock.elapsedRealtime()
        var death: IBinder.DeathRecipient? = null
    }
    private val sessions = ConcurrentHashMap<IBinder, Session>()
    private val io = Executors.newCachedThreadPool()
    private val monitor = Executors.newSingleThreadScheduledExecutor().apply {
        scheduleAtFixedRate({ sessions.values.forEach { s ->
            if (s.status == "recording") {
                val reason = when {
                    !s.owner.isBinderAlive -> "cancelled"
                    SystemClock.elapsedRealtime() - s.started >= GAME_RECORDING_MAX_MS - 1000 -> "duration_limit"
                    !valid(s.pkg, s.width, s.height, s.rotation) -> "target_changed"
                    else -> null
                }
                if (reason != null) abort(s, reason)
            }
        } }, 100, 100, TimeUnit.MILLISECONDS)
    }
    private fun result(status: String) = Bundle().apply { putString("status", status) }
    private fun device(): GameTouchDeviceInfo? {
        val process = ProcessBuilder("/system/bin/getevent", "-lp").redirectErrorStream(true).start()
        val read = io.submit<String> { process.inputStream.bufferedReader().use { reader ->
            val output = StringBuilder()
            val buffer = CharArray(4096)
            while (true) {
                val count = reader.read(buffer)
                if (count < 0) break
                require(output.length + count <= 131072) { "device_catalog_limit" }
                output.append(buffer, 0, count)
            }
            output.toString()
        } }
        val text = try { read.get(3, TimeUnit.SECONDS) } finally { process.destroy(); read.cancel(true) }
        return GameTouchDeviceInfo.fromGetevent(text)
    }
    @Synchronized fun start(pkg: String, width: Int, height: Int, rotation: Int, excluded: IntArray, owner: IBinder): Bundle {
        if (sessions.isNotEmpty()) return result("busy")
        if (!valid(pkg, width, height, rotation) || excluded.size != 4 || excluded.any { it !in 0..999 }) return result("target_changed")
        val device = try { device() } catch (_: Exception) { return result("recording_permission_denied") }
            ?: return result("touchscreen_unsupported")
        val process = try { ProcessBuilder("/system/bin/getevent", "-t", device.path).redirectErrorStream(true).start() }
            catch (_: Exception) { return result("recording_permission_denied") }
        val s = Session(owner, pkg, width, height, rotation, process,
            GameTouchRecorder(device.minX, device.maxX, device.minY, device.maxY, rotation, excluded.toList()))
        sessions[owner] = s
        val death = IBinder.DeathRecipient { abort(s, "cancelled"); sessions.remove(owner) }
        s.death = death
        try { owner.linkToDeath(death, 0) } catch (_: Exception) { abort(s, "cancelled"); sessions.remove(owner); return result("cancelled") }
        io.execute {
            try {
                process.inputStream.bufferedReader().useLines { lines -> lines.forEach { line ->
                    if (s.status != "recording") return@forEach
                    val event = GameTouchRecorder.parseLine(line)
                    if (event != null) synchronized(s) {
                        if (s.status == "recording") {
                            s.parser.accept(event[0], event[1].toInt(), event[2].toInt(), event[3].toInt())
                            s.hardwareUs = event[0]; s.receivedNs = System.nanoTime()
                        }
                    }
                    else if (line.contains("Permission denied", true) || line.contains("could not open", true)) abort(s, "recording_permission_denied")
                } }
                if (s.status == "recording") abort(s, "input_stream_closed")
            } catch (e: IllegalArgumentException) { abort(s, e.message ?: "input_invalid") }
            catch (_: Exception) { if (s.status == "recording") abort(s, "input_stream_closed") }
        }
        return result("recording")
    }
    fun state(owner: IBinder): Bundle {
        val s = sessions[owner] ?: return result("recording_unavailable")
        return synchronized(s) { result(s.status).apply { putInt("events", s.parser.eventCount); putLong("elapsedMs", SystemClock.elapsedRealtime() - s.started) } }
    }
    private fun abort(s: Session, reason: String) {
        synchronized(s) { if (s.status == "recording") s.status = reason }
        s.process.destroy()
    }
    fun stop(owner: IBinder, save: Boolean): Bundle {
        val s = sessions[owner] ?: return result("recording_unavailable")
        synchronized(s) {
            val previous = s.status
            s.status = "cancelled"; s.process.destroy()
            sessions.remove(owner)
            s.death?.let { runCatching { owner.unlinkToDeath(it, 0) } }
            if (!save) return result("cancelled")
            if (previous != "recording") return result(previous)
            if (!valid(s.pkg, s.width, s.height, s.rotation)) return result("target_changed")
            return try {
                val end = s.hardwareUs + ((System.nanoTime() - s.receivedNs) / 1000).coerceAtLeast(0)
                val timeline = s.parser.finish(end)
                val encoded = Json.encodeToString(timeline)
                if (encoded.length > 480000) result("event_limit") else result("recording_complete").apply { putString("timeline", encoded) }
            } catch (e: IllegalArgumentException) { result(if (s.parser.eventCount == 0) "recording_empty" else e.message ?: "input_invalid") }
        }
    }
    fun busy() = sessions.isNotEmpty()
    fun cancelAll() { sessions.keys.toList().forEach { stop(it, false) } }
}
