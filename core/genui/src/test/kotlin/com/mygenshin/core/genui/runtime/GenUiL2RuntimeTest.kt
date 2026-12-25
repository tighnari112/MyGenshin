package com.mygenshin.core.genui.runtime

import com.mygenshin.core.genui.protocol.JsonPointer
import com.mygenshin.core.genui.state.GenUiLiveSurfaceState
import com.mygenshin.core.genui.state.SurfaceLifecyclePhase
import com.mygenshin.core.genui.state.SurfaceStateStore
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.GenUiReactiveLogic
import com.mygenshin.core.ptc.GenUiScriptExecutor
import com.mygenshin.core.ptc.UiScriptEvalResult
import com.mygenshin.core.ptc.UiSessionInitResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.round

class GenUiL2RuntimeTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `adaptive scheduler adapts delay from 120Hz real-time to dynamic backoff under load`() = runBlocking {
        val scheduler120 = AdaptiveComputeScheduler(this, displayRefreshRateHz = 120f)
        assertEquals(1000.0 / 120.0, scheduler120.frameBudgetMs, 0.05)

        // Fast 2ms compute -> 0ms delay (real-time at 120Hz!)
        scheduler120.recordExecutionDuration(2L)
        assertEquals(0L, scheduler120.computeRecommendedDelayMs())

        // Moderate 8ms compute -> ~1 frame delay (9ms)
        repeat(8) { scheduler120.recordExecutionDuration(8L) }
        val moderateDelay = scheduler120.computeRecommendedDelayMs()
        assertTrue("Expected ~9ms moderate delay, got $moderateDelay", moderateDelay in 8L..12L)

