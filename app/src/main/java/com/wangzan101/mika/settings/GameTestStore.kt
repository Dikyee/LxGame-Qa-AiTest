package com.wangzan101.mika.settings

import android.content.Context
import com.wangzan101.mika.core.cap.phone.game.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.io.OutputStream
import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Serializable data class GameTestSaved(val version: Int = 1, val cases: List<GameTestCase> = emptyList(),
    val poco: Map<String, PocoConfig> = emptyMap(), val knowledge: List<GameProjectKnowledge> = emptyList(),
    val history: List<GameTestReport> = emptyList(), val progress: List<GameTestProgress> = emptyList())

/** Separate archive preserves all existing project and recording files. No credentials are accepted. */
class GameTestStore(private val dir: File) {
    private val file = File(dir, "game-tests.json")
    val loadError: String?
    private val mutable: MutableStateFlow<GameTestSaved>
    val state get() = mutable.asStateFlow()
    init {
        val result = runCatching { if (!file.exists()) GameTestSaved() else {
            require(file.length() <= 8 * 1024 * 1024); Json.decodeFromString<GameTestSaved>(file.readText()).also(::validate)
        } }
        loadError = result.exceptionOrNull()?.javaClass?.simpleName
        val restored = result.getOrDefault(GameTestSaved())
        mutable = MutableStateFlow(restored.copy(progress = restored.progress.map {
            if (it.active) it.copy(active = false, status = "interrupted") else it
        }))
    }
    @Synchronized fun saveCase(c: GameTestCase): GameTestCase {
        c.validate()
        val old = state.value.cases.find { it.id == c.id }
        require(old == null || old.profileId == c.profileId) { "case_project_immutable" }
        val next = c.copy(revision = (old?.revision ?: 0) + 1)
        save(state.value.copy(cases = state.value.cases.filterNot { it.id == c.id } + next)); return next
    }
    @Synchronized fun removeCase(id: String) { save(state.value.copy(cases = state.value.cases.filterNot { it.id == id })) }
    @Synchronized fun setPoco(profile: String, config: PocoConfig) { testId(profile); config.validate(); save(state.value.copy(poco = state.value.poco + (profile to config))) }
    @Synchronized fun saveKnowledge(k: GameProjectKnowledge) {
        k.validate(); val next = k.copy(revision = (state.value.knowledge.find { it.profileId == k.profileId }?.revision ?: 0) + 1)
        save(state.value.copy(knowledge = state.value.knowledge.filterNot { it.profileId == k.profileId } + next))
    }
    @Synchronized fun checkpoint(p: GameTestProgress) {
        p.validate(); save(state.value.copy(progress = (listOf(p) + state.value.progress.filterNot { it.profileId == p.profileId }).take(16)))
    }
    @Synchronized fun saveReport(r: GameTestReport) {
        r.validate(); save(state.value.copy(history = (listOf(r) + state.value.history.filterNot { it.id == r.id }).take(20),
            progress = state.value.progress.map { if (it.runId == r.id) it.copy(active = false, status = r.reason) else it }))
    }
    @Synchronized fun label(id: String, value: GameTestOutcome?) {
        require(value == null || value in setOf(GameTestOutcome.Passed, GameTestOutcome.Failed)) { "manual_label" }
        save(state.value.copy(history = state.value.history.map { if (it.id == id) it.copy(labelledOutcome = value) else it }))
    }
    @Synchronized fun removeProject(id: String) { save(state.value.copy(cases = state.value.cases.filterNot { it.profileId == id },
        poco = state.value.poco - id, knowledge = state.value.knowledge.filterNot { it.profileId == id },
        history = state.value.history.filterNot { it.profileId == id }, progress = state.value.progress.filterNot { it.profileId == id })) }
    @Synchronized fun evidence(id: String, bytes: ByteArray): String? {
        testId(id); if (bytes.size > 4 * 1024 * 1024) return null
        return writeEvidence("$id.png", bytes)
    }
    @Synchronized fun evidenceState(id: String, text: String): String? {
        testId(id); val bytes = text.toByteArray(); if (bytes.size > 2 * 1024 * 1024) return null
        return writeEvidence("$id.json", bytes)
    }
    private fun writeEvidence(name: String, bytes: ByteArray): String {
        val folder = File(dir, "evidence"); folder.mkdirs()
        val files = folder.listFiles().orEmpty().filter { it.extension in setOf("png", "json") }.sortedBy { it.lastModified() }
        var used = files.sumOf { it.length() }
        for (f in files) { if (used + bytes.size <= 64 * 1024 * 1024) break; used -= f.length(); f.delete() }
        val next = File(folder, name); val tmp = File(folder, "$name.tmp")
        try { tmp.writeBytes(bytes); Files.move(tmp.toPath(), next.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
        finally { tmp.delete() }; return next.name
    }
    fun evidenceFile(name: String): File? {
        if (!name.matches(Regex("[A-Za-z0-9_-]{1,80}\\.(png|json)"))) return null
        return File(File(dir, "evidence"), name).takeIf { it.isFile }
    }
    fun export(profile: String) = Json.encodeToString(state.value.copy(history = emptyList(), progress = emptyList(),
        cases = state.value.cases.filter { it.profileId == profile }, poco = state.value.poco.filterKeys { it == profile },
        knowledge = state.value.knowledge.filter { it.profileId == profile }))
    @Synchronized fun importArchive(text: String, profile: GameProfile, recordings: List<GameRecording>) {
        require(text.toByteArray().size <= 2 * 1024 * 1024)
        val incoming = Json.decodeFromString<GameTestSaved>(text).also(::validate)
        require(incoming.history.isEmpty() && incoming.progress.isEmpty() && incoming.cases.all { it.profileId == profile.id } && incoming.poco.keys.all { it == profile.id } && incoming.knowledge.all { it.profileId == profile.id }) { "import_project" }
        incoming.cases.forEach { it.bind(emptyMap()).references(profile, recordings) }
        require(incoming.cases.none { i -> state.value.cases.any { it.id == i.id } }) { "import_duplicate_id" }
        save(state.value.copy(cases = state.value.cases + incoming.cases,
            knowledge = state.value.knowledge.filterNot { k -> incoming.knowledge.any { it.profileId == k.profileId } } + incoming.knowledge,
            poco = state.value.poco + incoming.poco))
    }
    private fun validate(s: GameTestSaved) {
        require(s.version == 1 && s.cases.size <= 64 && s.poco.size <= 16 && s.knowledge.size <= 16 && s.history.size <= 20 && s.progress.size <= 16) { "test_archive_limit" }
        require(s.cases.map { it.id }.distinct().size == s.cases.size && s.knowledge.map { it.profileId }.distinct().size == s.knowledge.size) { "test_archive_duplicates" }
        s.cases.forEach(GameTestCase::validate); s.knowledge.forEach(GameProjectKnowledge::validate); s.poco.forEach { (id, c) -> testId(id); c.validate() }; s.history.forEach(GameTestReport::validate); s.progress.forEach(GameTestProgress::validate)
    }
    fun evidenceNames(r: GameTestReport): List<String> = r.events.flatMap { it.checks }.flatMap { c ->
        listOfNotNull(c.evidence, (c.stateEvidence?.get("stateFile") as? kotlinx.serialization.json.JsonPrimitive)?.content)
    }.distinct()
    @Synchronized fun exportReport(id: String, output: OutputStream) {
        val report = state.value.history.find { it.id == id } ?: error("report_unavailable")
        val names = evidenceNames(report)
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("report.json")); zip.write(Json.encodeToString(report).toByteArray()); zip.closeEntry()
            for (name in names) evidenceFile(name)?.let { file ->
                zip.putNextEntry(ZipEntry("evidence/$name")); file.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("missing-evidence.json"))
            zip.write(Json.encodeToString(names.filter { evidenceFile(it) == null }).toByteArray()); zip.closeEntry()
        }
    }
    private fun save(next: GameTestSaved) {
        check(loadError == null) { "test_archive_corrupt_preserved" }
        validate(next); val text = Json.encodeToString(next); require(text.toByteArray().size <= 8 * 1024 * 1024)
        dir.mkdirs(); val tmp = File(dir, "game-tests.tmp")
        try { tmp.writeText(text); Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); mutable.value = next }
        finally { tmp.delete() }
    }
    companion object {
        @Volatile private var instance: GameTestStore? = null
        fun get(context: Context): GameTestStore = instance ?: synchronized(this) {
            instance ?: GameTestStore(File(context.applicationContext.filesDir, "game-tests")).also { instance = it }
        }
    }
}

internal fun readTestArchive(input: InputStream): String {
    val limit = 2 * 1024 * 1024
    val bytes = ByteArrayOutputStream(); val buffer = ByteArray(8192)
    while (bytes.size() <= limit) {
        val n = input.read(buffer, 0, minOf(buffer.size, limit + 1 - bytes.size()))
        if (n < 0) break
        if (n == 0) continue
        bytes.write(buffer, 0, n)
    }
    require(bytes.size() <= limit) { "import_limit" }
    return bytes.toString("UTF-8")
}
