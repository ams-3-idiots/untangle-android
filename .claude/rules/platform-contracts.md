---
paths:
  - "**/AndroidManifest.xml"
  - "**/*Receiver.kt"
  - "feature/timer/**/service/**"
---

<!-- learn-eval 2026-09-28 -->
**플랫폼 계약 확인:** 매니페스트에 쓰는 플랫폼 상수(property 이름·permission·action·`foregroundServiceType`)와 플랫폼 문서의 수치·생명주기 규칙은 기억에서 쓰지 않고 로컬 SDK에서 확인한다 — 문자열은 컴파일러도 lint도 검증하지 않고, 서비스 생명주기는 유닛 테스트가 닿지 않는다(빌드 두 축·lint·유닛 테스트를 모두 통과한 틀린 상수가 PR 리뷰에서야 잡힌 적이 있다).
1. 상수 값: `javap -classpath "$ANDROID_HOME/platforms/android-36/android.jar" -constants -p android.content.pm.PackageManager | grep -i <키워드>`. 이름이 아니라 **값**이 매니페스트에 들어간다(예: 실제는 `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`이고, 추측하기 쉬운 `..._FOREGROUND_SERVICE_SUBTYPE`는 없다).
2. 문구·수치·생명주기: `$ANDROID_HOME/sources/android-36/android/...`의 javadoc과 AOSP 소스를 읽는다.
3. 기기·버전·`DeviceConfig`로 달라지는 수치(예: `startForeground` 제한 시간)는 주석·문서에 숫자로 박지 않고 제약의 방향만 적는다.
4. `startForegroundService()`로 시작한 서비스가 `startForeground()` 없이 `stopSelf()`하면 제한 시간을 기다리지 않고 내려가는 그 자리에서 `ForegroundServiceDidNotStartInTimeException`으로 죽는다(AOSP `ActiveServices.bringDownServiceLocked()`의 `fgRequired` 가지). 판정 질문은 "들어오는 모든 인텐트가 `startForegroundService`인가? 그렇다면 `stopSelf()`에 닿는 모든 경로가 먼저 승격하는가?"이고, 막는 자리는 종료 경로마다가 아니라 `onStartCommand` 진입 지점이다(`feature:timer`가 이 형태다). 알림 권한이 거부돼도 foreground service는 돈다.
