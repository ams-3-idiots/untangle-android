# :core:ui — 여러 피처가 공유하는 stateful 컴포넌트

> 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할·경계
- designsystem 아톰과의 구분선은 **상태·조합의 유무**이지 도메인 결합이 아니다 — 이 모듈도 도메인 타입은 모른다.
- **도메인 타입은 시그니처에 올라올 수 없다**: core는 feature를 의존할 수 없고(계약 §1.2) 공유 도메인 버킷도 없다. 컴포넌트는 원시값·리소스 id·slot만 받아 그린다. 도메인 enum을 받아야 하는 경계는 그 enum을 소유한 피처가 갖는다.
- **소비 피처가 하나면 조합 컴포넌트라도 여기 올라오지 않는다** — 2번째 소비자가 생길 때 승격한다.

## 여기 두는 것
| 자리 | 제약 |
| --- | --- |
| `component/` 공유 컴포넌트 (`UntangleInputBar`·`UntangleCheckRow`·`UntangleScreenHeader`·`UntangleReportSheet`·상태 뷰 2종(빈·로딩)+`StatusColumn`·`AttributePicker`(`AttributeChip` 칩 바탕·`MemoToggleChip`·`EstimatePickerChip` 포함)) | 값 전부 hoisted, 문구·아이콘·콜백은 호출부가 넘긴다. 저장·포커스 타이밍 같은 **정책은 컴포넌트가 갖지 않는다**(계약 세부는 각 파일 KDoc). |
| `estimateLabel(minutes)` (`AttributePicker.kt`) | 분 → 라벨 변환의 **앱 전체 단일 구현**. 소비처(todo·chat)는 이 함수를 호출할 뿐 자체 포맷을 두지 않는다 — 벌이 갈리면 홈 카드와 시트 칩이 같은 값을 다르게 표기한다. 문구가 리소스라 `@Composable`이다. |
| `WheelColumn(width, items, selected, onSelect, label)` · `WHEEL_POPUP_HEIGHT`·`WHEEL_POPUP_PADDING` · `clockHour12`·`isAfternoon` (`WheelColumn.kt`) | 휠 팝업의 한 열과 치수. `WheelColumn`과 두 상수는 `DurationWheelPopup`과 plan의 `ClockWheelPopup`이 함께 쓴다. `clockHour12`·`isAfternoon`은 12시간제 시각 라벨을 만드는 todo `AttributeChips.kt`와 plan `PlanAddSheet.kt`가 쓴다. 문구는 호출부가 넘긴다. |
| `DurationWheelPopup(minutes, maxHours, zeroAsNull, onSelect, onDismissRequest, minuteStep)` (`DurationWheelPopup.kt`) | 시간·분 길이 휠 팝업. 소요시간(12시간·5분 눈금·0이면 null, todo·plan 수정 시트)과 알림 간격(23시간·1분 눈금·0은 0, plan)이 인자만 달리해 쓴다. |
| `component/UiTextExtensions.kt` | `core:common`이 compose-free라 ViewModel·Repository가 만든 문구는 해석되지 않은 `UiText`로 올라오고, 푸는 일은 이 층이 한다(`asString()`=컴포지션 / `resolve(context)`=코루틴). |
| `AnalyticsExtensions.kt` | `LocalAnalyticsHelper`·`LocalSessionRecorder`는 **fallback 없음**(미제공 시 `error`). `TrackScreenViewEvent`가 GA4와 세션 리플레이를 **한 자리에서** 몬다 — 같은 화면이 두 이름을 가지면 나중에 둘을 조인할 수 없다. 기본값·이벤트 이름은 `AnalyticsExtensionsTest`가 잠근다. |
| `JankStatsExtensions.kt` + `jank/` 패키지 | 집계형 수집기(`JankReporter`·`LocalJankReporter` + `src/debug`=logcat / `src/release`=no-op `@Binds` sink). 이 모듈이 `untangle.android.hilt`를 적용하는 이유다. |

- **계측 호출은 Route/호스트 컴포저블에 둔다** — CompositionLocal이 fallback 없이 사는 조건이다. stateless 화면에 넣으면 그 화면의 프리뷰가 provider를 요구해 깨진다. Compose 테스트는 명시적으로 provide해야 하고, app이 `MainActivity.setContent`에서 Hilt 인스턴스를 provide한다.

## 여기 두지 않는 것
- stateless 아톰·테마 → `core:designsystem`.
- 한 피처만 쓰는 컴포넌트 → 그 피처 `presentation/`.
- 도메인 enum ↔ 색/문구 매핑 → 그 enum을 소유한 피처. designsystem이 순수 색 슬롯(`priorityHigh/Medium/Low`)만 노출하는 것과 짝이다.
- ViewModel·도메인 규칙·데이터 접근 → `core:common` / 피처 `domain`·`data`.

## 의존성
- 의존 가능: `:core:common`, `:core:designsystem`(implementation), `:core:analytics`(**api**), `androidx.metrics.performance`(**api**).
- 두 `api`는 취향이 아니다 — `AnalyticsHelper`·JankStats 타입이 이 모듈 확장의 public 시그니처에 올라가 소비자가 타입을 보지 못하면 호출할 수 없다. 계측 seam 자체는 compose-free로 `:core:analytics`에 남고 **Compose 결합분만** 여기 온다.
- 금지: `:core:navigation`, data 계층, 모든 `:feature:*`·`:app`.
- 소비처: 모든 `:feature:*`와 `:app`(공유 컴포넌트 · jank/analytics 확장).

## 함정
- ⚠️ 시트 안의 포커스·키보드 핸들(`LocalFocusManager`·`LocalSoftwareKeyboardController`)은 **반드시 시트 콘텐츠 안에서** 읽는다 — `ModalBottomSheet`은 자체 window라 바깥에서 읽은 핸들은 메인 window를 가리켜 IME를 내리지 못한다. 내릴 때 순서는 `hide()` → `clearFocus(force = true)`(hide는 입력 세션 위임이라 포커스를 먼저 풀면 no-op).
