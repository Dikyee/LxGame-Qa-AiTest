package com.wangzan101.mika.core.testing

import kotlin.random.Random

/** Deterministic generated properties, with a bounded greedy shrinker and replayable failure seed. */
object Properties {
    fun <T> check(name: String, cases: Int = 1000, seed: Long = 0x4c784741L,
                  generate: (Random) -> T, shrink: (T) -> Sequence<T> = { emptySequence() },
                  property: (T) -> Unit) {
        val actualSeed = System.getProperty("lxgameqa.propertySeed")?.toLong() ?: seed
        val random = Random(actualSeed)
        repeat(cases) { index ->
            val input = generate(random)
            try { property(input) }
            catch (failure: Exception) { report(name, actualSeed, index, input, shrink, property, failure) }
            catch (failure: AssertionError) { report(name, actualSeed, index, input, shrink, property, failure) }
        }
    }
    private fun <T> report(name: String, seed: Long, index: Int, input: T, shrink: (T) -> Sequence<T>,
                           property: (T) -> Unit, failure: Throwable): Nothing {
        var minimal = input
        var attempts = 0
        while (attempts < 256) {
            val candidate = shrink(minimal).take(256 - attempts).firstOrNull {
                attempts++
                try { property(it); false } catch (_: Exception) { true } catch (_: AssertionError) { true }
            } ?: break
            if (candidate == minimal) break
            minimal = candidate
        }
        throw AssertionError("Property=$name seed=$seed case=$index shrinkAttempts=$attempts counterexample=$minimal", failure)
    }
}
