# Android 성능 계측 방법과 재실행 안내

2026-10-21, Galaxy S21(SM-G991N), Android 15/API 35, 1080×2400, font scale 1.15. 대상은 `untangle.ai.kr.dev`다. 계정·대화·할 일 데이터와 권한은 유지했다. 현재 계정은 할 일 1개·계획 블록 없음·저장된 대화가 있는 상태다.

## 수정 전후 비교 조건

- 수정 전은 이전 Splash·계획·프로필 수정까지 반영한 `final-kept-release.apk`, 수정 후는 이번 채팅 수정을 반영한 `chat-final-release.apk`다. 원본 main과 이번 채팅 수정만의 비교를 혼동하지 않는다.
- 비교는 모두 **R8 적용 devRelease**다. 매 회차 덮어 설치 → 프로세스 종료 → ART 컴파일·학습 프로필 초기화 → APK 내장 프로필 설치 → `speed-profile` 컴파일 순서다. `pm clear`나 재설치에 의한 앱 데이터 삭제는 하지 않았다.
- 양쪽 모두 각 APK에 맞는 프로필을 적용했다. 채팅 호스트 변경과 프로필 재생성의 합산 결과이며, 프로필 효과만 분리한 실험은 아니다.
- 실행 순서는 전1→후1→전2→후2→전3→후3. 매번 앱 프로세스를 다시 시작하고 홈에서 3초 기다린 뒤 **첫 채팅 진입**만 측정했다. 계획 탭을 먼저 열지 않았다. 모든 회차의 thermal status는 0이었다.
- 프로필 초기화·설치는 [install_profiled.py](./scripts/install_profiled.py), 입력·Perfetto 수집·집계는 [chat_focus.py](./scripts/chat_focus.py), 추적 설정은 [config.pbtxt](./scripts/config.pbtxt)에 있다. 재실행하려면 스크립트의 작업 경로·ADB 기기 번호와 APK 경로를 환경에 맞게 지정한다.

## 숫자의 의미

채팅 탭 직전부터 1.2초 대기 뒤까지 기기의 `/proc/uptime`으로 구간을 기록한다. Perfetto에서 해당 앱 **메인 스레드의 최상위 `Choreographer#doFrame` 처리 시간**을 조회하고, 각 회차의 최댓값을 비교한다. 중첩 `resynced` 프레임은 제외한다. 구간 경계의 해상도는 `/proc/uptime` 출력 정밀도에 제한되며, 입력은 측정 시작 뒤 전송한다.

49.61→23.48ms는 이 회차별 최댓값 3개의 중앙값이다. 전체 화면 로딩 시간·평균 FPS·화면 표시 완료 시간·사용자 전체의 P95가 아니다. `over_16ms`는 16.67ms를 넘은 메인 스레드 작업 개수일 뿐, 기기 주사율을 고려한 공식 jank 판정이나 비율이 아니다. S21은 높은 주사율로 동작하므로 23ms도 부드러움의 보증은 아니다.

[frame-comparison.csv](./frame-comparison.csv)에 회차별 결과가 있다. 각 `evidence/chat-paired-*` 폴더에는 `trace.perfetto-trace`(원본), `frames.csv`(프레임 목록), `phase.json`(시점), `pid.txt`, `thermal.txt`, `chat-gfx.txt`(앱 창별 플랫폼 통계)가 있다. gfxinfo의 제한된 최근 프레임 버퍼를 전체 시나리오로 확대 해석하지 않는다. 중첩 slice 시간도 합산하지 않는다.

## 계측 세 가지의 역할

