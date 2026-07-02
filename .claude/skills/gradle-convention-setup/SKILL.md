---
name: gradle-convention-setup
description: "Untangle의 build-logic convention plugins, version catalog(libs.versions.toml), settings.gradle.kts 토대를 구축/확장하는 절차. NIA 패턴으로 android library/feature/application/hilt/room/compose convention plugin을 작성하고, 모든 모듈이 공유할 카탈로그 별칭을 등록한다. build-logic, convention plugin, 카탈로그, 모듈 등록, 빌드 토대 작업 시 사용."
---

# Gradle Convention Setup — 빌드 토대 구축 절차

`gradle-architect`가 따르는 절차. 목표: 12+ 모듈이 `build.gradle.kts`에서 plugin id 한 줄 + 카탈로그 별칭만으로 동작하게 하는 토대.

## 핵심 원칙
- **버전을 추측하지 않는다.** 정본은 현재 `gradle/libs.versions.toml`(AGP 9.1.1, Kotlin 2.2.10, composeBom 2026.02.01)과 `app/build.gradle.kts`다. 후자는 새 `compileSdk { version = release(36) { minorApiLevel = 1 } }` DSL과 `minSdk` 등을 보여주는 살아있는 참조다.
- convention plugin이 AGP 9.x API와 안 맞으면 **반드시 `./gradlew help` 또는 `:app:dependencies`로 검증**하고 에러에 맞춰 고친다. 한 번에 안 되면 plugin을 최소 형태로 축소.
- 최소·견고. NIA를 베끼되 이 프로젝트에 필요한 것만.

## 1. build-logic 모듈 생성

```
build-logic/
├── settings.gradle.kts          # dependencyResolutionManagement에서 카탈로그 재사용
└── convention/
    ├── build.gradle.kts         # gradlePlugin { plugins { register(...) } }
    └── src/main/kotlin/
        ├── com/untangle/        # 헬퍼: KotlinAndroid.kt, ProjectExtensions.kt
        ├── AndroidLibraryConventionPlugin.kt
        ├── AndroidLibraryComposeConventionPlugin.kt
        ├── AndroidFeatureConventionPlugin.kt
        ├── AndroidApplicationConventionPlugin.kt
        ├── AndroidApplicationComposeConventionPlugin.kt
        ├── AndroidHiltConventionPlugin.kt
        ├── AndroidRoomConventionPlugin.kt
        └── KotlinLibraryConventionPlugin.kt   # 순수 JVM (core:model 제거로 현재 소비 모듈 없음, #23)
```

`build-logic/settings.gradle.kts`는 루트 카탈로그를 재사용하도록 설정한다:
```kotlin
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
    versionCatalogs { create("libs") { from(files("../gradle/libs.versions.toml")) } }
}
rootProject.name = "build-logic"
include(":convention")
```

루트 `settings.gradle.kts`에 `pluginManagement { includeBuild("build-logic") }` 추가.

## 2. convention plugin id 목록 (등록할 것)

