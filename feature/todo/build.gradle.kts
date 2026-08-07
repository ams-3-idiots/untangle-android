plugins {
    id("untangle.android.feature")
}

android {
    namespace = "com.untangle.feature.todo"
}

dependencies {
    // Importance.labelRes의 @StringRes. core-ktx가 전이로 노출하지만, 그 전이에
    // 기대지 않도록 명시 선언(버전은 core-ktx가 이미 끌어오는 것과 동일 — 해석 결과 불변).
    implementation(libs.androidx.annotation)

    // todo는 offline-only(Room = SSOT) — core:network / remote 레이어를 두지 않는다.
    implementation(projects.core.database)

    implementation(projects.core.datastore)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.mockk)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
