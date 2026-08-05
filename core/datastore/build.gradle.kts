plugins {
    id("untangle.android.library")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.datastore"
}

dependencies {
    implementation(projects.core.common)
    implementation(libs.androidx.datastore.preferences)

    // Unit test harness [test/unit-test-harness]. Test sources are added separately.
    // datastore-preferences is already an `implementation` dep above, so tests build real
    // file-backed stores (temp dir) without re-declaring it. turbine pins the read-failure
    // recovery contract: emissions must keep arriving after an IOException.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
