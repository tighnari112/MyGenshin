package com.mygenshin.core.ptc

import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiReactiveLogic

data class UiSessionInitResult(
    val ok: Boolean,
    val durationMs: Long = 0L,
    val timedOut: Boolean = false,
    val error: String? = null,
)

data class UiScriptEvalResult(
    val ok: Boolean,
    val valueJson: String = "null",
    val durationMs: Long = 0L,
    val timedOut: Boolean = false,
    val error: String? = null,
)

/**
 * Abstract process-isolation-ready boundary for L2 Generative UI reactive JS execution.
 *
 * All inputs and outputs are strictly JSON strings, enabling a drop-in Android
 * `android:isolatedProcess="true"` Binder Service implementation in the future without
 * refactoring `:core:genui` callers.
 *
 * Security contract: implementations MUST NEVER expose PTC privileged APIs (`gs.*`),
 * credentials, network, or local DB access to UI scripts.
 */
interface GenUiScriptExecutor {
    suspend fun ensureSession(
        surfaceId: String,
        logic: GenUiReactiveLogic,
        budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
    ): UiSessionInitResult

    suspend fun compute(
        surfaceId: String,
        entryFunction: String,
        stateJson: String,
        budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
    ): UiScriptEvalResult

    suspend fun dispatchEvent(
        surfaceId: String,
        handlerName: String,
        stateJson: String,
        payloadJson: String,
        budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
    ): UiScriptEvalResult

    suspend fun destroySession(surfaceId: String)

    suspend fun releaseAll()
}
