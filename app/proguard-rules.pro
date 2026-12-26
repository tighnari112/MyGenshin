# The two JNI translation units export Java_<class>_<method> symbols.
-keep,includedescriptorclasses class com.mygenshin.core.ptc.QuickJsNative {
    public static native java.lang.String nativeEval(java.lang.String, java.lang.String, long, long, long, com.mygenshin.core.ptc.QuickJsHostCallback);
}
-keep class com.mygenshin.core.ptc.QuickJsUiNative {
    public native java.lang.String nativeCreateSession(java.lang.String, long, long, long);
    public native java.lang.String nativeCallFunction(long, java.lang.String, java.lang.String, java.lang.String, long);
    public native void nativeDestroySession(long);
}

# ptc_jni.cpp looks these up on GetObjectClass(hostCallback), by exact JVM descriptor.
-keepclassmembers class * implements com.mygenshin.core.ptc.QuickJsHostCallback {
    public boolean shouldInterrupt();
    public java.lang.String callTool(java.lang.String, java.lang.String);
    public void onLog(java.lang.String);
}

# Room, kotlinx.serialization, WorkManager and the UI/network libraries ship consumer rules.
# The optimized Android defaults also protect @JavascriptInterface methods.
