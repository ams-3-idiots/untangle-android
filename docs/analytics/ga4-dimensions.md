# GA4 측정기준 등재부

앱이 보내는 **wire 이름**과 GA4 콘솔에 등록된 **표시 이름**의 대응표. 코드와 콘솔 중 한쪽만 바뀌면 조용히 어긋나므로 양쪽을 여기 함께 적는다.

- 속성: prod = Firebase `untangle-a5c8e` / 앱 `untangle.ai.kr` · dev = `untangle-dev-8372d` / 앱 `untangle.ai.kr.dev`
- 기존 이벤트의 설계 이력은 issue #191, 계획 실행·타이머·알람 계측 계약은 [planning-metrics.md](planning-metrics.md). 이 문서는 **측정기준·식별자**만 다룬다.

## ⚠️ 등록일이 왜 중요한가

맞춤 측정기준은 **소급 적용되지 않는다** — 등록 시점 이후 수집분에만 값이 붙는다. 등록일을 적어두지 않으면 나중에 데이터 구멍을 보고 "수집이 고장났나"를 처음부터 다시 조사하게 된다. 리포트를 공유할 때는 "이 날짜부터 유효"를 함께 밝힌다.

**보고 ID는 예외** — 보고 시점 설정이라 기존 리포트도 재처리된다.

## 맞춤 측정기준

