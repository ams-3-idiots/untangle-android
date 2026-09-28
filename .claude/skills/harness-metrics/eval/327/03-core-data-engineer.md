---
pr: 327
branch: "feat/notification-display-315"
agent_type: "core-data-engineer"
model: "opus"
description: "알림 토글 저장소와 예약 판정"
dispatched_at: "2026-09-09T08:13:38.630Z"
ended_at: "2026-09-09T08:18:53.578Z"
calls: 19
base_commit: "2e502e44b0f390803864e5083e588eb3db0dbd87"
base_rule: "PR 커밋 중 디스패치 직전"
source: "-Users-beom-orca-workspaces-Untangle---/5389718c-7a1a-4182-af9f-0937b266d14f/subagents/agent-ac8db0a104b179c34.jsonl"
---

Untangle Android 저장소의 **격리 워크트리** `/private/tmp/untangle-326`(브랜치 `feat/notification-settings-326`)에서 issue #326의 **데이터·예약 축**을 구현하십시오. `gh issue view 326`으로 이슈 본문을 읽을 수 있습니다. 다른 워크트리는 절대 건드리지 마십시오 — 다른 세션이 쓰고 있습니다.

## 당신이 소유하는 파일 (다른 에이전트가 병렬로 화면 축을 만들고 있으니 이 밖은 손대지 마십시오)

- `core/datastore/**`
- `feature/notification/**`

`core/navigation/**`·`feature/settings/**`·`app/**`은 다른 사람의 몫입니다.

## 확정된 공유 계약 (화면 축이 이 시그니처에 맞춰 코드를 쓰고 있습니다 — 한 글자도 바꾸지 마십시오)

`core:datastore`의 `SettingsPreferencesDataSource`(기기 수명 스토어 `untangle_settings`)에 아래를 둡니다.

```kotlin
/** 권한 대화상자를 띄운 누적 횟수. 2에 이르면 더 요청하지 않는다. */
val notificationPermissionRequestCount: Flow<Int>
suspend fun incrementNotificationPermissionRequestCount()

/** 사용자가 정한 리마인더 사용 여부. 기본 true. */
val reminderEnabled: Flow<Boolean>
suspend fun setReminderEnabled(enabled: Boolean)
```

기존 `notificationPermissionAsked: Flow<Boolean>`은 **카운터로 대체**합니다(#314가 넣은 boolean 마커). 그 심볼의 소비처는 `app`의 `MainActivityViewModel` 하나이고 화면 축이 카운터로 옮기므로, 당신은 datastore 쪽만 정리하면 됩니다.

## 해야 할 일

### 1. `core:datastore`

위 계약대로 키 셋을 더하고 기존 boolean 키를 걷어냅니다. 마이그레이션은 하지 않습니다 — 이 스토어는 기기 수명 마커이고, 기존 키를 읽던 사용자는 카운터 0에서 다시 시작해 최대 두 번 더 묻게 될 뿐입니다(그 판단 근거를 주석 한 줄로 남기십시오). 이 모듈의 기존 테스트 관례를 따라 회귀 테스트를 더하십시오.

`reminderEnabled`의 **기본값이 `true`인 것이 계약**입니다 — 사용자가 할 일에 시각을 정했는데 토글이 꺼진 채라 알림이 오지 않으면 원인을 짐작할 수 없습니다.

### 2. `feature:notification` — 예약 판정에 토글을 반영

재동기화가 예약 대상을 고를 때 리마인더 토글이 꺼져 있으면 **아무것도 예약하지 않고 기존 예약을 취소**해야 합니다. `tasks.remind_at`은 지우지 않습니다 — 다시 켜면 정해 둔 시각이 그대로 살아나야 합니다("끄면 이미 설정해 둔 알림도 오지 않아요. 언제든 다시 켤 수 있어요"가 디자인 문구입니다).

- 토글 값이 바뀌면 **재동기화가 다시 돌아야 합니다.** 지금은 `TaskDao.observeRemindable()` 방출만 관찰하고 있으니, 토글 스트림과 함께 보도록 고치십시오.
- `feature:notification`은 아직 `core:datastore`를 의존하지 않습니다. `build.gradle.kts`에 더하십시오 — 이 모듈은 이제 피처라 `feature → core:datastore`는 **의존성 매트릭스에 이미 허용된 셀**입니다(계약 변경이 아닙니다). 다만 `.claude/skills/module-dependency-contract/SKILL.md`의 매트릭스에서 이 모듈 행의 datastore 칸에 표시를 더하고, 그 아래 서술도 맞추십시오.
- 이 모듈 `CLAUDE.md`의 역할·의존성 서술도 함께 갱신하십시오.

⚠️ 다른 세션이 **같은 모듈에서 issue #315(알림 게시)를 병행 작업 중**입니다. 게시·채널·`ReminderPublisher`·`ReminderNotifier`·`ReminderAnalytics`는 그쪽 몫이니 **만들지도 고치지도 마십시오.** 당신의 변경은 예약 판정과 재동기화 입력에 한정됩니다.

### 3. 단위 테스트

- 토글이 꺼지면 예약 대상에서 빠지고 취소가 불린다
- 다시 켜면 저장된 시각이 그대로 예약된다
- 토글 값 변경 하나에 재동기화가 한 번 돈다
- 카운터가 증가하고 읽힌다(datastore)

## 지키셔야 할 규율

- **주석은 현재형 제약과 근거만** 남깁니다. 변경 서사와 코드가 이미 말하는 내용의 중복은 금지이고, 이슈 번호는 TODO에만 씁니다.
- 새 간접층을 만들기 전에 "이걸 없애면 무엇이 깨지나"를 자문하십시오.

## 빌드 검증

이 워크트리는 ASCII 경로라 그대로 빌드됩니다.

```
cd /private/tmp/untangle-326 && ./gradlew :core:datastore:testDevDebugUnitTest :feature:notification:testDevDebugUnitTest
```

화면 축이 아직 카운터로 옮겨오지 않았다면 `:app`은 컴파일되지 않을 수 있습니다. 그때는 두 모듈 테스트까지만 확인하고, `:app` 실패가 화면 축 때문인지 당신 변경 때문인지 오류 메시지로 가려 보고하십시오. **커밋은 하지 마십시오.**

## 보고

바꾼 파일과 한 일, 돌린 명령과 결과(테스트 수·실패 수)를 사실대로 적어 주십시오.
