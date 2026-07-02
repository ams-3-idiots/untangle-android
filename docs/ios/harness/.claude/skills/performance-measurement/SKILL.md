---
name: performance-measurement
description: "Untangle iOS 성능 측정 플레이북의 정본 — Android `performance-measurement`의 iOS 대응(가이드 §10). JankStats에 단일 iOS 대체가 없어 4도구로 나뉜다: (A) 프레임/hitch = MetricKit(`MXMetricManager`·`scrollHitchTimeRatio`) + Firebase Performance(자동 slow/frozen) + 선택적 게이트 CADisplayLink + UI `.trackScroll`, (B) 시작 = 정직한 공백(Baseline Profile 대응 없음, iOS 메커니즘 상이), (C) TTI/커스텀 구간 = `OSSignposter` seam. performance-engineer가 성능 작업 전 반드시 Read. '성능 측정', 'jank', '프레임 드랍', '스크롤 버벅임/hitch', 'MetricKit', 'Firebase Perf', 'CADisplayLink', 'OSSignposter/signpost', '콜드 스타트/시작 시간', 'TTI', '페이지 로딩 시간', '성능 개선' 요청 시 + 후속(재실행/수정/보완/추적 지점 추가) 시 반드시 사용. 경계: 빌드 검증은 build-check(현 하네스는 module-integration-qa의 tuist build/xcodebuild), 화면 시각 검증은 verify-screen, 제품 이벤트 계측(logEvent)은 AnalyticsKit(analytics-engineer) 소관 — 이 스킬은 프레임·시작 시간·로딩 시간 측정만 다룬다."
---

# Performance Measurement — iOS 성능 측정 플레이북 정본

Android `performance-measurement` 스킬(JankStats 집계 · Baseline Profile/Macrobenchmark · TTI seam)의 **iOS 대응**. 정본 매핑은 `docs/ios/iOS-Porting-Guide.md` **§10(성능)**. **iOS엔 JankStats처럼 실시간·프레임별·프로덕션 콜백이 하나로 없다** — 4개 도구로 나뉘며 각 도구의 역할·한계·게이트를 명확히 분리해 배선한다.

**각 항목의 상태 라벨(✅ 배선됨 / ⛔ 현재 미배선 — 도입 시)을 혼동하지 마라** — 미배선 항목을 "이미 있다"고 보고하거나, 요청 없이 선제 구현하지 마라. 실코드 상태를 먼저 확인하고 보고한다(현재 iOS 저장소는 부트스트랩 단계라 성능 배선은 앵커 주석만 있는 미배선 상태다 — 아래 현황 참조).

## 현황 요약 (실코드 확인 기준 — 2026-07-02)

| 축 | 도구 | 상태 | 위치(앵커/예정) |
|---|---|---|---|
| A. 프레임/hitch | MetricKit 구독 | ⛔ 미배선 — 도입 시 §A-1 | `App/Sources/App/App.swift` "보류" 주석(Firebase/MetricKit 훅) → `App/Sources/App/PerformanceMonitor.swift`(예정) |
| A. 프레임/hitch | Firebase Performance | ⛔ 미배선 — 도입 시 §A-2 | `Tuist/Package.swift`에 "Analytics/Performance — Firebase" 주석만(product 미링크) |
| A. 프레임/hitch | CADisplayLink 실시간 모니터(선택) | ⛔ 미배선 — 필요 시에만 게이트 도입 §A-3 | `PerformanceMonitor.swift`(예정) |
| A. 프레임/hitch | UI `.trackScroll` 확장 | ⛔ 미배선 — 도입 시 §A-4 | `core/UI/Sources/UI/UI.swift`에 "`PerformanceExtensions.swift (.trackScroll)` — performance-engineer 소유" 앵커 주석 → `core/UI/Sources/UI/PerformanceExtensions.swift`(예정) |
| B. 시작(startup) | (Baseline Profile 대응 없음) | ⛔ **iOS 직접 대응 없음** — 정직한 공백 §B | Instruments App Launch + MetricKit `MXAppLaunchMetric`(프로덕션 시작 신호) |
| C. TTI/커스텀 구간 | `OSSignposter` seam | ⛔ 미배선 — 개발용 구간 마킹은 도입 가능, 프로덕션 TTI 집계는 보류 §C | `core/UI/Sources/UI/PerformanceExtensions.swift`(signpost 헬퍼, 예정) |

