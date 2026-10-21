// 프로젝트 의존 0 — 어느 모듈이 이 계약을 구현하거나 주입해도 순환이 생기지 않게 한다.
plugins {
    id("untangle.kotlin.library")
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
}
