# :core:deeplink — 외부 진입 링크 계약 (출처와 목적지 사이의 중립 지대)

> 의존성·경계 규칙 정본: `.claude/skills/module-dependency-contract`. 외부 진입 링크 불변식 정본: `.claude/skills/navigation-conventions` §B.

## 역할
- 알림·위젯(출처)이 링크를 만들고 목적지 피처가 그 링크를 탭 키로 바꾸는 **인터페이스만** 둔다. 구현은 목적지 피처가 갖는다(`feature:plan`의 `PlanEntryLinks`).
- 출처는 링크 문자열도 탭 키도 모르고(탭 키를 만들려면 `core:navigation`에 의존해야 하는데 계약이 금지한다), app은 링크 형식·출처 이름·요청 타입을 모른다. 링크 형식을 바꾸거나 진입을 더하는 일이 목적지 피처 안에서 끝나게 하는 것이 이 모듈의 존재 이유다.

## 여기 두는 것
`EntryLinks.kt` 한 파일.

| 심볼 | 내용 |
| --- | --- |
| `EntrySource(value)` | 링크를 만든 출처(`WIDGET`·`NOTIFICATION`) |
| `PlanLinks` | 출처가 `EntrySource`와 진입 값을 넘겨 계획 탭으로 가는 `Uri`를 받는다(`today`·`add`·`task`) |
| `EntryLinkHandler` | 목적지 피처가 `patterns`와 `match(uri): NavKey?`로 자기에게 오는 링크를 탭 키로 바꾼다. app이 Hilt `Set<EntryLinkHandler>`로 모아 쓴다 |

- **핸들러끼리 패턴의 scheme·host가 겹치면 안 된다.** Hilt 집합은 순서가 없어 같은 링크가 어느 탭으로 갈지 정해지지 않는다. app의 `EntryLinkHandlersTest`가 잠근다.

## 여기 두지 않는 것
- 패턴·링크 타입·해석·진입 값 파라미터 이름 → 목적지 피처(`feature:plan`). 탭 키·요청 타입 → `core:navigation`.

## 의존성
- 내부 모듈 의존 **0**. 외부는 `api(androidx.navigation3.runtime)` 하나다 — `EntryLinkHandler.match`가 `NavKey`를 돌려줘 시그니처에 뜬다.
- 플러그인 `untangle.android.library`, namespace `com.untangle.core.deeplink`(`android.net.Uri`를 쓰는 Android 모듈이다).

## 소비처
- `feature:plan` — `PlanLinks`와 `EntryLinkHandler`를 한 클래스로 구현해 Hilt에 묶는다.
- `feature:widget`·`feature:notification` — `PlanLinks`로 링크를 만든다.
- `app` — `Set<EntryLinkHandler>`로 받은 링크를 탭 키로 바꾼다.