> Android 대비: Android는 JankStats 집계형(✅)·Baseline Profile/Macrobenchmark(✅ `:baselineprofile`)가 구축돼 있으나 iOS는 (a) 프레임 신호가 4도구로 분산되고 (b) **Baseline Profile 동형이 없다**(§B). TTI seam은 Android가 "도입 보류(사용자 결정)"인 것과 동일한 posture를 iOS도 따른다(§C).

## 결정(가이드 §10) — 무엇을 언제 켜는가

- **대부분의 앱은 MetricKit(무료·정확·일일 집계) + Firebase Performance(자동 slow/frozen)로 충분**하다. 이 둘을 기본으로 배선한다.
- **실시간 프레임 신호가 꼭 필요할 때만** CADisplayLink 모니터를 추가하되 **debug 빌드 또는 샘플%로 게이트**한다(`.main` 런루프만, 백그라운드 진입 시 중지). JankStats가 공짜로 주던 실시간 콜백을 이걸로 대체한다 — 상시 프로덕션 활성화는 배터리/성능 비용이라 금지.
- **두 지표축을 리포팅에서 화해시킬 것**: MetricKit hitch = `scrollHitchTimeRatio`(ms/s, "구간당 jank" 개념) vs Firebase Perf = slow/frozen frame **%**. 단위·집계 주기가 달라 그대로 비교 불가 — 리포트에 축을 병기하고 리프레시레이트 보정 주석을 단다.

> **연구 교정 2건(반드시 반영):**
> 1. MetricKit엔 `hangTimeRatio`가 **없다** → 행 시간은 `histogrammedApplicationHangTime`(히스토그램)을 쓴다.
> 2. `FirebaseAnalyticsSwift`는 **없다**(Firebase 11에서 제거) → `FirebaseAnalytics`를 쓴다. (이벤트 계측 자체는 AnalyticsKit/analytics-engineer 소관 — 이 스킬은 성능 product만 다룬다.)

---

## A. 프레임/hitch 모니터링

JankStats "구간당 jank 수집 → 집계 보고"의 iOS 대응. 실시간 신호가 하나로 없으므로 **프로덕션 집계(MetricKit) + 턴키 자동 계측(Firebase Perf)**를 기본으로 깔고, 실시간이 필요할 때만 CADisplayLink를 게이트로 얹는다.

### A-1. MetricKit (프로덕션 집계 — App 소유)

- App에서 `MXMetricManagerSubscriber`를 구현해 `MXMetricManager.shared.add(subscriber)`로 구독한다(진입점/`AppDelegate`에서 1회). 배치는 `App/Sources/App/PerformanceMonitor.swift`.
- 핵심 지표: `MXAnimationMetric.scrollHitchTimeRatio`(ms/s) = JankStats "구간당 jank" 개념 대응. 앱 실행·응답성·종료·메모리·진단(crash/hang) 페이로드도 함께 수신한다.
- 행(hang) 시간은 `histogrammedApplicationHangTime`(히스토그램) — `hangTimeRatio`는 존재하지 않는다(교정 1).
- **한계: ~하루 1회 집계**라 실시간이 아니다. 개발 중 즉시 피드백엔 부적합(그건 Instruments·CADisplayLink 담당).
- **시뮬레이터에서는 페이로드가 오지 않는다** → 실기기 또는 Xcode의 debug 시뮬레이트 트리거로 검증하고 그 사실을 `perf-setup.md`에 명시한다.

### A-2. Firebase Performance (자동 프레임 — App 타깃 전용)

- 화면별로 **slow(>16ms) / frozen(>700ms) 프레임을 자동 계측**한다. 가장 턴키하고, Untangle이 이미 Firebase(Analytics)를 쓰므로 통합 비용이 낮다.
- product는 `tuist-architect`에게 요청해 **App 타깃에서만 링크**한다(피처/코어 누설 금지 — 의존성 계약). Firebase SPM 통합은 `-ObjC` 링커 플래그가 필요하다(`Tuist/Package.swift` 주석 참조).
- 부트스트랩은 `FirebaseApp.configure()`(`AppDelegate`) **이후** `PerformanceMonitor`에서 시작. `AppDelegate`/진입점 편집은 `feature-engineer`(App 소유)와 조율한다.
- **주의: 60Hz 가정**이라 ProMotion(120Hz) 기기에서 임계(16ms)가 왜곡된다. 리포트에 ProMotion caveat + 리프레시레이트 보정 주석을 단다. (대안: Sentry는 실제 리프레시레이트를 감지해 120Hz 정확 — 채택은 미확정, 참고만.)

