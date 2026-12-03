# PocketDAV release shrinking rules.
# Keep only runtime-discovered service providers; all application code remains
# eligible for R8 shrinking, optimization and obfuscation.

# SLF4J loads its NOP provider through META-INF/services.
-keep class org.slf4j.nop.NOPServiceProvider {
    public <init>();
    *;
}

# kotlinx-coroutines-android discovers the Main dispatcher factory through its
# service metadata on Android. Keep the provider but allow its implementation
# details to be optimized.
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory {
    public <init>();
    *;
}

# Preserve runtime metadata used by Kotlin/Compose and library service loading.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*

# Ktor's IntelliJ IDEA debugger detector is JVM tooling code. It references
# java.lang.management APIs that are not part of the Android runtime; the
# Android server does not execute this optional detector. Suppress only the
# two missing JVM types reported by R8 (do not disable all missing-class checks).
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.RuntimeMXBean
