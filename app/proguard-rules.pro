# ==============================================================================
# ViLLaiN mIRC Android — Release ProGuard / R8 Hardening Rules
# ==============================================================================
# Note: AGP's proguard-android-optimize.txt already retains Signature,
# InnerClasses, EnclosingMethod, AnnotationDefault, and RuntimeVisible*Annotations.
#
# Bundled consumer rules already verified in merged R8 configuration:
#  - Hilt (hilt-android + KSP generated rules): @EntryPoint, @GeneratedEntryPoint,
#    @HiltViewModel, and Dagger @IdentifierNameString keys.
#  - Room (room-runtime-android): * extends androidx.room.RoomDatabase { void <init>(); }
#  - kotlinx.serialization (kotlinx-serialization-core): @Serializable classes,
#    Companion/INSTANCE serializers, and $$serializer descriptors in R8 full mode.
#  - Ktor (ktor-utils-jvm): volatile <fields> for AtomicFU across io.ktor.**.
#  - Tink / AndroidX Security Crypto (tink-android): GeneratedMessageLite <fields>.

# Hilt: defensive keep for entry points & ViewModels while still allowing shrinking/obfuscation
-keep,allowobfuscation,allowshrinking @dagger.hilt.android.AndroidEntryPoint class *
-keep,allowobfuscation,allowshrinking @dagger.hilt.android.lifecycle.HiltViewModel class * {
    <init>(...);
}

# Room: keep @Database (name preserved for Room's *_Impl reflection lookup) and FTS4/FTS5 entities
-keep @androidx.room.Database class * extends androidx.room.RoomDatabase {
    <init>();
}
-keep,allowobfuscation @androidx.room.Fts4 class * { *; }
-keep,allowobfuscation @androidx.room.Fts5 class * { *; }

# Ktor Network & TLS: avoid stripping TLS handshake/cipher enums & providers
-keepclassmembers enum io.ktor.network.tls.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
-dontwarn org.slf4j.**
-dontwarn kotlinx.atomicfu.**
-dontwarn java.lang.management.**
-dontwarn javax.naming.**

# Tink / AndroidX Security Crypto optional JVM/Conscrypt references
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**