| wire 이름 | 콘솔 표시 이름 | 범위 | 등록일 | 값 | 심는 곳 |
|---|---|---|---|---|---|
| `app_user_id` | `app_user_Id` — 콘솔 등록값 그대로(대문자 `I`는 오타가 아니다). wire 이름은 소문자 `app_user_id` | 사용자 | _(등록됨 · 날짜 미기록)_ | 서버 `auth/guest` 201 응답의 `userId` (36자 UUID) — **재설치하면 새 값이 된다**(게스트에는 계정 복구 수단이 없다) | `MainActivityViewModel`이 `TokenManager.userId`를 관찰해 `setUserProperty` |
| `entry_medium` | Entry medium | 사용자 | 2026-09-04 | `referral` \| `paid` \| `store_organic` \| `unknown` \| passthrough(#261 매핑) — iOS는 `unknown` | `InstallAttribution` (app) → `setUserProperty`, 설치당 1회 |
| `entry_source` | Entry source | 사용자 | 2026-09-04 | `utm_source` 원값(`threads`·`instagram`·`google-play`…) \| `unknown` — iOS는 `appstore` | `InstallAttribution` (app), 설치당 1회 |
| `widget_count` | Widget count | 사용자 | **폐기 — 등록하지 않는다** | 보내지 않는다. 앱이 시작할 때마다 빈 값으로 설정해 업데이트 전의 마지막 값을 비운다 | `TodayTasksWidgetUpdates`(`:feature:widget`) → `setUserProperty(null)` |
| `widget_kind` | _(미등록)_ | 이벤트 | _(미등록 — 새 wire 이름. 지표를 콘솔에서 거르려면 등록, BigQuery만 쓰면 불필요)_ | `today` \| `calendar_day` \| `inbox` \| `add` \| `voice` — 위젯 종류. `widget_placed`·`widget_removed`·`widget_last_removed`·`widget_opened`·`widget_add_opened`와 위젯 체크의 `task_status_changed` | `feature:widget` `WidgetAnalytics.kt` · `feature:plan` `PlanAnalytics.kt` · `feature:todo` `TodoAnalytics.kt` · `feature:chat` `ChatAnalytics.kt` · 값 목록은 `feature:widget` `WidgetKind` |
| `add_target` | _(미등록)_ | 이벤트 | _(미등록 — 새 wire 이름. 지표를 콘솔에서 거르려면 등록, BigQuery만 쓰면 불필요)_ | `widget_add_opened`: `today`(계획 탭 오늘 추가) \| `inbox`(할 일 탭 추가) | `feature:plan` `PlanAnalytics.kt` · `feature:todo` `TodoAnalytics.kt` |
| `source` | _(등록 여부 미확인)_ | 이벤트 | _(미확인 — #191 이후 있던 키라 이미 등록됐을 수 있다)_ | `task_status_changed`: `timer` \| `widget`(위젯 스택 #433) \| `plan`(계획 탭 블록 체크·수정 시트 토글) \| 없음(목록 체크) · `task_detail_viewed`·`todo_edit_opened`·`task_edited`: `plan`(계획 탭 수정 시트, 알림·위젯 행으로 연 것 포함) \| 없음(할 일 탭) · `task_created`: `manual`(todo, 계획 탭 수정 시트의 하위 할 일) \| `dump` \| `split`(chat) \| `plan`(계획 탭 입력 시트, 위젯 +로 만든 것 포함) | `feature:todo` `TodoAnalytics.kt` · `feature:timer` `TimerAnalytics.kt` · `feature:widget` `WidgetAnalytics.kt` · `feature:plan` `PlanAnalytics.kt` · `feature:chat` `ChatAnalytics.kt` |
| `is_sample` | _(미등록)_ | 이벤트 | _(미등록 — 새 wire 이름. 지표를 콘솔에서 거르려면 등록, BigQuery만 쓰면 불필요)_ | `task_id`를 싣는 이벤트 전부: `true` \| `false`(설명용 할 일 여부. chat은 항상 `false`) | `feature:todo`·`timer`·`notification`·`widget`·`chat`의 `*Analytics.kt` |
| `is_today` | _(미등록)_ | 이벤트 | _(미등록 — 새 wire 이름. 지표를 콘솔에서 거르려면 등록, BigQuery만 쓰면 불필요)_ | `task_created`: `true` \| `false`(고른 날이 **저장 시점** 논리적 오늘인가). 계획 탭 입력 시트 경로에만 실린다 — 키가 없는 것은 `false`가 아니다(할 일 탭·채팅 경로) | `feature:plan` `PlanAnalytics.kt` |
| `has_start_time` | _(미등록)_ | 이벤트 | _(미등록 — `is_today`와 같음)_ | `task_created`: `true` \| `false`(시작 시각을 정해 저장했는가). `is_today`와 같은 경로에만 실린다 | `feature:plan` `PlanAnalytics.kt` |
| `to` | _(등록 여부 미확인)_ | 이벤트 | _(미확인 — `source`와 같음)_ | `task_status_changed`: `active` \| `done` \| `archived`(기존 값 — 앱이 보내는 경로는 없다) · `plan_view_changed`: `list` \| `calendar`(바꾼 뒤의 보기) | `feature:todo` `TodoAnalytics.kt` · `feature:plan` `PlanAnalytics.kt` |

`widget_count`는 위젯 종류가 늘며 보유 수를 세는 의미가 사라져 지웠다. 이미 기록된 값은 빈 값으로 덮어 비우지 않으면 분석 도구에 업데이트 전의 마지막 값이 남아 지금 보유 수처럼 읽힌다. 종류별 보유 여부는 `widget_placed`(그 종류의 첫 위젯 생성)와 `widget_last_removed`(그 종류의 마지막 위젯 삭제)를 짝지어 복원한다. 이벤트 계약은 [planning-metrics.md](planning-metrics.md).

`entry_*` 두 값은 **양 플랫폼 공유 계약**이다(untangle-ios#200). Android `google-play`는 referrer 부재가 확인된 직접 설치에만 붙고 iOS `appstore`는 전원에 붙으므로, 두 값을 "스토어 설치"로 묶어 세지 않는다. GA4 내장 `first user source/medium`(SDK 자동 수집)은 원시 utm 어휘라 이 두 값과 어휘가 다르다 — 교차 검증용이지 같은 축이 아니다. 두 property는 첫 실행 뒤 비동기로 세팅되므로 SDK 자동 `first_open` 행에는 붙지 않는다 — GA4 UI 리포트는 사용자 범위 해석이라 영향이 없지만, BigQuery에서는 `user_properties`가 이벤트 행 스냅샷이라 `first_open`에 `entry_*` 키가 없다. 채널별 퍼널의 첫 단계는 `user_pseudo_id`로 뒤 이벤트의 값을 조인해서 센다.

### `app_user_id`가 `user_id`가 아닌 이유
`user_id`는 GA4 **예약** user property 이름이라 거부된다. 값 36자는 `AnalyticsParams.MAX_USER_PROPERTY_VALUE_LENGTH`(36)와 **정확히 같아** 절단되지 않는다 — 경계값이라 `AnalyticsParamsTest`가 고정한다.

`setUserId`와 값이 중복되는 것은 의도다: GA4 표준 리포트는 `user_id`를 측정기준으로 노출하지 않는다(User Explorer·BigQuery 전용). 리포트에서 자르려면 user property가 한 벌 더 필요하다.

## 지표 가설 계측의 등록 대기 항목

아래 항목은 코드 배포 전에 기존 정의와 중복 여부를 확인하고 등록한다. **현재 콘솔 등록 여부·등록일은 확인하지 않았다.** 등록을 마친 항목만 실제 날짜를 기록한다. 수집 계약과 검증 경계는 [metric-instrumentation.md](metric-instrumentation.md)를 따른다.

| wire 이름 | 권장 표시 이름 | 범위 | 등록일 | 값 |
|---|---|---|---|---|
| `source` | Source | 이벤트 | 미확인 | 이벤트별 어휘: 챗 진입 · 피드백 경로 · 권한 요청 경로 · 작업 생성/복원 경로 |
| `chip` | Chat chip | 이벤트 | 미확인 | `dump` · `backlog` · `split` |
| `choice` | Onboarding choice | 이벤트 | 미확인 | `room` · `mail` · `trip` · `custom` — `onboarding_pick`이 싣던 값이고, 그 이벤트는 새 버전에서 전송되지 않는다(폐기) |
| `type` | Response or feedback type | 이벤트 | 미확인 | `chat_turn_received`는 `chat` · `question` · `tasks` · `unknown`, 피드백은 해당 신고 유형 |
| `report_type` | AI report type | 이벤트 | 미확인 | `INACCURATE` · `INCOMPLETE_RESPONSE` · `CONTENT_REPORT` · `OTHER` |
| `field` | Edited card field | 이벤트 | 미확인 | `title` · `estimate` · `reminder` · `subtask` · `memo` |
| `fields` | Edited task fields | 이벤트 | 미확인 | 실제 바뀐 필드의 고정 어휘 목록 |
| `granted` | Permission granted | 이벤트 | 미확인 | `true` · `false` |
| `enabled` | Notification enabled | 이벤트 | 미확인 | `true` · `false` |
| `which` | Login link | 이벤트 | 미확인 | `terms` · `privacy` |
| `notif_permission` | Notification permission | 사용자 | 미확인 | `granted` · `denied` · `n_a`(API 33 미만) |

`source`와 `type`은 여러 이벤트가 재사용하므로 해당 이벤트명으로 필터한 뒤 해석한다. `session_id` · `turn_index` · `task_id` · `parent_id`는 BigQuery 조인용이며 맞춤 측정기준으로 일괄 등록하지 않는다. `elapsed_ms` · `text_length` · `memo_length` · `task_chip_count`는 숫자 파라미터다. GA4 UI 집계가 필요한 값만 기존 맞춤 측정항목을 확인해 등록한다.

A/B 키·변형 문구와 서버 주제 라벨 계약이 없는 `onboarding_variant` · `chat_variant` · `topic`은 현재 코드에서 보내지 않는다. 실제 노출된 변형/서버 라벨과 연결한 뒤 등록한다.

`onboarding_chat_entered`·`onboarding_pick`은 온보딩 채팅과 함께 사라져 새 버전에서 전송되지 않는다(폐기). `onboarding_completed`는 사용자가 자기 할 일을 처음 만든 순간이며 `feature:login`이 보낸다.

## 보고 ID

Admin → 데이터 표시 → 보고 ID → **혼합(Blended)** (최소 *관찰됨*).

역할 분담을 헷갈리지 말 것:
- **보고 ID** = GA4가 `user_id`로 세션을 **묶는다**(교차 기기 결합, 사용자 수 계산).
- **`app_user_id` 측정기준** = 그 id가 리포트에서 **보인다**(슬라이스·필터).
둘은 대체재가 아니라 각각 필요하다.

## 검증

```bash
adb shell setprop debug.firebase.analytics.app untangle.ai.kr.dev   # dev 빌드 DebugView 스트림 on
adb shell setprop debug.firebase.analytics.app untangle.ai.kr       # prodRelease를 볼 때
adb logcat -s Analytics                                             # devDebug logcat 미러
adb shell setprop debug.firebase.analytics.app .none.               # off
```

**어느 프로젝트의 DebugView를 열고 있는지 먼저 확인한다** — dev 빌드의 이벤트는 `untangle-dev-8372d`에만 도달하므로 prod 콘솔에서는 아무리 기다려도 보이지 않는다.

DebugView에서 **내가 보낸 이벤트가 아니라 `session_start`·`user_engagement`를 열어** 사용자·세션 지표가 어느 속성에 쌓이는지 확인한다. `first_open`은 `adb uninstall` 후 신규 설치에서만 발화한다.

release 계열 빌드(devRelease·devBenchmarkRelease·prodRelease)는 Firebase 바인딩이라 **logcat 미러가 없다** — DebugView가 유일한 창이다.

지연: DebugView 실시간 → 실시간 리포트 수 분 → 표준 리포트 24~48시간 → BigQuery 익일.
