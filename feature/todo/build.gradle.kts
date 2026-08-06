plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.todo"
}

dependencies {
    // todo는 offline-only(Room = SSOT) — core:network / remote 레이어를 두지 않는다.
    implementation(projects.core.database)

    implementation(projects.core.datastore)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
