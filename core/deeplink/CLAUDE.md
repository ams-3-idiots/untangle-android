# :core:deeplink — 외부 진입 링크 계약 (출처와 목적지 사이의 중립 지대)

> 의존성·경계 규칙 정본: `.claude/skills/module-dependency-contract`. 외부 진입 링크 불변식 정본: `.claude/skills/navigation-conventions` §B.

## 역할
- 알림·위젯(출처)이 링크를 만들고 목적지 피처가 그 링크를 탭 키로 바꾸는 **인터페이스만** 둔다. 구현은 목적지 피처가 갖는다(`feature:plan:impl`의 `PlanEntryLinks`).
- 출처는 링크 문자열도 탭 키도 모르고(탭 키를 만들려면 `core:navigation`과 목적지 api에 의존해야 하는데 계약이 금지한다), app은 링크 형식·출처 이름·요청 타입을 모른다. 링크 형식을 바꾸거나 진입을 더하는 일이 목적지 피처 안에서 끝나게 하는 것이 이 모듈의 존재 이유다.
- 핸들러끼리 패턴의 scheme·host가 겹치면 안 된다. app의 `EntryLinkHandlersTest`가 잠근다.
- **출처 이름과 진입 값은 `Source` 하나가 갖는다**(`value`가 링크에 싣는 출처 이름). `PlanLinks.today`·`add`는 `Source.Widget`만 받는다.
- **위젯 종류 목록은 `WidgetKind` 하나다** — 항목마다 wire 값(계측 값, 두 플랫폼 공통)과 할 일을 그리는지 여부. `Source.Widget.kind`가 그 종류를 싣고 기본값은 `Today`다(종류가 없던 저장 백스택·링크가 오늘 위젯으로 읽힌다). 항목 이름도 백스택에 남아 아래와 같은 제약을 받는다.
- plan api의 `PlanRequest.source`가 같은 `Source`를 싣는다. 타입 이름이 저장되는 백스택에 남으므로(`@SerialName` 없음), 릴리스에 실린 뒤에는 이름·패키지를 바꾸면 저장된 백스택을 읽지 못한다.

## 여기 두지 않는 것
- 패턴·링크 타입·해석·진입 값 파라미터 이름 → 목적지 피처(`feature:plan:impl`). 탭 키·요청 타입 → 목적지 api(`PlanNavKey`·`PlanRequest`는 plan api).

## 의존성
- 내부 모듈 의존 **0**. 외부는 `api(androidx.navigation3.runtime)` 하나다 — `EntryLinkHandler.match`가 `NavKey`를 돌려줘 시그니처에 뜬다.
- 플러그인 `untangle.android.library`와 kotlin serialization(`Source`가 `@Serializable`), namespace `com.untangle.core.deeplink`(`android.net.Uri`를 쓰는 Android 모듈이다).
- 이 모듈을 의존하는 곳은 링크를 만드는 출처(`feature:notification`·`feature:widget`), 링크를 해석하는 plan impl, `Source`를 `PlanRequest`에 싣는 plan api, app이다.
