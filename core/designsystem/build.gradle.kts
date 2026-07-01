plugins {
    id("untangle.android.library.compose")
}

android {
    namespace = "com.untangle.core.designsystem"
}

dependencies {
    // Full Material icon set (lucide->Material mapping in DESIGN-SPEC §1). Exposed as `api` so that
    // every feature depending on :core:designsystem can reference Icons.* directly without redeclaring
    // the artifact. Versions come from the Compose BOM applied by the compose convention.
    api(libs.androidx.compose.material.iconsExtended)
    // Downloadable GoogleFont provider for the Nunito typeface. Kept `implementation` — it is an
    // internal detail of the theme; consumers use the exposed Typography, not this API.
    implementation(libs.androidx.compose.ui.text.googleFonts)
}
