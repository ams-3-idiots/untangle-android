plugins {
    id("untangle.android.feature")
    // Auth request/response DTOs are @Serializable — this feature owns its own Retrofit
    // service (login/refresh/logout) built from the shared Retrofit core:network injects.
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.login"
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
}
