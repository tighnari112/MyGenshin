package com.mygenshin.core.ptc

internal interface QuickJsHostCallback {
    fun shouldInterrupt(): Boolean
    fun callTool(toolName: String, argsJson: String): String
    fun onLog(message: String)
}

internal object QuickJsNative {
    init {
        System.loadLibrary("mygenshin_ptc")
    }

    @JvmStatic
    external fun nativeEval(
        bootstrapJs: String,
        userScript: String,
        timeoutMs: Long,
        wallRemainingNanos: Long,
        memoryLimitBytes: Long,
        hostCallback: QuickJsHostCallback,
    ): String
}
