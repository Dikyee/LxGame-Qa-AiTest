package com.wangzan101.mika.settings

import android.content.Context
import com.wangzan101.mika.core.cap.phone.game.GameRecording
import com.wangzan101.mika.core.cap.phone.game.GameReplayReport
import com.wangzan101.mika.core.cap.phone.game.GameReplayLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Serializable data class GameRecordingSaved(val version: Int = 1, val recordings: List<GameRecording> = emptyList(),
                                          val replayProjects: Set<String> = emptySet(),
                                          val history: List<GameReplayReport> = emptyList())

/** Private, atomic project archive. Raw input device data and screenshots are never written here. */
class GameRecordingStore(private val dir: File) {
    private val file = File(dir, "game-recordings.json")
    private val mutable = MutableStateFlow(runCatching {
        if (!file.isFile) GameRecordingSaved() else {
            require(file.length() <= MAX_BYTES)
            Json.decodeFromString<GameRecordingSaved>(file.readText()).also(::validate)
        }
    }.getOrDefault(GameRecordingSaved()))
    val state = mutable.asStateFlow()
    @Synchronized fun saveRecording(recording: GameRecording) {
        recording.validate()
        require(state.value.recordings.none { it.id != recording.id && it.profileId == recording.profileId && it.name.equals(recording.name, true) }) { "duplicate_recording_name" }
        save(state.value.copy(recordings = state.value.recordings.filterNot { it.id == recording.id } + recording))
    }
    @Synchronized fun remove(id: String) = save(state.value.copy(recordings = state.value.recordings.filterNot { it.id == id }))
    @Synchronized fun setReplayAllowed(profileId: String, allowed: Boolean) = save(state.value.copy(
        replayProjects = if (allowed) state.value.replayProjects + profileId else state.value.replayProjects - profileId))
    @Synchronized fun removeProject(profileId: String) = save(state.value.copy(
        recordings = state.value.recordings.filterNot { it.profileId == profileId }, replayProjects = state.value.replayProjects - profileId,
        history = state.value.history.filterNot { it.profileId == profileId }))
    @Synchronized fun recordReport(report: GameReplayReport) {
        report.validate()
        save(state.value.copy(history = (listOf(report) + state.value.history.filterNot { it.sessionId == report.sessionId }).take(20)))
    }
    @Synchronized fun setOutcome(sessionId: String, outcome: String) {
        require(outcome in setOf("unverified", "success", "failure"))
        save(state.value.copy(history = state.value.history.map { if (it.sessionId == sessionId) it.copy(userOutcome = outcome) else it }))
    }
    /** Explicit user confirmation only; never rescales events or adopts a known incompatible layout. */
    @Synchronized fun confirmLayout(profileId: String, recordingId: String, current: GameReplayLayout): GameRecording {
        val old = find(profileId, recordingId) ?: throw IllegalArgumentException("recording_unavailable")
        current.validate(old.width, old.height)
        require((old.layout ?: GameReplayLayout()).compare(current).errors.isEmpty()) { "layout_mismatch" }
        val confirmed = old.copy(layout = current.copy(controlLayout = old.layout?.controlLayout.orEmpty()))
        saveRecording(confirmed)
        return confirmed
    }
    fun find(profileId: String, id: String) = state.value.recordings.find { it.profileId == profileId && it.id == id }
    private fun validate(saved: GameRecordingSaved) {
        require(saved.version == 1 && saved.recordings.size <= 128 && saved.replayProjects.size <= 16)
        require(saved.replayProjects.all { it.matches(Regex("[A-Za-z0-9_-]{1,80}")) })
        require(saved.recordings.map { it.id }.distinct().size == saved.recordings.size)
        require(saved.recordings.map { it.profileId to it.name.lowercase() }.distinct().size == saved.recordings.size)
        saved.recordings.forEach(GameRecording::validate)
        require(saved.history.size <= 20 && saved.history.map { it.sessionId }.distinct().size == saved.history.size)
        saved.history.forEach(GameReplayReport::validate)
    }
    private fun save(next: GameRecordingSaved) {
        validate(next)
        val encoded = Json.encodeToString(next)
        require(encoded.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { "archive_limit" }
        dir.mkdirs()
        val temp = File(dir, "game-recordings.tmp")
        try {
            temp.writeText(encoded)
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            mutable.value = next
        } finally { temp.delete() }
    }
    companion object {
        private const val MAX_BYTES = 32 * 1024 * 1024
        @Volatile private var instance: GameRecordingStore? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: GameRecordingStore(File(context.applicationContext.filesDir, "game-recordings")).also { instance = it }
        }
    }
}
