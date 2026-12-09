package com.wangzan101.mika.core.cap.phone.game

import kotlinx.serialization.json.*
import java.io.File
import java.lang.management.ManagementFactory
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random

private object Sink { @Volatile var value = 0L }

// Frozen 9ddfa3ea scoring/selection, retained only in this non-shipping source set.
private fun baselineScore(a: GameVisualAnchor, frame: GamePixels): Double {
    var error = 0L; var close = 0
    a.rgb.indices.forEach { i ->
        val x = ((a.left + (a.right - a.left) * (i % 16 + .5) / 16) * (frame.width - 1) / 999).roundToInt()
        val y = ((a.top + (a.bottom - a.top) * (i / 16 + .5) / 16) * (frame.height - 1) / 999).roundToInt()
        val actual = frame.pixel(x, y)
        var largest = 0; var shift = 16
        while (shift >= 0) {
            val delta = abs(((actual shr shift) and 255) - ((a.rgb[i] shr shift) and 255))
            error += delta; largest = maxOf(largest, delta); shift -= 8
        }
        if (largest <= 32) close++
    }
    return minOf(1.0 - error / (a.rgb.size * 3.0 * 255), close.toDouble() / a.rgb.size)
}
private fun oldNormalize(goal: String) = goal.trim().replace(Regex("\\s+"), " ")
private fun baselineMatch(p: GameProfile, goal: String, frame: GameObservation): GameLocalSkill? {
    val candidates = p.localSkills.filter { it.confirmed && oldNormalize(it.goal) == goal && it.width == frame.width && it.height == frame.height }
        .map { it to baselineScore(it.scene, frame.pixels!!) }.filter { it.second >= it.first.scene.threshold }.sortedByDescending { it.second }
    return if (candidates.isEmpty() || candidates.size > 1 && candidates[0].second - candidates[1].second < .03) null else candidates.first().first
}

private fun measure(iterations: Int, block: () -> Long): Double {
    var checksum = 0L
    val started = System.nanoTime()
    repeat(iterations) { checksum += block() }
    val elapsed = System.nanoTime() - started
    Sink.value = checksum
    return elapsed.toDouble() / iterations
}
private fun compare(name: String, iterations: Int, baseline: () -> Long, optimized: () -> Long): JsonObject {
    repeat(10) { measure(iterations, baseline); measure(iterations, optimized) }
    val before = mutableListOf<Double>(); val after = mutableListOf<Double>()
    repeat(15) { round ->
        // Alternate order to reduce consistent CPU/JIT warmup bias.
        if (round % 2 == 0) { before += measure(iterations, baseline); after += measure(iterations, optimized) }
        else { after += measure(iterations, optimized); before += measure(iterations, baseline) }
    }
    fun percentile(xs: List<Double>, fraction: Double) = xs.sorted()[(ceil(xs.size * fraction).toInt() - 1).coerceAtLeast(0)]
    val b = percentile(before, .5); val a = percentile(after, .5)
    return buildJsonObject {
        put("name", name); put("iterationsPerBatch", iterations); put("batches", before.size)
        put("baselineMedianNsPerOperation", b); put("optimizedMedianNsPerOperation", a); put("medianSpeedup", b / a)
        put("baselineP95BatchAverageNs", percentile(before, .95)); put("optimizedP95BatchAverageNs", percentile(after, .95))
        put("baselineBatchNs", JsonArray(before.map(::JsonPrimitive))); put("optimizedBatchNs", JsonArray(after.map(::JsonPrimitive)))
    }
}
fun main(args: Array<String>) {
    val random = Random(0x4c7847)
    val raw = IntArray(640 * 360) { random.nextInt(0x1000000) }
    val pixels = GamePixels(640, 360, raw)
    val scene = GameVisualAnchor(0, 0, 999, 999, GameVisualAnchor.sample(pixels, 0, 0, 999, 999))
    val wrong = scene.copy(rgb = scene.rgb.map { it xor 0xffffff })
    val goal = "Walk right"
    val skill = GameLocalSkill("walk", "Walk", goal, 1920, 1080, scene, GameDirection.right, confirmed = true)
    val base = GameProfile("demo", "Demo", "com.example.game", realtime = true, localRealtime = true, localStableFrames = 1)
    val results = mutableListOf<JsonObject>()
    for (scenario in listOf("32_unmatched_templates", "31_unmatched_1_match", "32_irrelevant_goals", "1_exact_match")) {
        val skills = when (scenario) {
            "32_unmatched_templates" -> List(32) { skill.copy(id = "s$it", scene = wrong) }
            "31_unmatched_1_match" -> List(31) { skill.copy(id = "s$it", scene = wrong) } + skill
            "32_irrelevant_goals" -> List(32) { skill.copy(id = "s$it", goal = "Different goal $it") }
            else -> listOf(skill)
        }
        val profile = base.copy(localSkills = skills); profile.validate()
        val policy = GameLocalPolicy(profile, goal)
        var at = 1000L
        val observation = GameObservation(1920, 1080, 1000, byteArrayOf(), pixels)
        // The functional oracle is also covered by generated differential tests; benchmark checks its fixture.
        val expected = baselineMatch(profile, goal, observation)?.id
        check(policy.match(observation)?.skill?.id == expected)
        results += compare(scenario, 700,
            { baselineMatch(profile, goal, observation)?.id?.hashCode()?.toLong() ?: 0 },
            { policy.match(GameObservation(1920, 1080, ++at, byteArrayOf(), pixels))?.skill?.id?.hashCode()?.toLong() ?: 0 })
    }
    pixels.signature() // Separate repeated lookup from first-frame hashing/copying.
    results += compare("repeated_640x360_fingerprint_lookup", 4000, { raw.contentHashCode().toLong() }, { pixels.signature().toLong() })
    results += compare("new_frame_copy_and_first_fingerprint", 250,
        { raw.contentHashCode().toLong() }, { GamePixels(640, 360, raw).signature().toLong() })
    val report = buildJsonObject {
        put("baselineCommit", "9ddfa3eaf66ca59ff012afd82adf49a0387983c2")
        put("scope", "Desktop JVM microbenchmarks. P95 is of batch means, not per-frame or end-to-end latency.")
        put("java", System.getProperty("java.runtime.version")); put("os", System.getProperty("os.name"))
        put("processors", Runtime.getRuntime().availableProcessors()); put("jvmUptimeMs", ManagementFactory.getRuntimeMXBean().uptime)
        put("results", JsonArray(results)); put("deviceLatencyVerified", false); put("wholeApk100xVerified", false)
    }
    File(args.single()).apply { parentFile?.mkdirs(); writeText(Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), report)) }
    results.forEach { println("${it["name"]}: ${it["medianSpeedup"]}x (desktop operation only)") }
}