### A-3. CADisplayLink 실시간 hitch 모니터 (선택 — 게이트 필수)

- **유일한 실시간 프로덕션 프레임 신호.** JankStats가 공짜로 주던 실시간 콜백을 직접 구현하는 것이라 집계/업로드 파이프라인은 **DIY**다.
- 반드시 게이트: **debug 빌드 또는 샘플%**로만 활성화, **`.main` 런루프에만** 등록, **백그라운드 진입 시 `invalidate()`/중지**. 상시 프로덕션 활성화 금지(비용).
- 배치: `App/Sources/App/PerformanceMonitor.swift`. 업로드 sink는 원격 연동 확정 전까지 no-op seam까지만 — 전송은 `network-engineer`의 전송 계층(`HTTPClient`)과 협의(Android JankReporter의 Release=no-op sink 철학과 동일).

### A-4. UI `.trackScroll` / OSSignposter 확장 (core:UI 소유 파일)

- `core/UI/Sources/UI/PerformanceExtensions.swift`에 `.trackScroll(_:)` 뷰 수식어 = Android `TrackScrollJank` 대응. 스크롤 구간을 `OSSignposter` interval로 태깅(begin/end)해 Instruments에서 가시화하고, CADisplayLink 모니터가 켜져 있으면 스크롤 구간 귀속에 쓴다.
- 이 확장은 시스템 `os` 프레임워크(OSSignposter)만 사용 → **모듈 그래프 변경 없음**(외부 패키지·타 모듈 의존 추가 불필요).
- 소유 경계: `core/UI` 모듈 자체는 `core-foundation-engineer` 소유지만 **성능 확장 파일(`PerformanceExtensions.swift`)은 performance-engineer 소유**다(UI.swift 앵커 주석 참조). 파일 단위로만 건드리고 충돌을 피한다.

---

## B. 시작(startup) — 정직한 공백 (Baseline Profile 직접 대응 **없음**)

**Android의 Baseline Profile / Macrobenchmark(`:baselineprofile`)에는 iOS 직접 대응이 없다.** Baseline Profile은 **ART(Android Runtime)의 AOT 프리컴파일**에 특화된 메커니즘이라 iOS 런타임에 그대로 옮겨오지 않는다. **가짜 baseline-profile 동형을 만들지 마라.**

- iOS 시작 최적화는 **다른 메커니즘**을 쓴다: dyld 프리링킹/`DYLD_PRINT_STATISTICS`, order files(심볼 정렬), `+load`/전역 초기화 회피·지연 초기화(lazy init), 프리워밍(prewarming) 활용. 이들은 벤치마크 모듈이 아니라 코드/링커 튜닝 영역이다.
- **프로덕션 시작 신호**: MetricKit `MXAppLaunchMetric`(콜드/리줌 시작 시간 히스토그램) — §A-1의 MetricKit 구독으로 이미 수신한다. **개발용 프로파일링**: Instruments의 **App Launch** 템플릿(+ Time Profiler)로 시작 구간을 분해한다.
- **벤치마크 UI-테스트 타깃을 도입한다면**(XCTest `measure`/`XCTApplicationLaunchMetric` 기반 launch 벤치마크), Android `:baselineprofile`이 **제품 의존성 그래프 밖**에 사는 것과 동일하게 **제품 그래프 밖 계측 타깃**으로 격리한다(어떤 feature/core도 이 타깃에 의존 금지, 이 타깃은 App만 구동) — 의존성 계약 §"제품 그래프 밖 계측 모듈" 규칙을 따른다. 현재는 미도입이며, 도입 시 계약 갱신 + iOS parity 필수.

> 요약: "시작 성능"은 iOS에서 **측정(MetricKit/Instruments) + 코드/링커 튜닝**으로 다루지, Android식 Baseline Profile 산출물로 다루지 않는다. 이 공백은 의도된 것이며 메우려 하지 마라.

---

## C. TTI / 커스텀 구간 — `OSSignposter` seam

Android의 **JankStats 커스텀 상태 주석 + TTI(페이지 로딩 타임라인) seam** 대응. iOS에선 `OSSignposter`(iOS 15+)가 두 역할을 겸한다.

