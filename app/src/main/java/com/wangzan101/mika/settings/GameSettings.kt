package com.wangzan101.mika.settings

import android.content.Context
import com.wangzan101.mika.core.cap.phone.game.GameProfile
import com.wangzan101.mika.core.cap.phone.game.GameRunResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

@Serializable data class GameSaved(val version: Int = 1, val enabled: Boolean = false,
                                  val profiles: List<GameProfile> = emptyList(), val history: List<GameRunResult> = emptyList())

/** No credentials/full screenshots. Explicitly taught small RGB anchors are private project data.
 * Publish only after an atomic, validated write; runtime traces are written once per bounded run. */
class GameSettings(private val dir: File) {
    private val file = File(dir, "game-control.json")
    private val mutable = MutableStateFlow(runCatching {
        if (!file.isFile) GameSaved() else Json.decodeFromString<GameSaved>(file.readText()).also(::validate)
    }.getOrDefault(GameSaved()))
    val state = mutable.asStateFlow()
    @Synchronized fun setEnabled(enabled: Boolean) = save(state.value.copy(enabled = enabled))
    @Synchronized fun saveProfile(profile: GameProfile) {
        profile.validate()
        val old = state.value.profiles.find { it.id == profile.id }
        val next = profile.copy(revision = (old?.revision ?: 0) + 1)
        save(state.value.copy(profiles = state.value.profiles.filterNot { it.id == next.id } + next))
    }
    @Synchronized fun removeProfile(id: String) = save(state.value.copy(profiles = state.value.profiles.filterNot { it.id == id }))
    @Synchronized fun record(result: GameRunResult) = save(state.value.copy(history = (listOf(result) + state.value.history).take(20)))
    private fun validate(saved: GameSaved) {
        require(saved.version == 1 && saved.profiles.size <= 16 && saved.profiles.map { it.id }.distinct().size == saved.profiles.size)
        saved.profiles.forEach(GameProfile::validate)
        require(saved.history.size <= 20 && saved.history.all { it.steps.size <= 20 && (it.performance?.samples?.size ?: 0) <= 1800 })
    }
    private fun save(next: GameSaved) {
        validate(next)
        dir.mkdirs()
        val tmp = File(dir, file.name + ".tmp")
        try {
            tmp.writeText(Json.encodeToString(next))
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            mutable.value = next
        } finally { tmp.delete() }
    }
    companion object {
        @Volatile private var instance: GameSettings? = null
        fun get(context: Context): GameSettings = instance ?: synchronized(this) {
            instance ?: GameSettings(File(context.applicationContext.filesDir, "settings")).also { instance = it }
        }
    }
}
