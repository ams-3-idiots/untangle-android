---
pr: 327
branch: "feat/notification-display-315"
agent_type: "feature-engineer"
model: "opus"
description: "알림 설정 화면과 권한 흐름"
dispatched_at: "2026-09-09T08:14:11.631Z"
ended_at: "2026-09-09T08:24:45.059Z"
calls: 44
base_commit: "2e502e44b0f390803864e5083e588eb3db0dbd87"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle---/5389718c-7a1a-4182-af9f-0937b266d14f/subagents/agent-a0905f62bde542901.jsonl"
---

Untangle Android 저장소의 **격리 워크트리** `/private/tmp/untangle-326`(브랜치 `feat/notification-settings-326`)에서 issue #326의 **화면·권한 축**을 구현하십시오. `gh issue view 326`으로 이슈 본문(디자인 문구 표 포함)을 읽을 수 있습니다. 다른 워크트리는 절대 건드리지 마십시오 — 다른 세션이 쓰고 있습니다.

## 당신이 소유하는 파일 (다른 에이전트가 병렬로 데이터 축을 만들고 있으니 이 밖은 손대지 마십시오)

- `core/navigation/**`
- `feature/settings/**`
- `app/**`

`core/datastore/**`·`feature/notification/**`은 다른 사람의 몫입니다.

## 지금 다른 에이전트가 만들고 있는 것 (이미 있다고 가정하고 쓰십시오)

`core:datastore`의 `SettingsPreferencesDataSource`에 아래가 생깁니다. 기존 `notificationPermissionAsked: Flow<Boolean>`은 **사라집니다**.

```kotlin
val notificationPermissionRequestCount: Flow<Int>   // 권한 대화상자를 띄운 누적 횟수
suspend fun incrementNotificationPermissionRequestCount()
val reminderEnabled: Flow<Boolean>                  // 기본 true
suspend fun setReminderEnabled(enabled: Boolean)
```

## 디자인 정본

[Figma 842:16492](https://www.figma.com/design/a7p9FjlvcQ9rLmElx7ovBv/-Design--UX-UI?node-id=842-16492)의 `[Settings] 03 · 04 · 05`입니다. 문구는 이슈 본문의 표에 그대로 있습니다.

**형상은 이미 이 저장소에 있습니다** — 개인정보 처리 화면(`feature/settings/.../presentation/privacy/`)의 동의 카드가 같은 패턴(아이콘 · 제목 · 토글 · 본문 · 회색 노트)입니다. 그 화면과 그 화면이 쓰는 컴포넌트를 먼저 읽고 **같은 조각을 재사용**하십시오. 새 컴포넌트를 만들기 전에 그것으로 되는지 확인하는 것이 이 저장소 규약입니다.

## 해야 할 일

### 1. 설정 목록에 진입점

설정 화면 목록 **맨 위**에 "알림 설정" 행을 더합니다(종 아이콘 + chevron). 나머지 행의 순서는 그대로입니다.

### 2. 알림 설정 화면

`core:navigation`에 NavKey를 더하고(개인정보 처리 화면 선례를 그대로 따르십시오), `feature:settings`에 화면을 만들고, `app`의 entryProvider에 등록합니다. 화면에는 "할 일 리마인더" 카드 하나가 있고 토글로 `reminderEnabled`를 씁니다. 노트 문구는 토글 상태에 따라 갈립니다(이슈 표 참조).

### 3. 권한 흐름 (이슈의 D9·D10)

**토글을 켤 때** 알림 권한이 없으면:
- 누적 요청 횟수가 2 미만이면 권한을 요청하고 카운터를 올립니다.
- 이미 2에 이르렀으면 요청하지 않고 **다이얼로그**를 띄웁니다 — 저장소의 `UntangleDialog`를 쓰고, 확인을 누르면 이 앱의 시스템 알림 설정 화면을 엽니다(`Settings.ACTION_APP_NOTIFICATION_SETTINGS`).
- **권한을 거절하면 토글은 켜지지 않습니다.** 켜 놓고 알림이 오지 않는 상태를 만들지 마십시오.
- Android 12 이하는 `POST_NOTIFICATIONS`가 없어 권한 요청 자체가 없습니다 — 버전 분기로 갈라 바로 켜지게 하십시오(minSdk 28).

**홈 도착 자동 요청**(#314가 `app`에 넣은 것)도 같은 카운터를 쓰도록 옮깁니다. 진입점 구분 없이 누적 2회가 이 이슈의 결정입니다. 지금 그 코드가 읽는 `notificationPermissionAsked`는 사라지므로 카운터 비교로 바꾸고, 요청할 때 카운터를 올리십시오.

### 4. 문자열

새 문구는 그 모듈 `res/values/strings.xml`에 두고 키 접두는 그 모듈 규약(`settings_`·`ui_`)을 따르십시오. **추가하기 전에 같은 값이 이미 있는지 확인하고 있으면 재사용하십시오** — 한 모듈 안의 값 중복은 `:app`의 `StringResourceHygieneTest`가 실패로 잡습니다.

### 5. 단위 테스트

- 카운터가 2에 이르면 권한을 요청하지 않고 설정 안내 상태가 된다
- 권한을 거절하면 토글이 켜지지 않는다
- 토글을 끄면 `setReminderEnabled(false)`가 불린다

⚠️ 유닛 테스트에서 `R.string.*`은 전부 `0`입니다(스텁 `R.jar`). 리소스 id로 문구를 구분하는 단언은 무의미하니 타입·인자로 단언하십시오.

## 범위 밖

- 토글이 꺼졌을 때 알람을 예약하지 않는 일은 데이터 축(`feature:notification`)이 맡습니다. 그 모듈을 의존하거나 호출하지 마십시오.
- 알림 게시는 issue #315가 다른 세션에서 진행 중입니다.

## 지키셔야 할 규율

- **주석은 현재형 제약과 근거만** 남깁니다. 변경 서사와 코드가 이미 말하는 내용의 중복은 금지이고, 이슈 번호는 TODO에만 씁니다.
- MVI 규율: 상태 전이는 `reduce` 한 곳에서만, 코루틴에서는 `dispatch(Event)`로 사실을 넣습니다.
- 새 컴포넌트·간접층을 만들기 전에 "이걸 없애면 무엇이 깨지나"를 자문하십시오.
- 색·간격·타이포는 `core:designsystem` 토큰만 쓰고 리터럴을 적지 마십시오.
- 영향받는 모듈 `CLAUDE.md`(`feature/settings`·`app`·`core/navigation`)의 인벤토리를 함께 갱신하십시오.

## 빌드 검증

```
cd /private/tmp/untangle-326 && ./gradlew :app:assembleDevDebug :feature:settings:testDevDebugUnitTest :app:testDevDebugUnitTest
```

데이터 축이 아직 계약을 올리지 않았다면 컴파일이 깨질 수 있습니다. 그때는 오류가 당신 코드 때문인지 그쪽 미완성 때문인지 가려 보고하십시오. **커밋은 하지 마십시오.**

## 보고

바꾼 파일과 한 일, 재사용한 기존 컴포넌트, 돌린 명령과 결과(테스트 수·실패 수)를 사실대로 적어 주십시오.
