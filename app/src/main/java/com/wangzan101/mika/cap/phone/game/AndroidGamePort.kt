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
import com.wangzan101.mika.settings.DecisionSettings
import com.wangzan101.mika.settings.GameSettings
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import kotlin.coroutines.resume

class AndroidGamePort(
    private val context: Context,
    private val guarded: ScreenPort,
    private val screen: () -> AndroidScreen?,
    private val gateReady: () -> Boolean,
    private val settings: GameSettings = GameSettings.get(context),
) : GamePort, GameEnvironment {
    private val owner = AtomicReference<Pair<AndroidScreen, IBinder>?>(null)
    private val running = AtomicReference<Job?>(null)
    @Volatile private var cleanup: GameInputResult? = null
    private val engine = GameAutomation(this, model = {
        DecisionSettings.get(context).takeIf { it.state.value.protocol == DecisionProtocol.SystemOne }?.createModel()
    })
    override fun enabled() = settings.state.value.enabled
    override fun profiles() = settings.state.value.profiles
    override fun currentProfile(id: String) = profiles().find { enabled() && it.id == id }

    override suspend fun run(request: GameRequest): GameRunResult = supervisorScope {
        if (!enabled()) return@supervisorScope GameRunResult("unavailable", request.profileId)
        val work = async(start = CoroutineStart.LAZY) { engine.run(request) }
        if (!running.compareAndSet(null, work)) { work.cancel(); return@supervisorScope GameRunResult("busy", request.profileId) }
        cleanup = null
        val control = GameRunControls.register { stop() }
        try {
            val result = try { work.await() } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                GameRunResult(if (cleanup?.released == false) "release_unconfirmed" else "cancelled", request.profileId, cleanup?.let {
                    listOf(GameStepResult("interrupted", it.status, it.eventsSent, it.maxLateMs, it.released))
                }.orEmpty())
            } catch (_: IllegalArgumentException) { GameRunResult("invalid_configuration", request.profileId) }
            catch (_: Exception) { GameRunResult("control_failed", request.profileId) }
            withContext(Dispatchers.IO) { runCatching { settings.record(result) } }
            result
        } finally { releaseInput(); running.compareAndSet(work, null); control.close() }
    }

    override fun stop() { running.get()?.cancel(); releaseInput() }
    override fun release() = releaseInput()
    private fun releaseInput() {
        owner.get()?.let { (s, token) -> workers.execute { runCatching { s.shell.cancelGameTimeline(token) } } }
    }

    override suspend fun valid(profile: GameProfile): Boolean {
        if (!gateReady() || currentProfile(profile.id) != profile) return false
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
        if (!valid(profile)) return@withContext null
        val s = screen() ?: return@withContext null
        val display = s.display.current ?: return@withContext null
        s.frameGuardSince?.let { s.awaitFrameAfter(it) }
        // Use the producer timestamp read BEFORE the guarded capture. It conservatively bounds the frame's age.
        val at = display.lastFrameAt()?.div(1_000_000) ?: return@withContext null
        val width = s.screenWidth; val height = s.screenHeight
        val png = guarded.screenshotPng() ?: return@withContext null
        if (!valid(profile) || s.screenWidth != width || s.screenHeight != height) return@withContext null
        val bmp = BitmapFactory.decodeByteArray(png, 0, png.size) ?: return@withContext null
        try {
            if (bmp.width != width || bmp.height != height) return@withContext null
            val scale = minOf(1.0, 1280.0 / maxOf(width, height))
            val resized = Bitmap.createScaledBitmap(bmp, (width * scale).roundToInt(), (height * scale).roundToInt(), true)
            try {
                val bytes = ByteArrayOutputStream().also { resized.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                GameObservation(width, height, at, bytes)
            } finally { if (resized !== bmp) resized.recycle() }
        } finally { bmp.recycle() }
    }

    override suspend fun inject(profile: GameProfile, timeline: GameTimeline): GameInputResult = coroutineScope {
        timeline.frames()
        if (!valid(profile)) return@coroutineScope GameInputResult("target_changed")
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
                if (!valid(profile)) { releaseInput(); break }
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

    private companion object {
        val workers = Executors.newCachedThreadPool { r -> Thread(r, "game-input").apply { isDaemon = true } }
    }
}
