# Keep GeckoView native JNI and public API classes
-keep class org.mozilla.geckoview.** { *; }
-keep class org.mozilla.gecko.** { *; }
-dontwarn org.mozilla.geckoview.**
-dontwarn org.mozilla.gecko.**

# Keep Guardian Project TorService, JNI, and jtorctl
-keep class org.torproject.jni.** { *; }
-keep class net.freehaven.tor.control.** { *; }
-dontwarn org.torproject.jni.**
-dontwarn net.freehaven.tor.control.**

# Keep Room database classes
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Keep Kotlin Coroutines
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-dontwarn kotlinx.coroutines.flow.**

# Keep MediaSessionCompat
-keep class android.support.v4.media.** { *; }
-keep class androidx.media.** { *; }

# Keep SnakeYAML used by GeckoView config loading (references desktop java.beans)
-keep class org.yaml.snakeyaml.** { *; }
-dontwarn org.yaml.snakeyaml.**
-dontwarn java.beans.**

# Keep IPtProxy (obfs4/Lyrebird, Snowflake, WebTunnel) and gomobile JNI runtime
-keep class IPtProxy.** { *; }
-keep class go.** { *; }
-dontwarn IPtProxy.**
-dontwarn go.**


