package com.wangzan101.mika.core.cap.phone.game

import com.wangzan101.mika.core.decision.*
import com.wangzan101.mika.core.testing.Properties
import kotlinx.coroutines.*
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonElement
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GameAsyncDecisionPropertyTest {
    @Test fun agedCloudResultsAndFreshHashCollidingChangedScenesCannotOpenOrRenewInput() {
        Properties.check("async-result-source-frame", cases = 120, generate = { r -> r.nextInt(201, 650) to r.nextBoolean() }) { (latency, collide) ->
            runTest {
                fun now() = 1000 + testScheduler.currentTime
                val original = GamePixels(4, 2, intArrayOf(0, 31, 4, 5, 6, 7, 8, 9))
                val changed = GamePixels(4, 2, intArrayOf(1, 0, 4, 5, 6, 7, 8, 9))
                assertEquals(original.signature(), changed.signature()); assertFalse(original.sameContent(changed))
                val teaching = GamePixels(128, 64, IntArray(128 * 64) { if (it % 128 < 64) 0xffffff else 0x444444 })
                val anchor = GameVisualAnchor(0, 0, 999, 999, GameVisualAnchor.sample(teaching, 0, 0, 999, 999))
                val skill = GameLocalSkill("walk", "Walk", "Move", 1920, 1080, anchor, GameDirection.right, confirmed = true)
                val profile = GameProfile("demo", "Demo", "com.example.game", useJev = true, realtime = true,
                    localRealtime = true, localCloudFallback = true, localSkills = listOf(skill), observationMs = 50)
                var frame = original; var opens = 0; var calls = 0
                val environment = object : GameEnvironment {
                    override fun currentProfile(id: String) = profile
                    override suspend fun valid(profile: GameProfile) = true
                    override suspend fun observe(profile: GameProfile) = GameObservation(1920, 1080, now(), byteArrayOf(1), frame)
                    override suspend fun inject(profile: GameProfile, timeline: GameTimeline): GameInputResult = error("Legacy input")
                    override suspend fun openControl(profile: GameProfile, spec: GameControlSpec): GameControlChannel? { opens++; error("Stale input opened") }
                    override fun release() {}
                }
                val model = object : DecisionBatchModel {
                    override suspend fun choose(state: JsonElement, instructions: String, options: Map<String, String>, applicability: String?) = error("Batch required")
                    override suspend fun chooseBatch(state: JsonElement, questions: Map<String, DecisionBatchQuestion>, applicability: String?): Map<String, DecisionChoice> {
                        calls++
                        if (collide) { frame = changed; delay(75) } else delay(latency.toLong())
                        return questions.mapValues { (key, _) -> DecisionChoice(when (key) { "scene" -> "continue"; "movement" -> "right"; else -> "no" }, .99, .99) }
                    }
                }
                val result = GameAutomation(environment, { model }, ::now).run(GameRequest("demo", "realtime", goal = "Move", budgetMs = 2000))
                assertEquals("stale_decision", result.status); assertEquals(1, calls); assertEquals(0, opens)
                assertEquals(1, result.performance!!.discarded); assertEquals(0, result.performance!!.inputSamples)
            }
        }
    }
}
