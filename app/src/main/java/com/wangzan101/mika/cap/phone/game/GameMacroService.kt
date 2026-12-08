package com.wangzan101.mika.cap.phone.game

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.*
import android.view.*
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.wangzan101.mika.R
import com.wangzan101.mika.ui.gameMacroStatusResource
import com.wangzan101.mika.cap.phone.PhoneServices
import com.wangzan101.mika.cap.phone.a11y.ScreenAccessibility
import com.wangzan101.mika.cap.phone.display.AgentDisplay
import com.wangzan101.mika.cap.phone.shell.ShellService
import com.wangzan101.mika.core.cap.phone.game.*
import com.wangzan101.mika.settings.GameSettings
import com.wangzan101.mika.settings.GameRecordingStore
import com.wangzan101.mika.shell.IMikaShell
import kotlinx.coroutines.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.Closeable
import java.util.UUID
import java.util.concurrent.Executors

/** Main-screen manual capture; replay is restricted to a helper-owned virtual display. */
class GameMacroService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var work: Job? = null
    private var control: Closeable? = null
    private var shell: IMikaShell? = null
    private var owner: IBinder? = null
    private var profile: GameProfile? = null
    private var geometry: Triple<Int, Int, Int>? = null
    private var overlay: LinearLayout? = null
    private var windowManager: WindowManager? = null
    private var label: TextView? = null
    private var primary: Button? = null
    private var recordName = ""
    private var startingState = ""
    private var recording = false
    private var replayMode = false
    private var saving = false
    private var result = GameInputResult("cancelled")
    private var playbackCompletion: CompletableDeferred<GameInputResult>? = null
    private var replayTarget: GameReplayTarget? = null
    private var ownedReplayDisplay: AgentDisplay? = null
    private var preparationInput: Job? = null
    private var layoutConfirmation: Job? = null
    private var previewJob: Job? = null
    private var replayConfirmation: CompletableDeferred<Unit>? = null
    private var reviewCompletion: CompletableDeferred<Unit>? = null
    private var playbackOwner: IBinder? = null
    private var replayRecording: GameRecording? = null
    private var replayLayoutWarnings: List<String> = emptyList()
    private var recordingLayout: GameReplayLayout? = null
    private val sessionId = UUID.randomUUID().toString()
    private val sessionStartedAt = System.currentTimeMillis()
    private var repeatsRequested = 0
    private var repeatIndex = 0
    private var repeatsCompleted = 0
    private var completedEvents = 0
    private var currentEvents = 0
    private var maxLateMs = 0L
    private var iterationStarted = 0L
    private var elapsedActionMs = 0L
    private var activeLayout: GameReplayLayout? = null
    private var lastLayoutCheckAt = 0L
    private var reportSaveFailed = false
    private var preparingGesture = false
    private var finished = false

    override fun onBind(intent: Intent?) = null
    override fun onCreate() {
        super.onCreate()
        GameMacroRuntime.service = this
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.game_macro_title), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, GameMacroService::class.java).putExtra("mode", "stop"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.lx_notification_art)
            .setContentTitle(getString(R.string.app_name)).setContentText(getString(R.string.game_macro_notification))
            .setOngoing(true).addAction(Notification.Action.Builder(null, getString(R.string.game_stop), stop).build()).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIFICATION, notification)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.getStringExtra("mode") == "stop") { GameRunControls.stopAll(); stopMacro(); return START_NOT_STICKY }
        if (work != null || control != null) return START_NOT_STICKY
        if (GameRunControls.running.value > 0 && !GameMacroRuntime.testReplay) { end(GameInputResult("busy")); return START_NOT_STICKY }
        control = GameRunControls.register { stopMacro() }
        if (control == null) { end(GameInputResult("manual_stop")); return START_NOT_STICKY }
        work = scope.launch {
            try {
                if (GameMacroRuntime.stopPending) { end(GameInputResult("cancelled")); return@launch }
                val p = GameSettings.get(this@GameMacroService).state.value.let { saved ->
                    saved.profiles.find { saved.enabled && it.id == intent?.getStringExtra("profile") }
                } ?: return@launch end(GameInputResult("profile_unavailable"))
                profile = p
                val sh = PhoneServices.of(this@GameMacroService).hub.shell.value
                    ?: return@launch end(GameInputResult("helper_unavailable"))
                shell = sh; owner = Binder()
                val mode = intent?.getStringExtra("mode")
                if (mode == "record") {
                    showOverlay()
                    recordName = intent.getStringExtra("name").orEmpty().trim()
                    startingState = intent.getStringExtra("startingState").orEmpty().trim()
                    require(recordName.isNotBlank() && recordName.length <= 80 && startingState.length <= 500)
                    if (GameRecordingStore.get(this@GameMacroService).state.value.recordings.any { it.profileId == p.id && it.name.equals(recordName, true) })
                        return@launch end(GameInputResult("duplicate_recording_name"))
                    openGame(p)
                    publish("armed", name = recordName)
                } else if (mode == "replay") {
                    replayMode = true
                    val store = GameRecordingStore.get(this@GameMacroService)
                    if (p.id !in store.state.value.replayProjects) return@launch end(GameInputResult("replay_disabled"))
                    val r = store.find(p.id, intent.getStringExtra("recording").orEmpty())
                        ?: return@launch end(GameInputResult("recording_unavailable"))
                    val repeats = intent.getIntExtra("repeats", 1)
                    require(repeats in 1..10 && r.durationMs * repeats <= GAME_RECORDING_MAX_MS)
                    r.validate()
                    replayRecording = r; repeatsRequested = repeats
                    if (!settingsValid(p)) throw MacroError("target_changed")
                    val target = GameMacroRuntime.replayHost?.prepare(r) ?: openReplayGame(p, r)
                    if (target.displayId <= Display.DEFAULT_DISPLAY || !r.matchesReplay(p, target.width, target.height))
                        throw MacroError("layout_mismatch")
                    replayTarget = target
                    shell = target.shell
                    val check = (r.layout ?: GameReplayLayout()).compare(target.layout)
                    replayLayoutWarnings = check.warnings
                    val interactive = ownedReplayDisplay != null
                    if (!interactive && check.errors.isNotEmpty()) throw MacroError(check.errors.first())
                    if (!interactive && "game_version_changed" in check.warnings) throw MacroError("game_version_changed")
                    if (interactive) {
                        val ready = CompletableDeferred<Unit>(); replayConfirmation = ready
                        previewJob = scope.launch { ownedReplayDisplay!!.frames.collect { GameMacroRuntime.publishPreview(it) } }
                        publish("replay_ready", name = r.name)
                        waitForUser(ready, p, target)
                        replayConfirmation = null
                    }
                    repeat(repeats) { index ->
                        if (!settingsValid(p) || !target.valid()) return@launch end(GameInputResult("target_changed"))
                        repeatIndex = index + 1
                        // Repetition never assumes that the previous run restored its own starting point.
                        if (interactive && index > 0) {
                            val ready = CompletableDeferred<Unit>(); replayConfirmation = ready
                            publish("replay_ready", name = r.name)
                            waitForUser(ready, p, target); replayConfirmation = null
                        }
                        publish("replay_countdown", name = r.name)
                        repeat(if (GameMacroRuntime.testReplay) 0 else 30) {
                            if (!settingsValid(p) || !target.valid()) throw MacroError("target_changed")
                            delay(100)
                        }
                        // Re-read optional geometry after manual preparation, not merely after app launch.
                        val nowLayout = readGameReplayLayout(target.shell, target.displayId, target.taskId, p.packageName)
                        val confirmed = (replayRecording?.layout ?: GameReplayLayout()).compare(nowLayout)
                        if (confirmed.errors.isNotEmpty()) throw MacroError(confirmed.errors.first())
                        if (nowLayout.densityDpi != target.layout?.densityDpi)
                            throw MacroError("layout_mismatch")
                        activeLayout = nowLayout; replayLayoutWarnings = confirmed.warnings
                        currentEvents = 0; iterationStarted = SystemClock.elapsedRealtime()
                        publish("replaying", name = r.name)
                        val returned = CompletableDeferred<GameInputResult>(); playbackCompletion = returned
                        val token = Binder(); playbackOwner = token
                        EXECUTOR.execute {
                            val value = runCatching {
                                val b = target.shell.executeGameRecordingOnDisplay(target.displayId, target.taskId, p.packageName,
                                    target.width, target.height, target.rotation, Json.encodeToString(r.timeline), token)
                                decode(b)
                            }.getOrDefault(GameInputResult("transport_failed", released = false))
                            returned.complete(value)
                        }
                        val checked = whilePlayback(returned, p)
                        currentEvents = checked.eventsSent; maxLateMs = maxOf(maxLateMs, checked.maxLateMs)
                        if (checked.status != "injected" || !checked.released) return@launch end(checked.copy(eventsSent = completedEvents + checked.eventsSent))
                        completedEvents += checked.eventsSent; currentEvents = 0
                        elapsedActionMs += r.durationMs; iterationStarted = 0L; repeatsCompleted++
                        playbackCompletion = null; playbackOwner = null
                    }
                    val complete = GameInputResult("replay_complete", completedEvents, maxLateMs)
                    if (interactive) {
                        result = complete.copy(replay = makeReport(complete))
                        persistReport(result.replay!!)
                        val review = CompletableDeferred<Unit>(); reviewCompletion = review
                        publish("replay_review", name = r.name)
                        // Keep the actual display for inspection; inactivity is bounded to avoid a leaked screen.
                        withTimeoutOrNull(USER_WAIT_MS) {
                            while (!review.isCompleted) {
                                if (!settingsValid(p) || !target.valid()) break
                                delay(200)
                            }
                        }
                        reviewCompletion = null
                    }
                    end(complete)
                } else end(GameInputResult("invalid_configuration"))
            } catch (_: TimeoutCancellationException) { end(GameInputResult("input_timeout", released = false)) }
            catch (e: CancellationException) { throw e }
            catch (e: MacroError) { end(GameInputResult(e.reason)) }
            catch (e: GameReplayError) { end(GameInputResult(e.reason)) }
            catch (_: IllegalArgumentException) { end(GameInputResult("invalid_configuration")) }
            catch (_: Exception) { end(GameInputResult("recording_failed")) }
        }
        return START_NOT_STICKY
    }
    private suspend fun whilePlayback(returned: CompletableDeferred<GameInputResult>, p: GameProfile): GameInputResult {
        return awaitGamePlayback(returned,
            valid = { settingsValid(p) && replayTarget?.valid?.invoke() == true },
            cancel = { withContext(Dispatchers.IO) { playbackOwner?.let { shell?.cancelGameRecordingPlayback(it) } } },
            progress = {
                val token = playbackOwner ?: return@awaitGamePlayback
                if (SystemClock.elapsedRealtime() - lastLayoutCheckAt >= 500) {
                    lastLayoutCheckAt = SystemClock.elapsedRealtime()
                    val target = replayTarget!!
                    val current = readGameReplayLayout(target.shell, target.displayId, target.taskId, p.packageName)
                    if (current.densityDpi != activeLayout?.densityDpi || current.appBounds != activeLayout?.appBounds)
                        throw GameReplayError("layout_mismatch")
                }
                val input = withContext(Dispatchers.IO) { decode(shell!!.gameRecordingPlaybackState(token)) }
                if (input.status != "playback_pending") {
                    currentEvents = input.eventsSent; maxLateMs = maxOf(maxLateMs, input.maxLateMs)
                }
                publish("replaying")
            })
    }
    private suspend fun waitForUser(ready: CompletableDeferred<Unit>, p: GameProfile, target: GameReplayTarget) {
        val accepted = withTimeoutOrNull(USER_WAIT_MS) {
            while (!ready.isCompleted) {
                if (finished) throw MacroError("cancelled")
                if (!settingsValid(p) || !target.valid()) throw MacroError("target_changed")
                delay(200)
            }
            ready.await(); true
        } ?: false
        if (!accepted) throw MacroError("preparation_timeout")
    }
    internal fun confirmReplay() {
        if (GameMacroRuntime.state.value.status != "replay_ready" || preparationInput?.isActive == true || layoutConfirmation?.isActive == true || finished) return
        val ready = replayConfirmation ?: return
        publish("replay_countdown") // Close the preparation gate before signalling the worker.
        ready.complete(Unit)
    }
    internal fun finishReview() { reviewCompletion?.complete(Unit) }
    internal fun confirmLayout() {
        if (GameMacroRuntime.state.value.status != "replay_ready" || preparationInput?.isActive == true || layoutConfirmation?.isActive == true || finished) return
        val p = profile ?: return
        val target = replayTarget ?: return
        val r = replayRecording ?: return
        layoutConfirmation = scope.launch {
            try {
                GameMacroRuntime.publish(GameMacroRuntime.state.value.copy(preparationInput = true, preparationError = null))
                if (!settingsValid(p) || !target.valid()) throw GameReplayError("target_changed")
                val current = readGameReplayLayout(target.shell, target.displayId, target.taskId, p.packageName)
                if (!settingsValid(p) || !target.valid()) throw GameReplayError("target_changed")
                replayRecording = withContext(Dispatchers.IO) {
                    GameRecordingStore.get(this@GameMacroService).confirmLayout(p.id, r.id, current)
                }
                replayLayoutWarnings = replayRecording!!.layout!!.compare(current).warnings
                GameMacroRuntime.publish(GameMacroRuntime.state.value.copy(preparationInput = false,
                    layoutWarnings = replayLayoutWarnings, preparationError = null))
            } catch (e: CancellationException) { throw e }
            catch (e: GameReplayError) { end(GameInputResult(e.reason)) }
            catch (e: IllegalArgumentException) {
                GameMacroRuntime.publish(GameMacroRuntime.state.value.copy(preparationInput = false,
                    preparationError = e.message?.takeIf { it in setOf("layout_mismatch", "recording_unavailable") } ?: "recording_save_failed"))
            } catch (_: Exception) {
                GameMacroRuntime.publish(GameMacroRuntime.state.value.copy(preparationInput = false, preparationError = "recording_save_failed"))
            }
        }
    }
    /** A complete bounded single-finger preparation gesture; never injected on the physical screen. */
    internal fun prepareGesture(timeline: GameTimeline) {
        if (GameMacroRuntime.state.value.status != "replay_ready" || preparationInput?.isActive == true || layoutConfirmation?.isActive == true || finished) return
        if (runCatching { timeline.frames() }.isFailure) return
        val p = profile ?: return
        val target = replayTarget ?: return
        preparationInput = scope.launch {
            try {
                if (!settingsValid(p) || !target.valid()) throw MacroError("target_changed")
                val token = Binder(); playbackOwner = token
                preparingGesture = true
                val returned = CompletableDeferred<GameInputResult>(); playbackCompletion = returned
                GameMacroRuntime.publish(GameMacroRuntime.state.value.copy(preparationInput = true, preparationError = null))
                EXECUTOR.execute {
                    returned.complete(runCatching { decode(target.shell.executeGameTimeline(target.displayId, target.taskId,
                        p.packageName, target.width, target.height, target.rotation, Json.encodeToString(timeline), token)) }
                        .getOrDefault(GameInputResult("transport_failed", released = false)))
                }
                val checked = awaitGamePlayback(returned, { settingsValid(p) && target.valid() },
                    { withContext(Dispatchers.IO) { target.shell.cancelGameTimeline(token) } })
                if (!checked.released) { GameRunControls.stopAll(); end(checked); return@launch }
                if (checked.status == "target_changed") throw MacroError("target_changed")
                playbackCompletion = null; playbackOwner = null
                preparingGesture = false
                GameMacroRuntime.publish(GameMacroRuntime.state.value.copy(preparationInput = false,
                    preparationError = checked.status.takeUnless { it == "injected" }))
            } catch (e: CancellationException) { throw e }
            catch (e: MacroError) { end(GameInputResult(e.reason)) }
            catch (_: Exception) { end(GameInputResult("transport_failed", released = false)) }
        }
    }
    private fun settingsValid(p: GameProfile): Boolean {
        val saved = GameSettings.get(this).state.value
        val access = (application as? com.wangzan101.mika.MikaApp)?.appAccess?.current()
        return saved.enabled && p.packageName != packageName && saved.profiles.find { it.id == p.id } == p &&
            access?.available == true && access.denial(p.packageName) == null &&
            (!replayMode || p.id in GameRecordingStore.get(this).state.value.replayProjects)
    }
    private suspend fun openGame(p: GameProfile) {
        if (!settingsValid(p)) throw MacroError("target_changed")
        // Do not move a task out of an AI's virtual display or force-stop an existing game.
        val other = withContext(Dispatchers.IO) { shell!!.displayOfPackage(p.packageName) }
        if (other >= 0) throw MacroError("game_on_virtual_display")
        val launch = packageManager.getLaunchIntentForPackage(p.packageName) ?: throw MacroError("game_launch_failed")
        startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val ready = withTimeoutOrNull(10000) {
            while (true) {
                if (withContext(Dispatchers.IO) { shell!!.packageOfTask(shell!!.topTaskId(0)) == p.packageName }) return@withTimeoutOrNull true
                delay(100)
            }
            @Suppress("UNREACHABLE_CODE") false
        } ?: false
        if (!ready) throw MacroError("target_changed")
    }
    private fun currentGeometry(): Triple<Int, Int, Int> {
        return displayGeometry(Display.DEFAULT_DISPLAY) ?: throw MacroError("layout_mismatch")
    }
    private fun displayGeometry(id: Int): Triple<Int, Int, Int>? {
        val d = getSystemService(DisplayManager::class.java).getDisplay(id) ?: return null
        val size = Point()
        @Suppress("DEPRECATION")
        d.getRealSize(size)
        return Triple(size.x, size.y, d.rotation)
    }
    private suspend fun openReplayGame(p: GameProfile, r: GameRecording): GameReplayTarget {
        if (!r.matchesReplay(p, r.width, r.height)) throw MacroError("layout_mismatch")
        val sh = shell ?: throw MacroError("helper_unavailable")
        val manager = getSystemService(DisplayManager::class.java)
        val metrics = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        manager.getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
        // Use the original logical pixel dimensions, keeping the normalized recording unchanged.
        // AgentDisplay drains its ImageReader even when preview capture is unavailable.
        var created: AgentDisplay? = null
        val display = try {
            withContext(Dispatchers.IO) {
                AgentDisplay(sh, r.width, r.height, r.layout?.densityDpi ?: metrics.densityDpi, manager).also { created = it }
            }
        } catch (e: CancellationException) {
            // withContext can discard a newly created display if stop arrives during its Binder call.
            withContext(NonCancellable + Dispatchers.IO) { created?.release() }
            throw e
        }
        ownedReplayDisplay = display
        val code = withContext(Dispatchers.IO) { sh.startApp(display.displayId, p.packageName) }
        when (code) {
            ShellService.START_OK -> Unit
            ShellService.START_IN_USE_ON_MAIN -> throw MacroError("app_in_use_by_user")
            ShellService.START_IN_USE_BY_OTHER -> throw MacroError("app_in_use_by_other_task")
            else -> throw MacroError("game_launch_failed")
        }
        val task = withTimeoutOrNull(10000) {
            while (true) {
                if (!settingsValid(p)) throw MacroError("target_changed")
                val id = withContext(Dispatchers.IO) { sh.topTaskId(display.displayId) }
                val pkg = withContext(Dispatchers.IO) { sh.packageOfTask(id) }
                val g = displayGeometry(display.displayId)
                if (id >= 0 && pkg == p.packageName && g != null && r.matchesReplay(p, g.first, g.second))
                    return@withTimeoutOrNull id
                delay(100)
            }
            @Suppress("UNREACHABLE_CODE") -1
        } ?: throw MacroError("layout_mismatch")
        val g = displayGeometry(display.displayId) ?: throw MacroError("target_changed")
        val layout = readGameReplayLayout(sh, display.displayId, task, p.packageName)
        return GameReplayTarget(sh, display.displayId, task, g.first, g.second, g.third, layout) {
            withContext(Dispatchers.IO) {
                sh.topTaskId(display.displayId) == task && sh.packageOfTask(task) == p.packageName &&
                    displayGeometry(display.displayId) == g
            }
        }
    }
    internal fun beginRecording() {
        if (recording || saving || work?.isActive == true || GameMacroRuntime.state.value.status != "armed") return
        publish("record_countdown", name = recordName)
        work = scope.launch {
            try {
                val p = profile ?: throw MacroError("profile_unavailable")
                val g = currentGeometry()
                if (!settingsValid(p) || (g.first > g.second) != p.landscape) throw MacroError("layout_mismatch")
                geometry = g
                val task = withContext(Dispatchers.IO) { shell!!.topTaskId(Display.DEFAULT_DISPLAY) }
                recordingLayout = readGameReplayLayout(shell!!, Display.DEFAULT_DISPLAY, task, p.packageName)
                val view = overlay ?: throw MacroError("overlay_unavailable")
                val location = IntArray(2); view.getLocationOnScreen(location)
                fun x(v: Int) = (v.toLong() * 999 / (g.first - 1)).toInt().coerceIn(0, 999)
                fun y(v: Int) = (v.toLong() * 999 / (g.second - 1)).toInt().coerceIn(0, 999)
                val bounds = intArrayOf(x(location[0]), y(location[1]), x(location[0] + view.width), y(location[1] + view.height))
                // Begin after the user has lifted the start-button finger.
                publish("record_countdown", name = recordName); delay(1500)
                val started = withContext(Dispatchers.IO) { shell!!.startGameRecording(p.packageName, g.first, g.second, g.third, bounds, owner!!) }
                if (started.getString("status") != "recording") throw MacroError(started.getString("status") ?: "recording_failed")
                recording = true
                while (isActive) {
                    if (!settingsValid(p)) throw MacroError("target_changed")
                    val status = withContext(Dispatchers.IO) { shell!!.gameRecordingState(owner!!) }
                    if (status.getString("status") != "recording") throw MacroError(status.getString("status") ?: "recording_failed")
                    publish("recording", status.getLong("elapsedMs"), status.getInt("events"), recordName)
                    delay(150)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: MacroError) { end(GameInputResult(e.reason)) }
            catch (_: RemoteException) { end(GameInputResult("helper_unavailable")) }
            catch (_: Exception) { end(GameInputResult("recording_failed")) }
        }
    }
    internal fun saveRecording() {
        if (!recording || saving) return
        saving = true; work?.cancel()
        work = scope.launch {
            try {
                publish("saving", name = recordName)
                val p = profile!!; val g = geometry!!
                if (!settingsValid(p)) throw MacroError("target_changed")
                val saved = withContext(Dispatchers.IO) { shell!!.stopGameRecording(owner!!, true) }
                recording = false
                if (saved.getString("status") != "recording_complete") throw MacroError(saved.getString("status") ?: "recording_failed")
                val timeline = Json.decodeFromString<GameTimeline>(saved.getString("timeline")!!)
                val r = GameRecording(UUID.randomUUID().toString(), p.id, recordName, p.packageName, g.first, g.second, g.third,
                    System.currentTimeMillis(), timeline, startingState, recordingLayout)
                withContext(Dispatchers.IO) { GameRecordingStore.get(this@GameMacroService).saveRecording(r) }
                end(GameInputResult("recording_complete", timeline.events.size))
            } catch (e: MacroError) { end(GameInputResult(e.reason)) }
            catch (_: Exception) { end(GameInputResult("recording_save_failed")) }
        }
    }
    internal fun stopMacro() {
        scope.launch { work?.cancel(); preparationInput?.cancel(); layoutConfirmation?.cancel(); end(if (result.status == "replay_complete") result else GameInputResult("cancelled")) }
    }
    private fun end(value: GameInputResult) {
        if (finished) return
        finished = true; result = value
        preparationInput?.cancel()
        layoutConfirmation?.cancel()
        scope.launch {
            val sh = shell; val token = owner
            if (sh != null && token != null) withContext(Dispatchers.IO) {
                runCatching { sh.stopGameRecording(token, false) }
                runCatching { sh.cancelGameRecordingPlayback(token) }
            }
            playbackOwner?.let { active -> withContext(Dispatchers.IO) { runCatching { shell?.cancelGameRecordingPlayback(active) } } }
            playbackCompletion?.let { returned ->
                val cleaned = withTimeoutOrNull(1500) { returned.await() }
                if (cleaned != null && !preparingGesture) { currentEvents = cleaned.eventsSent; maxLateMs = maxOf(maxLateMs, cleaned.maxLateMs) }
                if (cleaned?.released != true) { result = GameInputResult("release_unconfirmed", completedEvents + currentEvents, maxLateMs, released = false); GameRunControls.stopAll() }
            }
            if (!result.released) GameRunControls.stopAll()
            if (replayRecording != null) {
                result = result.copy(eventsSent = completedEvents + currentEvents, maxLateMs = maxLateMs, replay = makeReport(result))
                persistReport(result.replay!!)
            }
            previewJob?.cancel(); GameMacroRuntime.publishPreview(null)
            ownedReplayDisplay?.let { display -> withContext(Dispatchers.IO) { display.release() } }
            ownedReplayDisplay = null
            stopSelf()
        }
    }
    private fun publish(status: String, elapsed: Long = 0, events: Int = 0, name: String = GameMacroRuntime.state.value.name) {
        val r = replayRecording
        val progressMs = if (r != null) actionElapsed() else elapsed
        GameMacroRuntime.publish(GameMacroState(status, profile?.id.orEmpty(), name, progressMs,
            if (r != null) completedEvents + currentEvents else events,
            (r?.durationMs ?: 0) * repeatsRequested, repeatIndex, repeatsRequested,
            (r?.timeline?.events?.size ?: 0) * repeatsRequested, maxLateMs, r?.startingState.orEmpty(), replayLayoutWarnings,
            result.replay, replayTarget?.displayId ?: -1, replayTarget?.taskId ?: -1,
            preparationError = "report_save_failed".takeIf { reportSaveFailed }))
        if (replayMode) updateNotification(status, progressMs)
        label?.text = getString(gameMacroStatusResource(status)) + if (elapsed > 0) " ${elapsed / 1000}s" else ""
        primary?.text = getString(if (status == "armed") R.string.game_macro_begin else R.string.game_macro_save)
        primary?.isEnabled = status == "armed" || status == "recording"
        primary?.visibility = if (status.startsWith("replay")) View.GONE else View.VISIBLE
    }
    private fun actionElapsed(): Long {
        val r = replayRecording ?: return 0
        return (elapsedActionMs + if (iterationStarted > 0) (SystemClock.elapsedRealtime() - iterationStarted).coerceIn(0, r.durationMs) else 0)
            .coerceIn(0, r.durationMs * repeatsRequested)
    }
    private fun makeReport(value: GameInputResult): GameReplayReport {
        val r = replayRecording!!
        return GameReplayReport(sessionId, r.profileId, r.id, sessionStartedAt, value.status, repeatsRequested,
            repeatsCompleted, actionElapsed(), r.durationMs * repeatsRequested, completedEvents + currentEvents,
            r.timeline.events.size * repeatsRequested, maxLateMs, value.released, replayTarget?.displayId ?: -1,
            replayTarget?.taskId ?: -1, replayLayoutWarnings,
            GameRecordingStore.get(this).state.value.history.find { it.sessionId == sessionId }?.userOutcome ?: "unverified")
    }
    private suspend fun persistReport(report: GameReplayReport) {
        val saved = withContext(Dispatchers.IO) { runCatching { GameRecordingStore.get(this@GameMacroService).recordReport(report) }.isSuccess }
        reportSaveFailed = !saved
        if (!saved) GameMacroRuntime.publish(GameMacroRuntime.state.value.copy(preparationError = "report_save_failed"))
    }
    private fun updateNotification(status: String, elapsed: Long) {
        val stop = PendingIntent.getService(this, 0, Intent(this, GameMacroService::class.java).putExtra("mode", "stop"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 1, packageManager.getLaunchIntentForPackage(packageName)!!,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.lx_notification_art)
            .setContentTitle(getString(R.string.app_name)).setContentText(getString(gameMacroStatusResource(status)))
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.game_stop), stop).build())
        if (status == "replaying") notification.setProgress((replayRecording!!.durationMs * repeatsRequested).toInt(), elapsed.toInt(), false)
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification.build())
    }
    private fun showOverlay() {
        val service = ScreenAccessibility.instance.value ?: throw MacroError("overlay_unavailable")
        windowManager = service.getSystemService(WindowManager::class.java)
        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            val density = resources.displayMetrics.density
            setPadding((12 * density).toInt(), (8 * density).toInt(), (12 * density).toInt(), (8 * density).toInt())
            setBackgroundColor(android.graphics.Color.rgb(24, 24, 24))
        }
        label = TextView(service).apply { setTextColor(android.graphics.Color.WHITE); textSize = 14f }
        primary = Button(service).apply { setOnClickListener {
            if (GameMacroRuntime.state.value.status == "armed") beginRecording() else saveRecording()
        } }
        val stop = Button(service).apply { text = getString(R.string.game_stop); setOnClickListener { GameRunControls.stopAll(); stopMacro() } }
        label?.maxLines = 2
        root.addView(label, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (48 * resources.displayMetrics.density).toInt()))
        root.addView(primary); root.addView(stop)
        val params = WindowManager.LayoutParams((192 * resources.displayMetrics.density).toInt(), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            android.graphics.PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.END; x = (16 * resources.displayMetrics.density).toInt(); y = (48 * resources.displayMetrics.density).toInt() }
        windowManager!!.addView(root, params); overlay = root
    }
    override fun onDestroy() {
        if (!finished && playbackCompletion != null) {
            result = GameInputResult("release_unconfirmed", completedEvents + currentEvents, maxLateMs, released = false)
            GameRunControls.stopAll()
        }
        work?.cancel()
        preparationInput?.cancel(); layoutConfirmation?.cancel(); previewJob?.cancel()
        shell?.let { sh -> owner?.let { token -> EXECUTOR.execute { runCatching { sh.stopGameRecording(token, false) }; runCatching { sh.cancelGameRecordingPlayback(token) } } } }
        shell?.let { sh -> playbackOwner?.let { token -> EXECUTOR.execute { runCatching { sh.cancelGameRecordingPlayback(token) } } } }
        ownedReplayDisplay?.let { display -> EXECUTOR.execute { display.release() } }; ownedReplayDisplay = null
        overlay?.let { runCatching { windowManager?.removeView(it) } }; overlay = null
        control?.close(); control = null
        scope.cancel()
        if (GameMacroRuntime.service === this) { GameMacroRuntime.service = null; GameMacroRuntime.finish(result) }
        super.onDestroy()
    }
    private class MacroError(val reason: String) : Exception(reason)
    companion object {
        private const val CHANNEL = "game_macros"
        private const val NOTIFICATION = 7821
        private const val USER_WAIT_MS = 300_000L
        private val EXECUTOR = Executors.newCachedThreadPool()
        private fun decode(b: Bundle) = GameInputResult(b.getString("status") ?: "input_failed", b.getInt("eventsSent"), b.getLong("maxLateMs"), b.getBoolean("released", false))
    }
}
