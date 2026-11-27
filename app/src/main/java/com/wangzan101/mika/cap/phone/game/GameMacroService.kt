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
        if (GameRunControls.running.value > 0) { end(GameInputResult("busy")); return START_NOT_STICKY }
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
                    if (!settingsValid(p)) throw MacroError("target_changed")
                    val target = GameMacroRuntime.replayHost?.prepare(r) ?: openReplayGame(p, r)
                    if (target.displayId <= Display.DEFAULT_DISPLAY || !r.matchesReplay(p, target.width, target.height))
                        throw MacroError("layout_mismatch")
                    replayTarget = target
                    shell = target.shell
                    publish("replay_countdown", name = r.name)
                    repeat(30) {
                        if (!settingsValid(p) || !target.valid()) throw MacroError("target_changed")
                        delay(100)
                    }
                    repeat(repeats) {
                        if (!settingsValid(p) || !target.valid()) return@launch end(GameInputResult("target_changed"))
                        publish("replaying", name = r.name)
                        val returned = CompletableDeferred<GameInputResult>(); playbackCompletion = returned
                        val token = owner!!
                        EXECUTOR.execute {
                            val value = runCatching {
                                val b = target.shell.executeGameRecordingOnDisplay(target.displayId, target.taskId, p.packageName,
                                    target.width, target.height, target.rotation, Json.encodeToString(r.timeline), token)
                                decode(b)
                            }.getOrDefault(GameInputResult("transport_failed", released = false))
                            returned.complete(value)
                        }
                        val checked = whilePlayback(returned, p)
                        if (checked.status != "injected" || !checked.released) return@launch end(checked)
                    }
                    end(GameInputResult("replay_complete", r.timeline.events.size * repeats))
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
            cancel = { withContext(Dispatchers.IO) { shell?.cancelGameRecordingPlayback(owner!!) } })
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
                AgentDisplay(sh, r.width, r.height, metrics.densityDpi, manager).also { created = it }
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
        return GameReplayTarget(sh, display.displayId, task, g.first, g.second, g.third) {
            withContext(Dispatchers.IO) {
                sh.topTaskId(display.displayId) == task && sh.packageOfTask(task) == p.packageName &&
                    displayGeometry(display.displayId) == g
            }
        }
    }
    internal fun beginRecording() {
        if (recording || saving || GameMacroRuntime.state.value.status != "armed") return
        work = scope.launch {
            try {
                val p = profile ?: throw MacroError("profile_unavailable")
                val g = currentGeometry()
                if (!settingsValid(p) || (g.first > g.second) != p.landscape) throw MacroError("layout_mismatch")
                geometry = g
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
                    System.currentTimeMillis(), timeline, startingState)
                withContext(Dispatchers.IO) { GameRecordingStore.get(this@GameMacroService).saveRecording(r) }
                end(GameInputResult("recording_complete", timeline.events.size))
            } catch (e: MacroError) { end(GameInputResult(e.reason)) }
            catch (_: Exception) { end(GameInputResult("recording_save_failed")) }
        }
    }
    internal fun stopMacro() {
        scope.launch { work?.cancel(); end(GameInputResult("cancelled")) }
    }
    private fun end(value: GameInputResult) {
        if (finished) return
        finished = true; result = value
        scope.launch {
            val sh = shell; val token = owner
            if (sh != null && token != null) withContext(Dispatchers.IO) {
                runCatching { sh.stopGameRecording(token, false) }
                runCatching { sh.cancelGameRecordingPlayback(token) }
            }
            playbackCompletion?.let { returned ->
                val cleaned = withTimeoutOrNull(1500) { returned.await() }
                if (cleaned?.released != true) { result = GameInputResult("release_unconfirmed", released = false); GameRunControls.stopAll() }
            }
            ownedReplayDisplay?.let { display -> withContext(Dispatchers.IO) { display.release() } }
            ownedReplayDisplay = null
            stopSelf()
        }
    }
    private fun publish(status: String, elapsed: Long = 0, events: Int = 0, name: String = GameMacroRuntime.state.value.name) {
        GameMacroRuntime.publish(GameMacroState(status, profile?.id.orEmpty(), name, elapsed, events))
        label?.text = getString(gameMacroStatusResource(status)) + if (elapsed > 0) " ${elapsed / 1000}s" else ""
        primary?.text = getString(if (status == "armed") R.string.game_macro_begin else R.string.game_macro_save)
        primary?.isEnabled = status == "armed" || status == "recording"
        primary?.visibility = if (status.startsWith("replay")) View.GONE else View.VISIBLE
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
        work?.cancel()
        shell?.let { sh -> owner?.let { token -> EXECUTOR.execute { runCatching { sh.stopGameRecording(token, false) }; runCatching { sh.cancelGameRecordingPlayback(token) } } } }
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
        private val EXECUTOR = Executors.newCachedThreadPool()
        private fun decode(b: Bundle) = GameInputResult(b.getString("status") ?: "input_failed", b.getInt("eventsSent"), b.getLong("maxLateMs"), b.getBoolean("released", false))
    }
}