        // Heavy 35ms compute -> dynamic backoff (2x EMA, capped at 120ms)
        repeat(10) { scheduler120.recordExecutionDuration(35L) }
        val heavyDelay = scheduler120.computeRecommendedDelayMs()
        assertTrue("Expected heavy backoff >= 50ms, got $heavyDelay", heavyDelay in 50L..120L)
    }

    @Test
    fun `dynamic damage calculator composed purely of generic controls and L2 compute updates reactively with latest-wins`() =
        runBlocking {
            val fakeExecutor = object : GenUiScriptExecutor {
                var computeCalls = 0
                override suspend fun ensureSession(
                    surfaceId: String,
                    logic: GenUiReactiveLogic,
                    budget: GenUiBudgetConfig,
                ) = UiSessionInitResult(ok = true, durationMs = 1L)

                override suspend fun compute(
                    surfaceId: String,
                    entryFunction: String,
                    stateJson: String,
                    budget: GenUiBudgetConfig,
                ): UiScriptEvalResult {
                    computeCalls++
                    delay(12) // simulate async worker latency
                    val state = json.parseToJsonElement(stateJson).jsonObject
                    val inputs = state["inputs"]!!.jsonObject
                    val atk = (inputs["atk"] as JsonPrimitive).doubleOrNull!!
                    val critRate = ((inputs["critRate"] as JsonPrimitive).doubleOrNull!! / 100.0).coerceIn(0.0, 1.0)
                    val critDmg = (inputs["critDmg"] as JsonPrimitive).doubleOrNull!! / 100.0
                    val mult = (inputs["multPct"] as JsonPrimitive).doubleOrNull!! / 100.0
                    val nonCrit = atk * mult
                    val crit = nonCrit * (1.0 + critDmg)
                    val expected = nonCrit * (1.0 + critRate * critDmg)
                    val res = buildJsonObject {
                        put("nonCrit", round(nonCrit))
                        put("crit", round(crit))
                        put("expected", round(expected))
                    }.toString()
                    return UiScriptEvalResult(ok = true, valueJson = res, durationMs = 2L)
                }

                override suspend fun dispatchEvent(
                    surfaceId: String,
                    handlerName: String,
                    stateJson: String,
                    payloadJson: String,
                    budget: GenUiBudgetConfig,
                ) = UiScriptEvalResult(ok = true, valueJson = "{}")

                override suspend fun destroySession(surfaceId: String) = Unit
                override suspend fun releaseAll() = Unit
            }

            val store = SurfaceStateStore(
                initial = GenUiLiveSurfaceState(
                    surfaceId = "dyn_dmg_calc",
                    phase = SurfaceLifecyclePhase.MOUNTED,
                    componentsById = mapOf("root" to GenUiComponentNode("root", "Card")),
                    dataModel = buildJsonObject {
                        put(
                            "inputs",
                            buildJsonObject {
                                put("atk", 2000.0)
                                put("critRate", 50.0)
                                put("critDmg", 150.0)
                                put("multPct", 400.0)
                            },
                        )
                    },
                ),
            )
            val logic = GenUiReactiveLogic(
                entry = "compute",
                script = "function compute(s) { return {}; }",
                computedDependencies = mapOf("/computed" to listOf("/inputs")),
            )

            val controller = SurfaceRuntimeController(
                surfaceId = "dyn_dmg_calc",
                logic = logic,
                store = store,
                executor = fakeExecutor,
                scope = this,
                displayRefreshRateHz = 120f,
            )

            // Dependency check: unrelated path skips recompute
            assertTrue(controller.shouldRecomputeForPath("/inputs/critRate"))
            assertFalse(controller.shouldRecomputeForPath("/ui/collapsed"))

            // Rapid slider burst (critRate 50 -> 60 -> 70 -> 80 -> 100)
            controller.onUserInput("/inputs/critRate", JsonPrimitive(60.0))
            controller.onUserInput("/inputs/critRate", JsonPrimitive(70.0))
            controller.onUserInput("/inputs/critRate", JsonPrimitive(80.0))
            controller.onUserInput("/inputs/critRate", JsonPrimitive(100.0))

            delay(80)
            val finalState = store.state.value
            assertEquals(4L, finalState.stateRevision)
            assertEquals(4L, finalState.computedRevision)
            // At atk=2000, mult=400%, critRate=100%, critDmg=150%: nonCrit=8000, crit=expected=20000
            assertEquals(
                20_000.0,
                (JsonPointer.get(finalState.dataModel, "/computed/expected") as JsonPrimitive).doubleOrNull!!,
                0.01,
            )
            assertTrue("Expected coalesced compute calls <= 2, got ${fakeExecutor.computeCalls}", fakeExecutor.computeCalls <= 2)
            controller.close()
        }

    @Test
    fun `circuit breaker trips and destroys VM after consecutive timeouts`() = runBlocking {
        var destroyed = false
        val failingExecutor = object : GenUiScriptExecutor {
            override suspend fun ensureSession(
                surfaceId: String,
                logic: GenUiReactiveLogic,
                budget: GenUiBudgetConfig,
            ) = UiSessionInitResult(ok = true)

            override suspend fun compute(
                surfaceId: String,
                entryFunction: String,
                stateJson: String,
                budget: GenUiBudgetConfig,
            ) = UiScriptEvalResult(ok = false, timedOut = true, durationMs = 60L, error = "timeout")

            override suspend fun dispatchEvent(
                surfaceId: String,
                handlerName: String,
                stateJson: String,
                payloadJson: String,
                budget: GenUiBudgetConfig,
            ) = UiScriptEvalResult(ok = false, timedOut = true, error = "timeout")

            override suspend fun destroySession(surfaceId: String) {
                destroyed = true
            }

            override suspend fun releaseAll() = Unit
        }

        val store = SurfaceStateStore(
            initial = GenUiLiveSurfaceState(
                surfaceId = "bad_vm",
                phase = SurfaceLifecyclePhase.MOUNTED,
                componentsById = mapOf("root" to GenUiComponentNode("root", "Card")),
            ),
            budget = GenUiBudgetConfig(circuitBreakerFaultThreshold = 3),
        )
        val controller = SurfaceRuntimeController(
            surfaceId = "bad_vm",
            logic = GenUiReactiveLogic(script = "function compute(){ while(true){} }"),
            store = store,
            executor = failingExecutor,
            scope = this,
        )

        repeat(3) { i ->
            controller.onUserInput("/inputs/x", JsonPrimitive(i))
            delay(150)
        }
        assertTrue(store.state.value.isCircuitBroken)
        assertTrue(destroyed)
        controller.close()
    }
}