- **커스텀 구간 마킹(개발용, 도입 가능)**: todo 로드·chat 전송 등 도메인 구간을 `OSSignposter`의 interval(`beginInterval`/`endInterval`) 또는 `os_signpost`로 표시해 Instruments에서 타임라인으로 본다. 페이지/구간 이름은 **피처가 소유**(중앙 enum 아님) — Android "도메인은 피처 소유" 원칙과 동형. seam은 `core/UI/Sources/UI/PerformanceExtensions.swift`에 헬퍼로 노출(§A-4와 같은 파일, `os` 프레임워크만).
- **TTI(프로덕션 로딩 시간 집계) — 보류**: 실사용자 로딩 성능을 집계·업로드하는 파이프라인은 **DIY**이며, Android TTI seam이 "도입 보류(사용자 결정, 2026-07-02)"인 것과 **동일한 posture**를 따른다. 도입 판단 기준도 동일: **원격 연동·실데이터 로딩이 확정된 후**(현재는 로컬 GRDB seed뿐이라 측정할 원격 로딩이 없다). 조건이 충족되더라도 **사용자 재논의 없이 착수하지 않는다** — 개발용 signpost 마킹까지만 유지.
- TTI seam이 언젠가 도입되면 Reporter/sink는 빌드타입 교체(Debug=Instruments/log, Remote=no-op→전송)로 하고 전송은 `network-engineer`와 협의(AnalyticsKit/JankReporter의 seam 철학과 일치).

---

## 소유 파일 · 배선 위치 (드리프트 주의)

| 파일 | 소유 | 내용 |
|---|---|---|
| `App/Sources/App/PerformanceMonitor.swift` | performance-engineer | MetricKit 구독(`MXMetricManagerSubscriber`) · Firebase Perf 부트스트랩 · (선택)CADisplayLink 모니터 |
| `core/UI/Sources/UI/PerformanceExtensions.swift` | performance-engineer(파일 단위) | `.trackScroll(_:)` · OSSignposter interval 헬퍼(`os` 프레임워크만) |
| `App/Sources/App/App.swift`(`UntangleApp`)·`AppDelegate` | feature-engineer(공유) — 성능 훅 **부분만** performance-engineer | `FirebaseApp.configure()` 이후 Perf 시작 훅 · MetricKit `add(subscriber:)` 훅 |
| `_workspace/contracts/perf-setup.md` | performance-engineer | 셋업 위치·확장 API(`.trackScroll`)·지표축(hitch ms/s vs slow/frozen %)·업로드 계획 기록 |

- **의존성 규칙**: MetricKit·OSSignposter·CADisplayLink는 시스템 프레임워크(모듈 의존 아님). Firebase Perf는 **App 타깃에서만** 링크(피처 누설 금지). UI signpost 확장은 `os`만 → **모듈 그래프 불변**. 즉 이 스킬의 작업은 의존성 매트릭스를 바꾸지 않는다(§B 벤치마크 타깃을 신설할 때만 계약 갱신 필요).
- **동시 편집 충돌**: App 진입점(`UntangleApp`/`AppDelegate`)은 feature-engineer 소유 공유 파일 — 성능 훅 삽입 전 반드시 조율(또는 훅 삽입을 위임하고 패치 범위 합의).

## 공통 마무리 규칙

- 코드 변경을 동반한 작업은 완료 전 **빌드 검증**을 거친다 — `build-check` 스킬(현 하네스엔 미존재 시 `module-integration-qa`의 `tuist build`/`xcodebuild -scheme App` + `tuist generate` green)로 확인.
- **화면 시각 검증**은 `verify-screen` 소관 — 이 스킬은 픽셀/레이아웃을 다루지 않는다.
- **제품 이벤트 계측**(`logEvent`/screenView)은 `AnalyticsKit`(analytics-engineer) 소관 — 이 스킬은 **프레임·시작 시간·로딩 시간 측정**만 다룬다. Firebase Perf(성능 product)와 Firebase Analytics(이벤트 product)를 혼동하지 마라.
- 카탈로그/외부 product 추가(firebase-ios-sdk Performance 등)는 `tuist-architect`, 원격 전송 sink는 `network-engineer`와 협의.
- 이미 셋업돼 있으면 **재작성 금지** — 요청된 추적 지점(새 화면·스크롤·커스텀 signpost 구간)만 확장 추가한다.
- MetricKit은 시뮬레이터에서 페이로드가 오지 않는다 — 실기기/debug 트리거로 검증하고 그 사실을 `perf-setup.md`에 명시한다.
