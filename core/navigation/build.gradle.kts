plugins {
    // library.compose (not plain library): this module now hosts a NIA-style
    // Navigator/NavigationState holder — a SnapshotStateList backstack with
    // remember/Saver + a @Composable rememberNavigator(). That needs the
    // compose-runtime capability (compose-ui transitively provides
    // androidx.compose.runtime + androidx.compose.runtime.saveable). [TEA-241]
    // The compose convention already applies untangle.android.library internally.
    id("untangle.android.library.compose")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.untangle.core.navigation"
}

dependencies {
    implementation(projects.core.model)

    // NavKey lives in navigation3-runtime; expose it so app/features can
    // reference the top-level destination keys.
    api(libs.androidx.navigation3.runtime)
    implementation(libs.kotlinx.serialization.json)
}
