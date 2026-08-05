import java.util.Properties

plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
    alias(libs.plugins.kotlin.serialization)
}

// Reads backend config from the (gitignored) root local.properties. Values there are
// already stored as quoted string literals (e.g. BASE_URL="https://.../api/v1/"), so
// java.util.Properties yields a value that is ALREADY a valid Kotlin string literal —
// it is passed to buildConfigField verbatim. Re-wrapping in quotes would produce a
// broken `""..."""`. Falls back to safe defaults when a key (or the file) is absent.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}
val baseUrlField: String = localProperties.getProperty("BASE_URL")
    ?: "\"https://api.gbstudio.kr/api/v1/\""

android {
    namespace = "com.untangle.core.network"
    buildFeatures {
        // Needed for BuildConfig.DEBUG (HttpLoggingInterceptor level gate) + the
        // BASE_URL field sourced below.
        buildConfig = true
    }

    defaultConfig {
        // Shared Retrofit base URL — includes the trailing `/api/v1/` path segment, so
        // feature services declare relative paths WITHOUT a leading slash. Emitted in
        // both debug and release.
        buildConfigField("String", "BASE_URL", baseUrlField)
    }
}

dependencies {
    implementation(projects.core.common)

    implementation(libs.retrofit.core)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(platform(libs.okhttp.bom))
    implementation(libs.okhttp.core)
    implementation(libs.okhttp.logging.interceptor)
    implementation(libs.kotlinx.serialization.json)

    // Unit test harness [test/unit-test-harness]. Test sources are added separately.
    // retrofit-core is already an `implementation` dep above, so it is visible here without
    // re-declaring (used to build feature-style services against a MockWebServer in tests).
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    // Drives the real interceptor + Authenticator chain against a loopback server, so the
    // ordering the auth guards depend on is exercised rather than mocked.
    testImplementation(libs.okhttp.mockwebserver)
}
