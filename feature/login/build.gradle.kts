import java.util.Properties

plugins {
    id("untangle.android.feature")
    // Auth request/response DTOs are @Serializable — this feature owns its own Retrofit
    // service (login/refresh/logout) built from the shared Retrofit core:network injects.
    alias(libs.plugins.kotlin.serialization)
}

// Debug-only sign-in bypass config, read from the (gitignored) root local.properties — same
// mechanism core:network uses for BASE_URL. Values there are already quoted string literals, so
// they are passed to buildConfigField verbatim (re-quoting would produce a broken `""..."""`).
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}
val testKeyField: String = localProperties.getProperty("TEST_KEY") ?: "\"\""
// Opt-in: absent → false → debug behaves exactly like release (real Google sign-in).
val authBypassField: String = localProperties.getProperty("AUTH_BYPASS") ?: "false"

android {
    namespace = "com.untangle.feature.login"

    buildFeatures {
        // For the debug-only AUTH_BYPASS / TEST_KEY fields below.
        buildConfig = true
    }

    buildTypes {
        // Emitted in debug ONLY — neither the switch nor the test key exists in the release
        // artifact, so the bypass cannot be flipped on in a shipped build and the secret
        // never ships (core:analytics build-type @Binds precedent).
        getByName("debug") {
            buildConfigField("String", "TEST_KEY", testKeyField)
            buildConfigField("boolean", "AUTH_BYPASS", authBypassField)
        }
    }
}

dependencies {
    // Shared core deps (common/designsystem/ui/navigation/analytics) + Hilt come from the
    // feature convention plugin (untangle.android.feature applies untangle.android.hilt).
    //
    // core:network — this feature provides the REAL TokenProvider/TokenRefresher bindings the
    // shared OkHttp stack needs (no default in core:network) AND owns its own auth Retrofit
    // service (@POST login/refresh/logout → Response<Dto>) built from the injected shared Retrofit,
    // unwrapped via checkResponse. retrofit-core + kotlinx-serialization-json are declared directly
    // (not transitive from core:network).
    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)

    // core:datastore — the persisted session (access/refresh token + expiry) lives in
    // SessionPreferencesDataSource; this feature's SessionManager is the sole consumer.
    implementation(projects.core.datastore)

    // Explicit coroutines coordinate: SessionManager owns a supervised scope + Mutex and the
    // blocking single-flight refresh (runBlocking on the OkHttp Authenticator thread).
    implementation(libs.kotlinx.coroutines.android)

    // Google sign-in via Credential Manager (idToken → backend). androidx.credentials 1.3.0 +
    // play-services-auth helper + googleid (GetGoogleIdOption / GoogleIdTokenCredential).
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    // Unit test harness [test/unit-test-harness]. Test sources are added separately.
    // mockk fakes the seams SessionManager composes (prefs/remote/analytics — final classes, so the
    // inline mock maker is required), coroutines-test drives the hydration collect on a controlled
    // scope and overlaps the two concurrent refresh calls. Credential Manager(안드로이드 프레임워크
    // 의존)는 여전히 미검증.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
}
