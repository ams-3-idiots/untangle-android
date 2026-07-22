# ==============================================================================
# Untangle — R8 configuration (#158)
#
# Guiding rule: keep as little as possible. A broad `-keep class ** { *; }` does
# not make the app safer — it stops the app from shrinking AND lets a real
# reflection bug survive to production undetected.
#
# Almost every reflection-heavy dependency here ships its own consumer rules
# INSIDE its artifact, and AGP merges them automatically. Do NOT restate them:
#
#   kotlinx.serialization  META-INF/com.android.tools/r8/kotlinx-serialization-*.pro
#                          keeps Companion fields, `serializer()`, and @Serializable
#                          objects' INSTANCE — the exact surface the Retrofit
#                          converter resolves reflectively. Ships a dedicated
#                          full-mode ruleset too. Our own `encodeToString<T>` /
#                          `decodeFromString<T>` call sites are reified, so the
#                          compiler plugin resolves those statically — no keeps.
#   Retrofit 3.0.0         META-INF/proguard/retrofit2.pro — Signature/InnerClasses,
#                          the service interfaces, suspend Continuation, Response<T>.
#   Room                   `-keep class * extends androidx.room.RoomDatabase` — also
#                          covers the generated *_Impl that Room resolves by name at
#                          runtime, because it extends our database class.
#   Hilt/Dagger, OkHttp, Compose, DataStore, credentials-play-services-auth
#                          (the last keeps the reflectively loaded
#                          CredentialProviderPlayServicesImpl — Google sign-in).
#
# So this file holds only what nothing else supplies. Verify what was actually
# merged, and what was stripped, in:
#   app/build/outputs/mapping/release/configuration.txt   (every applied rule)
#   app/build/outputs/mapping/release/usage.txt           (everything removed)
# ==============================================================================

# ------------------------------------------------------------------------------
# Crashlytics — keep release stack traces readable
# ------------------------------------------------------------------------------
# R8 discards the source-file name and the line-number table by default. Without
# them a deobfuscated Crashlytics report names a class but no line, which makes
# the crash reporting wired up in #86 close to useless for triage.
# `renamesourcefileattribute` then rewrites the file name to the constant
# "SourceFile" so nothing about our source layout leaks — the line numbers, which
# the Crashlytics Gradle plugin's uploaded mapping file resolves, are the payload.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