| plugin id | 적용 대상 | 내용 |
|---|---|---|
| `untangle.android.library` | 모든 android core 라이브러리 | AGP library + Kotlin, compileSdk 36, minSdk 28, Java 17, 기본 코루틴/core-ktx |
| `untangle.android.library.compose` | designsystem, ui, 피처 | 위 + Compose buildFeatures + composeBom + compose deps |
| `untangle.android.feature` | feature:* | library.compose + hilt + lifecycle-viewmodel-compose + nav3 + **core:ui/designsystem/common/navigation/analytics 자동 의존**(core:model 제거 #23 — 도메인은 피처 domain/ 소유) |
| `untangle.android.hilt` | hilt 쓰는 모듈 | hilt-android + hilt-compiler(ksp) |
| `untangle.android.room` | core:database | room-runtime/ktx + room-compiler(ksp) + schema export |
| `untangle.android.application` | app | AGP application + Kotlin, applicationId, 동일 sdk/java |
| `untangle.android.application.compose` | app | + Compose |
| `untangle.kotlin.library` | (현재 소비 모듈 없음) | 순수 JVM kotlin library (android 의존 없음) — core:model 제거(#23)로 미사용, 순수 JVM 모듈 필요 시 재활용 |

> `untangle.android.feature`가 피처 공통 의존성을 자동 주입하므로 피처 `build.gradle.kts`는 매우 얇아진다. 단 §dependency-contract의 허용 범위만 주입한다(피처 간 의존 금지 유지).

## 3. 헬퍼 함수 (com/untangle/)

`configureKotlinAndroid(commonExtension)`: compileSdk/minSdk/Java 17/kotlin compilerOptions를 한 곳에서 설정. 각 plugin이 호출한다. AGP 9.x에서 `compileSdk` 설정 방식은 `app/build.gradle.kts`의 새 DSL을 참조해 맞춘다(Int 할당이 안 되면 `compileSdk { version = release(36) }` 형태 사용).

`configureAndroidCompose(commonExtension)`: `buildFeatures.compose = true` + composeBom 플랫폼 + 기본 compose 의존성.

`libs` 카탈로그 접근은 `project.extensions.getByType<VersionCatalogsExtension>().named("libs")` 헬퍼로.

## 4. version catalog 확장 (libs.versions.toml)

기존 항목 유지하고 아래 그룹을 추가한다. 버전은 안정 최신을 쓰되, 충돌 시 `./gradlew`가 알려주는 호환 버전으로 조정한다.

추가할 [versions]/[libraries]/[plugins] 그룹:
- **KSP**: `com.google.devtools.ksp` (Kotlin 2.2.10과 호환되는 KSP 버전 — 예: `2.2.10-x.y.z`). plugin 별칭 `ksp`.
- **Hilt**: `com.google.dagger:hilt-android`, `hilt-compiler`, plugin `com.google.dagger.hilt.android`. + `androidx.hilt:hilt-navigation-compose`.
- **Room**: `androidx.room:room-runtime`, `room-ktx`, `room-compiler`. plugin `androidx.room`(선택).
- **Retrofit/OkHttp/Serialization**: `com.squareup.retrofit2:retrofit`, `retrofit2-kotlinx-serialization-converter`(Jake Wharton), `com.squareup.okhttp3:okhttp` + `logging-interceptor`(BOM 권장), `org.jetbrains.kotlinx:kotlinx-serialization-json`. plugin `org.jetbrains.kotlin.plugin.serialization`.
- **DataStore**: `androidx.datastore:datastore-preferences`.
- **Navigation 3**: `androidx.navigation3:navigation3-runtime`, `navigation3-ui`, `androidx.lifecycle:lifecycle-viewmodel-navigation3`. (안정 버전 확인)
- **Coroutines**: `org.jetbrains.kotlinx:kotlinx-coroutines-android`.
- **Lifecycle**: `androidx.lifecycle:lifecycle-viewmodel-compose`, `lifecycle-runtime-compose`.
- **Datetime**(선택): `org.jetbrains.kotlinx:kotlinx-datetime` (Item.createdAt용 Instant).

> 별칭 명명은 NIA 관례(`hilt-android`, `room-runtime`, `retrofit-core` 등). 중복 별칭 생성 금지.

## 5. settings.gradle.kts 모듈 선제 등록

엔지니어가 블로킹 없이 병렬 작업하도록 전체 모듈을 미리 include 한다:
```kotlin
include(":app")
include(":core:common", ":core:designsystem", ":core:ui")   // core:model 제거됨(#23)
include(":core:navigation", ":core:analytics")
include(":core:datastore", ":core:database", ":core:network", ":core:data")
include(":feature:chat", ":feature:todo")
```
(실제로는 각 모듈 디렉토리에 최소 `build.gradle.kts`가 있어야 sync 통과 — 엔지니어가 채우기 전이라면 빈 모듈이 sync를 깨지 않도록 등록 시점을 조율하거나, 각 모듈 stub `build.gradle.kts`를 먼저 깔아준다.)

## 6. 검증 후 contracts 기록

토대 완성 후 `./gradlew help`(또는 `projects`)로 설정 정상 확인. 그 다음 `_workspace/contracts/gradle-contracts.md`에:
- 사용 가능한 convention plugin id 목록
- 카탈로그 별칭 목록(그룹별)
- 등록된 모듈 목록
을 기록하여 엔지니어들이 Read하게 한다.

## 흔한 함정
- AGP 9.x는 일부 DSL이 8.x와 다르다(특히 compileSdk, packaging). 추측 말고 빌드 에러를 따른다.
- KSP/Hilt/Room 버전은 Kotlin 2.2.10과 엄격히 호환돼야 한다. 불일치 시 빌드가 즉시 실패하므로 버전 정렬을 우선 해결.
- build-logic의 plugin은 `org.gradle.kotlin.kotlin-dsl`로 빌드된다. `convention/build.gradle.kts`에 `kotlin-dsl` plugin과 AGP/Kotlin gradle plugin을 `compileOnly`로 추가해야 convention plugin이 그 API를 쓸 수 있다.
