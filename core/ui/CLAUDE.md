# :core:ui — 여러 피처가 공유하는 stateful 컴포넌트

> 정본: 의존성·경계 규칙의 단일 출처는 `.claude/skills/module-dependency-contract`. 이 파일은 그 요약 + 이 모듈의 역할 안내다.

## 역할
- 2+ 피처가 공유하는 **stateful 컴포넌트**의 자리. designsystem 아톰과의 구분선은 **상태·조합의 유무**이지 도메인 결합이 아니다 — 이 모듈도 도메인 타입은 모른다(볼 수 없다).
- designsystem 아톰을 조합해 상위 UI를 만든다(예: `UntangleDetailSheet`·`UntangleCheckRow`·`UntangleEmptyState`).
- 공유 조합 컴포넌트 `component/` 패키지(TEA-326): `UntangleInputBar`(입력바 — 바가 언제나 필드 상태(`TextFieldValue`)를 소유한다: 조합 범위를 든 쪽만 필드를 비울 수 있으므로 **두 모드 모두 클리어는 바가 한다**. `value`/`onValueChange` 둘 다 주면 **controlled**로 바깥에 평문을 통지할 뿐이고, 전송 후 비우는 것은 여전히 바다[#294 개정 — 조합 범위를 아톰에서 걷어내며 계약이 옮겨왔다]; chat/todo 입력바; `focusRequester`(옵션)를 주면 **호출부가** 원하는 시점에 필드를 포커스 — 포커스 **타이밍 정책은 컴포넌트가 갖지 않는다**[#145에서 구 `autoFocus`(첫 프레임 요청) 대체: 시트 진입 애니메이션과 겹쳐 "시트→키보드→시트"로 보였고, 언제 포커스할지는 시트 안착을 아는 호출부만 판단할 수 있다])·`UntangleCheckRow`(stateless — 체크박스+제목+옵션 trailing 슬롯)·**상태 뷰 3종**(#77, 정본 정합 #98): `UntangleEmptyState`(빈 — **탱글 마스코트 `TangleFace`** 일러스트 기본, `useMascot=false`면 아이콘서클 폴백)·`UntangleErrorState`(에러/오프라인 콜드 뷰 + 재시도 버튼, danger 아이콘서클)·`UntangleLoadingState`(**로딩 점 `UntangleLoadingDots`** + 옵션 캡션) — 셋 다 도메인-free(아이콘·문구·`onRetry`를 파라미터로 호이스트), Empty/Error는 slot 기반 `internal StatusColumn` 헬퍼(`UntangleStatusView.kt`, 일러스트=마스코트/아이콘서클 교체) 공유. **상세 편집 셸(#84)**: `UntangleDetailSheet`(도메인-free slot 기반 상세 편집 바텀시트 — header + 옵션 `headerMenu` 슬롯 · 옵션 체크(`checked`=null이면 미표시, 틴트 없는 아톰 기본색 #138) + inline title(title1) · inline 메모(multiline) · chip row · `content` 슬롯; 값 전부 hoisted, 저장 정책=호출부; 소비자=feature:todo 상세 시트·feature:chat 카드 상세). **키보드 규약(#145)**: 제목은 IME 액션 `Done`(✓ — Enter가 줄바꿈을 넣지 않는다; `singleLine`은 false 유지라 긴 제목 wrap은 그대로, 물리 키보드/붙여넣기 개행은 `onValueChange`에서 공백으로 접음) · 메모는 **Enter=줄바꿈 유지** · 셸 어디든 **빈 여백 탭 = 키보드 내림**. ⚠️ 포커스/키보드 핸들(`LocalFocusManager`·`LocalSoftwareKeyboardController`)은 **반드시 시트 콘텐츠 안에서** 읽는다 — `ModalBottomSheet`은 자체 window(별도 `AndroidComposeView`)라 바깥에서 읽은 핸들은 메인 window를 가리켜 IME를 내리지 못한다(#145 실측). 내릴 때 순서도 `hide()` → `clearFocus(force = true)`(hide는 입력 세션 위임이라 포커스를 먼저 풀면 no-op)와 그 chip row가 쓰는 **picker chips**(`AttributePicker.kt`): `EstimatePickerChip`(`Int?` 분 기반)·`AttributeDropdownMenu<T>`(제네릭)·`PickerOption<T>`(+`ESTIMATE_PRESETS`=`[5,10,15,30,45,60,90,120]` 헬퍼) + `MemoToggleChip`(메모 추가/메모 토글 칩, #98). **`EstimateWheelPopup`**(#294) — 소요시간 Pill 앵커 팝업. `core:designsystem`의 `UntangleWheelPicker`를 **시간·분 두 열**로 세운다(`HOUR_OPTIONS` 0~12 · `MINUTE_OPTIONS` 0·5·10·15·30·45 — 분 눈금은 드롭다운과 같고, 시간 열이 따로 있으니 60분 이상은 여기 없다). 둘 다 0이면 미설정(`null`)이다. `DropdownMenu` 기반이되 휠을 **고정 크기로 감싼다** — 메뉴 내부 `Column`이 강제하는 `.width(IntrinsicSize.Max)`(LazyColumn은 인트린식 측정을 지원하지 않아 크래시)와 `.verticalScroll(...)`(자식을 무제한 높이로 측정해 휠의 220dp 기본값 폴백을 유발)이 그대로 내려가지 않도록 그 두 질의를 고정값으로 끊는 것이다. 앵커 정렬을 `Popup(alignment)`로 직접 잡으면 팝업이 앵커 위로 올라가 화면 밖으로 잘린다(실측). 하이라이트 띠는 두 열에 걸쳐 **부모가 하나로** 그린다(휠의 `showHighlight = false`) — 열마다 그리면 가운데가 갈라져 보인다. **신고/피드백 셸(#91)**: `UntangleReportSheet`(도메인-free 모달 — 유형 드롭다운[필수, 빈 제출 불허]+멀티라인 세부 입력[선택]+고지 캡션+취소/제출; `title`·`typeOptions`·`notice`를 전부 호출부가 넘겨 진입점마다 다른 문구를 쓴다; 소비자=feature:chat 응답 신고·feature:settings 피드백 보내기 — TEA-326 "2번째 소비자 시 승격" 기준). **예상 시간 표기 정본 = `estimateLabel(minutes)`(#229)** — 분을 라벨로 옮기는 앱 전체의 단일 구현(30분 단위는 "N.5시간" — 90 → "1.5시간", 그 외 75 → "1시간 15분"·120 → "2시간"). 문구가 리소스라 `@Composable`이고, 소비처는 이 함수를 호출할 뿐 자체 포맷을 두지 않는다(과거 core:ui·feature:todo·feature:chat 3벌 중 core:ui만 "90분"으로 갈라져 홈 카드와 시트 칩이 같은 값을 다르게 표기했다). **`PriorityPickerChip`은 삭제됨(#138)** — 우선순위 UI가 제품에서 은퇴해 셸 chip row에서도 제거(`priority`/`onPriorityChange` 파라미터 삭제); `tasks.importance` 컬럼·서버 계약은 불변이라 저장은 계속되고 편집 경로만 끊겼다. designsystem 아톰을 조합하되 **도메인 타입은 import하지 않는다** — 컴포넌트는 원시값·리소스 id·slot만 받아 그린다. 우선순위 색 매핑(중요도 enum → `PriorityColors` 트리플)도 여기 없다: 그 enum을 소유한 각 피처가 자기 `presentation/component/PriorityColorMapping.kt`에 `internal` 확장으로 둔다(#243 — 중요도 enum이 피처 소유로 환원되어 이 모듈은 그 타입을 볼 수 없다). `UiPlaceholder`는 실컴포넌트 도입과 함께 제거됨(빈 상태 정본은 이제 `UntangleEmptyState`).
- JankStats 확장 + **집계형 jank 수집기(`jank/` 패키지, TEA-251)** 존재.

## 여기 두는 것
- 공유 stateful Composable(피처 2개 이상이 쓰는 것). **원시값·리소스 id·slot**만 파라미터로 받아 렌더한다 — core는 feature를 의존할 수 없고(계약 §1.2) 공유 도메인 버킷도 없으므로(#23·#243) 피처 도메인 타입은 시그니처에 올라올 수 없다.
- **화면 헤더** `UntangleScreenHeader`(뒤로가기 + 제목) — 백스택 목적지 상단의 공유 자리. 보관함·설정·개인정보 처리가 소비한다. `enabled=false`면 뒤로가기만 막고 제목은 남긴다(계정 삭제처럼 왕복 중 이탈이 서버·기기 상태를 갈라놓는 화면용).
- **`UiText` 해석** `component/UiTextExtensions.kt`: `@Composable fun UiText.asString(): String`. `core:common`은 compose-free라 리소스 조회를 못 해 ViewModel·Repository가 만든 문구를 **해석하지 않은 채**(`UiText`) 올려보내고, 푸는 일은 이 층이 한다(`Res`=`stringResource`, `Raw`=그대로). 인자 없는 `Res`는 `String.format`을 태우지 않는다 — 문구 속 `%`가 그대로 남아야 한다. **이 모듈이 소유할 수 있는 "값 → Compose" 경계의 형태**이기도 하다: 건너오는 값이 리소스 id라 도메인을 몰라도 풀 수 있다(도메인 enum을 받아야 하는 경계는 그 enum을 소유한 피처가 갖는다).
- **JankStats 확장** `JankStatsExtensions.kt`: `TrackScrollJank`·`TrackPageJank`·`rememberMetricsStateHolder`·`TrackJank`·`TrackDisposableJank`.
- **집계형 jank 수집기** `jank/` 패키지(TEA-251): `JankReporter`(@Singleton 버킷 집계)·`JankSnapshot`·`JankReport` sink(`src/debug`=logcat `@Binds` / `src/release`=no-op seam `@Binds` — core:analytics와 동일 분리)·`LocalJankReporter`(CompositionLocal). 이 때문에 이 모듈은 `untangle.android.hilt`를 적용한다.
- **analytics 확장** `AnalyticsExtensions.kt`: `LocalAnalyticsHelper`·`LocalSessionRecorder`(CompositionLocal, **fallback 없음** — 미제공 시 `error(...)`)·`TrackScreenViewEvent(screenName, screenClass = screenName)`·`AnalyticsHelper.logScreenView(...)`.
  - **계측은 Route/호스트 컴포저블에 둔다** — 그 둘이 fallback 없이 사는 조건이다. stateful이라 프리뷰 대상이 아니므로 프리뷰가 provider를 요구하지 않고, 반대로 stateless 화면에 계측을 넣으면 그 화면의 프리뷰가 깨진다(게이트 분기 화면 `SplashScreen`이 그 사례였고, 호출은 그 호스트인 `MainActivity`로 올라갔다). Compose 테스트는 명시적으로 provide해야 한다. 화면 진입 1회 발화는 **keyed `DisposableEffect`**가 보장한다(재구성마다 찍으면 view 수가 무한정 부풀어 오른다). app이 `MainActivity.setContent`에서 Hilt `AnalyticsHelper`·`SessionRecorder`를 provide.
- `TrackScreenViewEvent`는 **GA4와 세션 리플레이 양쪽을 한 자리에서** 몬다(#202) — 같은 화면이 두 이름을 갖는 순간 나중에 둘을 조인할 수 없다. 리플레이 쪽만 `onDispose`에서 `exitScreen`을 부르는데, 리플레이의 화면 이름은 이벤트가 아니라 **상태**라 떠나는 화면이 이름을 아래 화면에 돌려주지 않으면(챗 오버레이 닫힘) 이후 조작이 전부 오버레이에 귀속된다. 스택 관리는 seam 구현이 소유(core:analytics).
  - **wire 이름 함정**: `screen_view`의 파라미터는 `screen_name`/`screen_class`다. GA4·BigQuery 컬럼인 `firebase_screen`/`firebase_screen_class`를 클라이언트에서 넘기면 SDK가 `Name starts with reserved prefix`로 **거부**한다(에뮬 실측). 컬럼 이름은 SDK가 만든다.
  - `screen_class`는 `screen_name`과 **같은 값**으로 나간다(기본값 `screenClass = screenName`) — SDK 자동 채움은 우리 화면 이름 중 무엇도 아니고(Activity를 넣는데 이 앱엔 하나뿐), GA4 "페이지 및 화면" 리포트가 기본적으로 **screen class 기준**이라 미전달이면 전 화면이 한 행으로 합쳐진다.
  - `google_analytics_automatic_screen_reporting_enabled=false`(app 매니페스트)는 **다시 켜지 않는다** — 이름 없는 `origin=auto` 행이 되살아나 같은 이벤트명으로 섞이고, 명시 `screen_class`와 싸운다.

## 경계 — 모듈은 소유하되 아래 파일은 건드리지 않는다
- `JankStatsExtensions.kt` + `jank/` 패키지(빌드타입 소스셋 포함) → **jankstats-engineer** 소유.
- `AnalyticsExtensions.kt` → **analytics-engineer** 소유.
- 모듈(build.gradle·나머지 컴포넌트)은 core-foundation-engineer 소유. 위 확장 파일 내용은 전담 엔지니어가 작성.

## 여기 두지 않는 것
- stateless 아톰·테마 → `core:designsystem`. 한 피처 전용 컴포넌트 → 그 피처 `presentation/`.
- **도메인 enum ↔ 색/문구 매핑** → 그 enum을 소유한 피처 `presentation/component/`. designsystem이 순수 색 슬롯(`priorityHigh/Medium/Low`)만 노출하는 것과 짝이다.
- ViewModel/도메인 규칙/데이터 접근 → `core:common`/피처 `domain`/피처 `data`(Repository).

## 의존성 (build.gradle.kts + 계약 매트릭스 기준)
- 의존 가능: `:core:common`, `:core:designsystem`, `:core:analytics` (계약 §2, #23로 `core:model` 제거).
- **`:core:analytics`는 `api`로 노출**(#191) — Compose 계측 확장(`LocalAnalyticsHelper`·`TrackScreenViewEvent`)이 `AnalyticsHelper`를 이 모듈의 public 시그니처에 올리므로 소비자 컴파일에 그 타입이 필요하다. `:app`은 `AnalyticsHelper`·`SessionRecorder`를 컴포지션 루트에서 직접 주입받으므로 core:analytics 좌표를 명시 선언한다 — 이 전이 노출은 그와 별개로 core:ui 확장을 쓰는 모든 소비자에게 필요하다. 계측 seam 자체는 compose-free로 `:core:analytics`에 남고 **Compose 결합분만** 여기 온다.
- 외부: `androidx.metrics.performance`를 **api**로 노출 → JankStats 타입/확장이 소비자(피처·app)에 전이 가시.
- 금지: `:core:navigation`, data 계층, 모든 `:feature:*`·`:app`.

## 관례
- 플러그인: `untangle.android.library.compose` + `untangle.android.hilt`(jank 수집기용, TEA-251) (namespace `com.untangle.core.ui`).
- 컴포넌트는 상태를 hoisting하되 필요한 재사용 로직만 내부에 캡슐화.

## 관련 모듈
- `:core:designsystem` — 아톰·테마 공급원.
- `:feature:*`·`:app` — JankStats/analytics 확장과 공유 컴포넌트의 소비자.
