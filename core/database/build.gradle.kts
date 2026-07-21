plugins {
    id("untangle.android.library")
    id("untangle.android.room")
    id("untangle.android.hilt")
}

android {
    namespace = "com.untangle.core.database"

    // Robolectric needs the merged Android resources + manifest on the unit-test classpath.
    // Only this module runs Robolectric (Room DAO tests); the other core modules are pure JVM.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(projects.core.common)
    // Flow-returning DAO reads.
    implementation(libs.kotlinx.coroutines.android)

    // Unit test harness [test/unit-test-harness]. Test sources are added separately.
    // Robolectric drives Room in a JVM DAO test (room-testing = in-memory DB / MigrationTestHelper).
    // NOTE: Robolectric 4.14.1 supports SDK <= 35; compileSdk here is 36, so annotate the DAO test
    // class with @Config(sdk = [34]) (Robolectric boots that SDK) or it will fail to start.
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.robolectric)
    // androidx.test:core (ApplicationProvider) for the Robolectric in-memory Room context.
    testImplementation(libs.androidx.junit)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
