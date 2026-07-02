plugins {
    id("untangle.android.feature")
    // @Serializable DTOs live in this feature's data/remote (api-dto-code-gen §2) — the feature
    // convention plugin intentionally does not apply the serialization plugin.
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.todo"
}

dependencies {
    // Shared core deps (model/common/designsystem/ui/navigation/analytics) + Hilt come from the
    // feature convention plugin (untangle.android.feature applies untangle.android.hilt), so
    // @HiltViewModel + Repository injection works with no extra plugin here.
    //
    // core:database (Room DAO=local SSOT) is a datasource consumed directly from this module's
    // data/ package — declared here per the module-dependency-contract (features may depend on
    // core:database directly and only when actually used). The Repository maps TodoEntity<->domain
    // (ACL) inside data/. TodoDao is injected via the Hilt graph provided by core:database.
    implementation(projects.core.database)

    // [TEA-256] Remote datasource (예시/데모 — 제품 동작·서버 계약 미확정): this feature owns its
    // Retrofit service + DTOs in data/remote/, built from the configured Retrofit that
    // core:network provides (transport elements only — no shared datasource/wrapper, #25).
    implementation(projects.core.network)
    // @GET annotations + Response<T> come from retrofit itself; core:network keeps retrofit as
    // an implementation dep, so it does not transit — declare directly (api-dto-code-gen §2).
    implementation(libs.retrofit.core)
    // @Serializable / @SerialName on this feature's own DTOs.
    implementation(libs.kotlinx.serialization.json)
}
