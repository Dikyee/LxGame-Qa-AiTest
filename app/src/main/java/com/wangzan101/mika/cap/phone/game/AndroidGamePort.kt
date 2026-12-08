package com.wangzan101.mika.cap.phone.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.display.DisplayManager
import android.os.Binder
import android.os.IBinder
import com.wangzan101.mika.cap.phone.a11y.AndroidScreen
import com.wangzan101.mika.core.cap.phone.game.*
import com.wangzan101.mika.core.decision.DecisionProtocol
import com.wangzan101.mika.core.uistate.ScreenPort
import com.wangzan101.mika.core.uistate.ActionResult
import com.wangzan101.mika.settings.DecisionSettings
import com.wangzan101.mika.settings.GameSettings
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlin.coroutines.resume
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

internal class GameTestLease(val token: Any, val valid: suspend () -> Boolean) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<GameTestLease>
}

class AndroidGamePort(
    private val context: Context,
    private val guarded: ScreenPort,
    private val screen: () -> AndroidScreen?,
    private val gateReady: () -> Boolean,
    private val settings: GameSettings = GameSettings.get(context),
) : GamePort, GameEnvironment {
    private val testOwner = AtomicReference<Any?>(null)
    private val testPort by lazy { AndroidGameTesting(context, this, guarded, screen) }
    override fun testing(): GameTestPort = testPort
    internal fun reserveTests(token: Any): Boolean {
        if (!GameSessionGate.acquire(token)) return false
        if (!testOwner.compareAndSet(null, token)) { GameSessionGate.release(token); return false }
        return true
    }
    internal fun endTests(token: Any) { if (testOwner.compareAndSet(token, null)) GameSessionGate.release(token) }
    private suspend fun testConflict(): Boolean = testOwner.get()?.let { currentCoroutineContext()[GameTestLease]?.token !== it } == true
    private val owner = AtomicReference<Pair<AndroidScreen, IBinder>?>(null)
    private val running = AtomicReference<Job?>(null)
    @Volatile private var cleanup: GameInputResult? = null
    @Volatile private var decisionRevision: Long? = null
    @Volatile private var observationInfo = GameObservationDiagnostics()
    private var realtimeSubscription: AutoCloseable? = null
    override fun beginRealtime(profile: GameProfile) {
        realtimeSubscription?.close()
        realtimeSubscription = if (profile.localRealtime) screen()?.display?.current?.realtime(profile.observationMs) else null
    }
    override fun endRealtime() { realtimeSubscription?.close(); realtimeSubscription = null }
    override suspend fun observeRealtime(profile: GameProfile, afterMs: Long): GameObservation? =
        if (!profile.localRealtime) observe(profile) else withContext(Dispatchers.IO) {
        if (!valid(profile)) return@withContext null
        val s = screen() ?: return@withContext null
        val display = s.display.current ?: return@withContext null
        withTimeoutOrNull(650) { display.realtimeFrames.first { it != null && it.timestampNanos / 1_000_000 > afterMs } }
        // valid() also checks the outer guarded port's app-access policy before any pixels escape.
        if (!valid(profile) || screen() !== s) return@withContext null
        val stats = display.captureStats()
        val frame = s.realtimeFrame()
        observationInfo = GameObservationDiagnostics(reason = if (frame == null) "guarded_frame" else "frame_available",
            displayId = s.displayId, taskId = s.target.value?.taskId ?: -1,
            producerFrames = stats.frames, captureErrors = stats.errors, guardPending = s.frameGuardSince != null,
            lastFrameAgeMs = stats.timestampNanos?.let { (System.nanoTime() - it) / 1_000_000 })
        if (frame == null || frame.timestampNanos / 1_000_000 <= afterMs) return@withContext null
        GameObservation(frame.width, frame.height, frame.timestampNanos / 1_000_000, byteArrayOf(),
            frame.pixels, frame.id, frame.readyAtMs, encoder = {
                val p = frame.pixels
                val bitmap = Bitmap.createBitmap(p.rgb, p.width, p.height, Bitmap.Config.ARGB_8888)
                try { ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() }
                finally { bitmap.recycle() }
            })
    }
    override fun observationDiagnostics() = observationInfo
    private val engine = GameAutomation(this, model = {
        DecisionSettings.get(context).takeIf { it.state.value.protocol == DecisionProtocol.SystemOne }?.createModel()
    })
    override fun enabled() = settings.state.value.enabled
    override fun profiles() = settings.state.value.profiles
    override fun recordings(profileId: String) = com.wangzan101.mika.settings.GameRecordingStore.get(context).state.value.recordings
        .filter { it.profileId == profileId && it.packageName == profiles().find { p -> p.id == profileId }?.packageName }
    override fun replayAllowed(profileId: String) = profileId in com.wangzan101.mika.settings.GameRecordingStore.get(context).state.value.replayProjects
    override suspend fun replay(profileId: String, recordingId: String, repeats: Int): GameInputResult {
        if (testConflict()) return GameInputResult("busy")
        val lease = currentCoroutineContext()[GameTestLease]
        val result = GameMacroRuntime.replay(context, profileId, recordingId, repeats, GameReplayHost { r ->
            val p = currentProfile(profileId) ?: throw GameReplayError("profile_unavailable")
            val before = screen()
            if (before?.handedOver() == true) throw GameReplayError("target_changed")
            if (before != null && !gateReady()) throw GameReplayError("target_changed")
            // Opening through the existing guarded task port retains app reservations, audio policy,
            // takeover protection and task cleanup. It may wait briefly for a frame, but does not require one.
            if (before?.target?.value?.packageName != p.packageName || before?.hasDisplay != true) {
                val opened = guarded.openApp(p.packageName, false)
                if (opened is ActionResult.Failed) throw GameReplayError(opened.reason)
            }
            val s = screen() ?: throw GameReplayError("helper_unavailable")
            val t = s.target.value ?: throw GameReplayError("target_changed")
            if (!r.matchesReplay(p, s.screenWidth, s.screenHeight)) throw GameReplayError("layout_mismatch")
            if (!valid(p)) throw GameReplayError("target_changed")
            val width = s.screenWidth; val height = s.screenHeight
            val rotation = context.getSystemService(DisplayManager::class.java).getDisplay(s.displayId)?.rotation
                ?: throw GameReplayError("target_changed")
            val layout = readGameReplayLayout(s.shell, s.displayId, t.taskId, p.packageName)
            GameReplayTarget(s.shell, s.displayId, t.taskId, width, height, rotation, layout) {
                screen() === s && s.target.value == t && s.screenWidth == width && s.screenHeight == height &&
                    context.getSystemService(DisplayManager::class.java).getDisplay(s.displayId)?.rotation == rotation && valid(p) && lease?.valid?.invoke() != false
            }
        })
        if (result.status == "replay_complete") screen()?.frameGuardSince = System.nanoTime()
        return result
    }
    override fun currentProfile(id: String) = profiles().find { enabled() && it.id == id }

    override suspend fun run(request: GameRequest): GameRunResult = supervisorScope {
        if (testConflict()) return@supervisorScope GameRunResult("busy", request.profileId)
        if (!enabled()) return@supervisorScope GameRunResult("unavailable", request.profileId)
        val session = currentCoroutineContext()[GameTestLease]?.token ?: Any()
        if (!GameSessionGate.acquire(session)) return@supervisorScope GameRunResult("busy", request.profileId)
        try {
        val work = async(start = CoroutineStart.LAZY) { engine.run(request) }
        if (!running.compareAndSet(null, work)) { work.cancel(); return@supervisorScope GameRunResult("busy", request.profileId) }
        cleanup = null
        val control = GameRunControls.register { cancelCurrent() }
        if (control == null) {
            work.cancel(); running.compareAndSet(work, null)
            return@supervisorScope GameRunResult("manual_stop", request.profileId)
        }
        decisionRevision = if (request.mode in setOf("adaptive", "realtime", "probe")) DecisionSettings.get(context).revision.value else null
        try {
            val result = try { work.await() } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                GameRunResult(if (cleanup?.released == false) "release_unconfirmed" else "cancelled", request.profileId, cleanup?.let {
                    listOf(GameStepResult("interrupted", it.status, it.eventsSent, it.maxLateMs, it.released))
                }.orEmpty())
            } catch (_: IllegalArgumentException) { GameRunResult("invalid_configuration", request.profileId) }
            catch (_: Exception) { GameRunResult("control_failed", request.profileId) }
            val checked = if (cleanup?.released == false) result.copy(status = "release_unconfirmed", control = cleanup) else result
            withContext(Dispatchers.IO) { runCatching { settings.record(checked) } }
            checked
        } finally {
            releaseInput()
            if (cleanup?.released == false) GameRunControls.stopAll()
            running.compareAndSet(work, null); decisionRevision = null; control.close()
        }
        } finally { GameSessionGate.release(session) }
    }

    override fun stop() = GameRunControls.stopAll()
    private fun cancelCurrent() { running.get()?.cancel(); releaseInput() }
    override fun release() = releaseInput()
    private fun releaseInput() {
        owner.get()?.let { (s, token) -> workers.execute { runCatching { s.shell.cancelGameTimeline(token) } } }
    }

    override suspend fun valid(profile: GameProfile): Boolean {
        if (!gateReady() || currentProfile(profile.id) != profile) return false
        if (decisionRevision?.let { it != DecisionSettings.get(context).revision.value } == true) return false
        val s = screen() ?: return false
        val t = s.target.value ?: return false
        if (t.packageName != profile.packageName || t.taskId < 0 || s.displayId < 0 || s.handedOver()) return false
        return withContext(Dispatchers.IO) {
            try {
                guarded.checkAppAccess()
                guarded.appAccess.current().denial(profile.packageName)?.let { return@withContext false }
                s.shell.topTaskId(s.displayId) == t.taskId && s.shell.packageOfTask(t.taskId) == profile.packageName &&
                    (s.screenWidth > s.screenHeight) == profile.landscape
            } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        }
    }

    override suspend fun observe(profile: GameProfile): GameObservation? = withContext(Dispatchers.IO) {
        fun missing(reason: String): GameObservation? { observationInfo = observationInfo.copy(reason = reason); return null }
        if (!valid(profile)) return@withContext missing("target_changed")
        val s = screen() ?: return@withContext missing("display_unavailable")
        val display = s.display.current ?: return@withContext missing("display_unavailable")
        val stats = display.captureStats()
        observationInfo = GameObservationDiagnostics(reason = "waiting", displayId = s.displayId,
            taskId = s.target.value?.taskId ?: -1,
            displayState = context.getSystemService(DisplayManager::class.java).getDisplay(s.displayId)?.state,
            producerFrames = stats.frames, lastFrameAgeMs = stats.timestampNanos?.let { (System.nanoTime() - it) / 1_000_000 },
            guardPending = s.frameGuardSince != null, captureErrors = stats.errors)
        // Do not nest the screen's first-frame wait inside the engine's shorter observation deadline.
        // The guarded capture still refuses pre-launch frames; the engine owns bounded retries.
        // Use the producer timestamp read BEFORE the guarded capture. It conservatively bounds the frame's age.
        val at = display.lastFrameAt()?.div(1_000_000) ?: return@withContext missing("first_frame_missing")
        val width = s.screenWidth; val height = s.screenHeight
        val png = guarded.screenshotPng() ?: return@withContext missing(if (s.frameGuardSince != null) "guarded_frame" else "capture_unavailable")
        if (!valid(profile) || s.screenWidth != width || s.screenHeight != height) return@withContext missing("target_changed")
        val bmp = BitmapFactory.decodeByteArray(png, 0, png.size) ?: return@withContext missing("decode_failed")
        try {
            if (bmp.width != width || bmp.height != height) return@withContext missing("geometry_mismatch")
            val scale = minOf(1.0, 1280.0 / maxOf(width, height))
            val resized = Bitmap.createScaledBitmap(bmp, (width * scale).roundToInt(), (height * scale).roundToInt(), true)
            try {
                val bytes = ByteArrayOutputStream().also { resized.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                observationInfo = observationInfo.copy(reason = "frame_available", guardPending = false)
                GameObservation(width, height, at, bytes)
            } finally { if (resized !== bmp) resized.recycle() }
        } finally { bmp.recycle() }
    }

    override suspend fun inject(profile: GameProfile, timeline: GameTimeline): GameInputResult = coroutineScope {
        val lease = currentCoroutineContext()[GameTestLease]
        timeline.frames()
        if (!valid(profile) || lease?.valid?.invoke() == false) return@coroutineScope GameInputResult("target_changed")
        val s = screen() ?: return@coroutineScope GameInputResult("unavailable")
        val t = s.target.value ?: return@coroutineScope GameInputResult("target_changed")
        val width = s.screenWidth; val height = s.screenHeight
        val rotation = context.getSystemService(DisplayManager::class.java).getDisplay(s.displayId)?.rotation
            ?: return@coroutineScope GameInputResult("target_changed")
        val token = Binder()
        val binding = s to token
        owner.set(binding)
        val finished = CompletableDeferred<GameInputResult>()
        val monitor = launch(Dispatchers.Default) {
            while (isActive) {
                delay(60)
                if (!valid(profile) || lease?.valid?.invoke() == false) { releaseInput(); break }
            }
        }
        try {
            val result = suspendCancellableCoroutine<GameInputResult> { continuation ->
                continuation.invokeOnCancellation { releaseInput() }
                workers.execute {
                    val result = runCatching {
                        val b = s.shell.executeGameTimeline(s.displayId, t.taskId, profile.packageName, width, height,
                            rotation, Json.encodeToString(timeline), token)
                        GameInputResult(b.getString("status") ?: "input_failed", b.getInt("eventsSent"),
                            b.getLong("maxLateMs"), b.getBoolean("released", false))
                    }.getOrDefault(GameInputResult("transport_failed", released = false))
                    finished.complete(result)
                    if (continuation.isActive) continuation.resume(result)
                }
            }
            if (result.status == "injected") s.frameGuardSince = System.nanoTime()
            result
        } finally {
            monitor.cancel()
            // Await cleanup after cancellation without blocking the caller indefinitely on a dead Binder.
            releaseInput()
            cleanup = withContext(NonCancellable) { withTimeoutOrNull(1200) { finished.await() } }
                ?: GameInputResult("release_unconfirmed", released = false)
            owner.compareAndSet(binding, null)
        }
    }

    override suspend fun openControl(profile: GameProfile, spec: GameControlSpec): GameControlChannel? {
        if (!valid(profile)) return null
        val s = screen() ?: return null
        val target = s.target.value ?: return null
        val width = s.screenWidth; val height = s.screenHeight
        val rotation = context.getSystemService(DisplayManager::class.java).getDisplay(s.displayId)?.rotation ?: return null
        spec.validate(width, height)
        val token = Binder()
        val binding = s to token
        if (!owner.compareAndSet(null, binding)) return null
        val finished = CompletableDeferred<GameInputResult>()
        workers.execute {
            val result = runCatching {
                decode(s.shell.executeGameControl(s.displayId, target.taskId, profile.packageName, width, height,
                    rotation, Json.encodeToString(spec.copy(profile = profile.copy(localSkills = emptyList()))), token))
            }.getOrDefault(GameInputResult("transport_failed", released = false))
            finished.complete(result)
        }
        val channel = object : GameControlChannel {
            override suspend fun state(): GameInputResult {
                if (finished.isCompleted) return finished.await()
                return binder { decode(s.shell.gameControlState(token)) }
            }
            override suspend fun update(command: GameControlCommand): GameInputResult {
                if (!valid(profile) || screen() !== s || s.target.value != target || s.screenWidth != width || s.screenHeight != height)
                    return GameInputResult("target_changed", released = false)
                val queued = binder { decode(s.shell.updateGameControl(token, Json.encodeToString(command))) }
                if (queued.status != "control_queued") return queued
                // Confirm the helper consumed the command, rather than treating mailbox acceptance as input delivery.
                val input = try { binder { decode(s.shell.awaitGameControl(token, command.sequence, 250)) } }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { return GameInputResult("helper_restart_required", released = false) }
                return input.copy(status = if (input.status != "running") input.status else
                    if (input.sequence == command.sequence) "control_queued" else "superseded_command", queuedAtMs = queued.queuedAtMs)
            }
            override suspend fun close(): GameInputResult = withContext(NonCancellable) {
                releaseInput()
                cleanup = withTimeoutOrNull(1000) { finished.await() }
                    ?: GameInputResult("release_unconfirmed", released = false)
                if (cleanup?.released == true) s.frameGuardSince = System.nanoTime()
                owner.compareAndSet(binding, null)
                cleanup!!
            }
        }
        try {
            val ready = withTimeoutOrNull(750) {
                while (!finished.isCompleted) {
                    if (channel.state().status == "running") return@withTimeoutOrNull true
                    delay(8)
                }
                false
            } ?: false
            if (!ready) { channel.close(); return null }
            return channel
        } catch (e: CancellationException) { channel.close(); throw e }
        catch (_: Exception) { channel.close(); return null }
    }

    private suspend fun <T> binder(block: () -> T): T = suspendCancellableCoroutine { continuation ->
        workers.execute {
            val value = runCatching(block)
            if (continuation.isActive) continuation.resumeWith(value)
        }
    }
    private fun decode(b: android.os.Bundle) = GameInputResult(b.getString("status") ?: "input_failed",
        b.getInt("eventsSent"), b.getLong("maxLateMs"), b.getBoolean("released", false), b.getLong("sequence"),
        queuedAtMs = b.takeIf { it.containsKey("queuedAtMs") }?.getLong("queuedAtMs"),
        consumedAtMs = b.takeIf { it.containsKey("consumedAtMs") }?.getLong("consumedAtMs"),
        inputAtMs = b.takeIf { it.containsKey("inputAtMs") }?.getLong("inputAtMs"))

    private companion object {
        val workers = Executors.newCachedThreadPool { r -> Thread(r, "game-input").apply { isDaemon = true } }
    }
}
