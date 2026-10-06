plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.plan"
}

dependencies {
    implementation(projects.core.database)
    implementation(projects.core.datastore)

    implementation(libs.androidx.activity.compose)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
