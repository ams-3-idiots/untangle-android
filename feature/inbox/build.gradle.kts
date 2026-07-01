plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.inbox"
}

dependencies {
    // Shared core deps (model/common/designsystem/ui/navigation/analytics) come from the feature
    // convention plugin. Datasources (core:database / core:datastore / core:network) are called
    // directly from this module's data/ package and declared here ONLY when actually used.
    // No shared Repository layer right now (core:data removed — YAGNI). While this feature is a
    // placeholder with no real datasource wiring, it declares no extra dependencies.
}
