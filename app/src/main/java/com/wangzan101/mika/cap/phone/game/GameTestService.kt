package com.wangzan101.mika.cap.phone.game

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.cap.phone.PhoneServices
import com.wangzan101.mika.cap.phone.a11y.AndroidScreen
import com.wangzan101.mika.cap.phone.a11y.ScreenAccessibility
import com.wangzan101.mika.cap.phone.display.AgentDisplay
import com.wangzan101.mika.cap.phone.display.LazyAgentDisplay
import com.wangzan101.mika.core.cap.phone.game.*
import com.wangzan101.mika.core.uistate.ActionResult
import com.wangzan101.mika.core.uistate.AppAccessScreenPort
import com.wangzan101.mika.settings.GameRecordingStore
import com.wangzan101.mika.settings.GameSettings
import com.wangzan101.mika.settings.GameTestStore
import kotlinx.coroutines.*
import java.io.Closeable

/** Dedicated virtual screen with preparation/review; never restarts or resumes input after process death. */
class GameTestService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var work: Job? = null
    private var gesture: Job? = null
    private var previewJob: Job? = null
    private var control: Closeable? = null
    private var display: AgentDisplay? = null
    private var port: AndroidGamePort? = null
    private var profile: GameProfile? = null
    private var screen: AndroidScreen? = null
    private var ready: CompletableDeferred<Unit>? = null
    private var review: CompletableDeferred<Unit>? = null
    override fun onBind(intent: Intent?) = null
    override fun onCreate() {
        super.onCreate(); GameTestRuntime.service = this
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.game_test_title), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, GameTestService::class.java).putExtra("stop", true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.lx_notification_art)
            .setContentTitle(getString(R.string.app_name)).setContentText(getString(R.string.game_flow_notification))
            .setOngoing(true).addAction(Notification.Action.Builder(null, getString(R.string.game_stop), stop).build()).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIFICATION, notification)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getBooleanExtra("stop", false) == true) { GameRunControls.stopAll(); work?.cancel(); stopSelf(); return START_NOT_STICKY }
        if (work != null) return START_NOT_STICKY
        val request = GameTestRuntime.request ?: run { stopSelf(); return START_NOT_STICKY }
        val token = GameTestRuntime.token() ?: run { stopSelf(); return START_NOT_STICKY }
        control = GameRunControls.register { work?.cancel(); gesture?.cancel(); port?.release(); stopSelf() }
        if (control == null) { GameTestRuntime.finish("manual_stop"); stopSelf(); return START_NOT_STICKY }
        work = scope.launch {
            var status = "closed"; var failureReason: String? = null
            try {
                val store = GameTestStore.get(this@GameTestService)
                val original = store.state.value.cases.find { it.id == request.caseId } ?: error("case_unavailable")
                val p = GameSettings.get(this@GameTestService).state.value.let { saved -> saved.profiles.find { saved.enabled && it.id == original.profileId } }
                    ?: error("profile_unavailable")
                profile = p
                val sh = PhoneServices.of(this@GameTestService).hub.shell.value ?: error("helper_unavailable")
                val a11y = ScreenAccessibility.instance.value ?: error("accessibility_unavailable")
                val records = GameRecordingStore.get(this@GameTestService).state.value.recordings
                original.bind(request.variables).references(p, records)
                val ids = (original.steps + original.reset).flatMap { listOfNotNull(it.recording, it.fallback) + it.candidates + it.takeover?.candidates.orEmpty() }
                val recording = records.firstOrNull { it.id in ids && it.profileId == p.id }
                val dm = getSystemService(DisplayManager::class.java)
                val metrics = android.util.DisplayMetrics()
                @Suppress("DEPRECATION")
                dm.getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
                val long = maxOf(metrics.widthPixels, metrics.heightPixels)
                val short = minOf(metrics.widthPixels, metrics.heightPixels)
                val width = recording?.width ?: if (p.landscape) long else short
                val height = recording?.height ?: if (p.landscape) short else long
                val lazy = LazyAgentDisplay(width, height) {
                    var created: AgentDisplay? = null
                    try { withContext(Dispatchers.IO) {
                        AgentDisplay(sh, width, height, recording?.layout?.densityDpi ?: metrics.densityDpi, dm).also { created = it; display = it }
                    } } catch (e: CancellationException) { withContext(NonCancellable + Dispatchers.IO) { created?.release() }; throw e }
                }
                val access = (application as MikaApp).appAccess
                val s = AndroidScreen(a11y, sh, lazy, checkOtherTasks = true, appAccess = access)
                screen = s
                val guarded = AppAccessScreenPort(s, access, packages = { s.accessPackages() },
                    protectedUi = { access.sensitiveUi }, ownPackage = packageName, windowToken = { ScreenAccessibility.windowGeneration() })
                val gamePort = AndroidGamePort(this@GameTestService, guarded, { screen }, {
                    !GameRunControls.paused.value && !getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
                        ScreenAccessibility.instance.value === a11y && PhoneServices.of(this@GameTestService).hub.shell.value === sh
                })
                port = gamePort
                if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) error("device_locked")
                if (GameRunControls.paused.value) error("manual_stop")
                val opened = guarded.openApp(p.packageName, false)
                if (opened is ActionResult.Failed) error(opened.reason)
                if (!gamePort.valid(p)) error("target_changed")
                val gate = CompletableDeferred<Unit>(); ready = gate
                GameTestRuntime.publish(GameTestRuntime.state.value.copy(status = "ready", displayId = s.displayId, taskId = s.target.value?.taskId ?: -1))
                previewJob = launch {
                    lazy.get().frames.collect { frame -> GameTestRuntime.frame(frame.takeIf { gamePort.valid(p) }) }
                }
                suspend fun waitFor(signal: CompletableDeferred<Unit>) {
                    withTimeout(300000) {
                        while (!signal.isCompleted) {
                            if (!gamePort.valid(p) || store.state.value.cases.find { it.id == original.id } != original) error("target_changed")
                            delay(200)
                        }
                        signal.await()
                    }
                }
                waitFor(gate); ready = null
                GameTestRuntime.publish(GameTestRuntime.state.value.copy(status = "running"))
                val result = withContext(GameTestLease(token) { gamePort.valid(p) }) {
                    gamePort.testing().run(request.caseId, request.rounds, request.variables, "direct", request.options)
                }
                val reviewGate = CompletableDeferred<Unit>(); review = reviewGate
                GameTestRuntime.publish(GameTestRuntime.state.value.copy(status = "review", reportId = result.id))
                waitFor(reviewGate); review = null
                previewJob?.cancelAndJoin()
            } catch (e: TimeoutCancellationException) { status = "preparation_timeout" }
            catch (e: CancellationException) { status = "cancelled"; throw e }
            catch (e: Exception) { status = "error"; failureReason = e.message?.take(200) ?: e.javaClass.simpleName }
            finally {
                withContext(NonCancellable) {
                    gesture?.cancelAndJoin(); port?.release()
                    previewJob?.cancelAndJoin()
                    GameTestRuntime.frame(null)
                    withContext(Dispatchers.IO) { display?.release() }
                    display = null; screen = null; control?.close(); control = null
                    GameTestRuntime.finish(status, failureReason); stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }
    internal fun confirmStart() {
        if (GameTestRuntime.state.value.status != "ready" || gesture?.isActive == true) return
        GameTestRuntime.publish(GameTestRuntime.state.value.copy(status = "running")); ready?.complete(Unit)
    }
    internal fun closeReview() { review?.complete(Unit) }
    internal fun prepareGesture(timeline: GameTimeline) {
        if (GameTestRuntime.state.value.status != "ready" || gesture?.isActive == true) return
        if (timeline.events.size > 512 || timeline.events.lastOrNull()?.atMs?.let { it > 5000 } == true || runCatching { timeline.frames() }.isFailure) return
        if (timeline.events.any { it.pointer != 0 }) return
        val token = GameTestRuntime.token() ?: return
        val p = profile ?: return; val gamePort = port ?: return
        GameTestRuntime.publish(GameTestRuntime.state.value.copy(preparingInput = true, error = null))
        gesture = scope.launch {
            try {
                val result = withContext(GameTestLease(token) { GameTestRuntime.state.value.status == "ready" && gamePort.valid(p) }) { gamePort.inject(p, timeline) }
                if (!result.released) { GameRunControls.stopAll(); return@launch }
                if (result.status != "injected") GameTestRuntime.publish(GameTestRuntime.state.value.copy(error = result.status))
            } finally { GameTestRuntime.publish(GameTestRuntime.state.value.copy(preparingInput = false)) }
        }
    }
    override fun onDestroy() {
        if (GameTestRuntime.service === this) GameTestRuntime.service = null
        if (work == null) { control?.close(); GameTestRuntime.finish("cancelled") }
        scope.cancel(); super.onDestroy()
    }
    companion object { private const val CHANNEL = "game-test"; private const val NOTIFICATION = 7302 }
}
