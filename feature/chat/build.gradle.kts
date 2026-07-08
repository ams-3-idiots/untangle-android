plugins {
    id("untangle.android.feature")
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
    // core:network (AI/remote) stays undeclared — data/remote/ is still deferred (no AI backend).
}