1. **JankStats:** Activity Window의 프레임을 `JankReporter`로 집계한다. 페이지·스크롤·백그라운드 경계에서 버킷을 끝내며 페이지 귀속은 reporter의 페이지 스택이 정한다. 별도 Dialog Window였던 채팅 프레임은 Activity의 JankStats로 전부 볼 수 없었다. 이번 같은 Activity 시트는 이 창 경계를 없앤다. JankStats의 집계·전송 알고리즘은 수정하지 않았다.
2. **Perfetto와 임시 Trace:** 실제 긴 프레임을 창 생성·재배치·Compose·텍스트 배치로 분해했다. 진단 때 ViewModel 생성·시트 배선·화면·입력바에 넣은 임시 `android.os.Trace`와 Back 진단 로그는 최종 제품 코드에서 모두 제거했다. 위 전후 비교의 근거는 Perfetto이며 디버그 로그 타이밍으로 개선율을 계산하지 않았다.
3. **Baseline Profile와 Macrobenchmark:** 실제 시작→할 일→채팅 여정으로 26,723개 규칙을 생성했다. `includeInStartupProfile=true`로 수집한 startup 원본을 소비 규칙에 따라 baseline/startup 양쪽 파일에 반영했다. 두 파일이 같은 것은 의도된 결과다. 필수 화면 대기는 실패를 명시하고, 채팅이 idle이 된 뒤 닫도록 보강했다. 새 `ChatEntryBenchmarks`는 프로세스 재시작 뒤 첫 진입만 `FrameTimingMetric`으로 5회 측정한다. 닫는 프레임은 다음 setup/최종 정리로 분리한다. 프로필이 없으면 실패하는 `BaselineProfileMode.Require`를 사용한다.

Macrobenchmark는 계측을 허용한 **devBenchmarkRelease**에서 별도로 실행한다. 위 devRelease 전후 표와 지표·빌드가 다르므로 숫자를 합치거나 직접 비교하지 않는다. 앱 데이터를 유지하기 위해 빌드 후 APK를 수동 덮어 설치하고, 특정 클래스만 `am instrument`로 실행했다. Gradle 연결 테스트의 설치·정리 과정에 데이터 보존을 맡기지 않았다.

## 코드와 검증 기록

- [JankStats 배선](https://github.com/ams-3-idiots/untangle-android/blob/2073ef84f1120dc5e11d78a23198f2199b231bbd/app/src/main/java/com/untangle/app/di/JankStatsModule.kt), [집계기](https://github.com/ams-3-idiots/untangle-android/blob/2073ef84f1120dc5e11d78a23198f2199b231bbd/core/ui/src/main/kotlin/com/untangle/core/ui/jank/JankReporter.kt), [화면·스크롤 태그](https://github.com/ams-3-idiots/untangle-android/blob/2073ef84f1120dc5e11d78a23198f2199b231bbd/core/ui/src/main/kotlin/com/untangle/core/ui/JankStatsExtensions.kt)
- [프로필 수집 여정](https://github.com/ams-3-idiots/untangle-android/blob/2073ef84f1120dc5e11d78a23198f2199b231bbd/baselineprofile/src/main/kotlin/com/untangle/baselineprofile/BaselineProfileGenerator.kt), [채팅 진입 벤치마크](https://github.com/ams-3-idiots/untangle-android/blob/2073ef84f1120dc5e11d78a23198f2199b231bbd/baselineprofile/src/main/kotlin/com/untangle/baselineprofile/ChatEntryBenchmarks.kt), [키보드·Back·닫기 실기기 테스트](https://github.com/ams-3-idiots/untangle-android/blob/2073ef84f1120dc5e11d78a23198f2199b231bbd/baselineprofile/src/main/kotlin/com/untangle/baselineprofile/ChatSheetInteractionTest.kt)
- [APK·프로필 SHA-256](./build-inputs.json), [기기 동작 검사](./after-ui/checks.json), [최종 빌드 로그](./logs/chat-final-build.log)

단일 S21과 현재 계정 데이터의 결과다. 여러 기기·대량 대화·대량 할 일·계획 블록·API 28/29의 동일 개선 폭은 측정하지 않았다. 녹화는 시각 확인용이며 프레임 수치의 근거가 아니다.
