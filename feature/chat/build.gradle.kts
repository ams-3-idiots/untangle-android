plugins {
    id("untangle.android.feature")
    // Report request DTOs are @Serializable — the feature owns its own Retrofit service (#91).
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.feature.chat"
}

dependencies {
    // Shared core deps (common/designsystem/ui/navigation/analytics) + Hilt come from the feature
    // convention plugin. Datasources (core:database / core:datastore / core:network) are called
    // directly from this module's data/ package and declared here ONLY when actually used.
    //
    // core:database (Room DAO=local SSOT) is a datasource consumed directly from this module's
    // data/ package — declared here per the module-dependency-contract (features may depend on
    // core:database directly, and only when actually used; the same allowed cell feature:todo
    // uses). Chat's ChatRepository composes TodoDao to persist committed cards as TodoEntity and
    // to read the Split target/candidates; the Entity<->domain mapping (ACL) ends in data/repository/
    // so TodoEntity never leaks past it. [#84]
    implementation(projects.core.database)

    // core:network (#91 report/feedback + #120 AI co-planning): chat's data/remote/ owns feature-owned
    // Retrofit services (ReportService @POST reports; the AI dump/single-add/decompose/suggest
    // endpoints) built from the shared Retrofit core:network injects, unwrapped via checkResponse.
    // retrofit-core and kotlinx-serialization-json are declared directly (not transitive from core:network).
    implementation(projects.core.network)
    implementation(libs.retrofit.core)
    implementation(libs.kotlinx.serialization.json)
}
