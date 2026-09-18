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

`entry_*` 두 값은 **양 플랫폼 공유 계약**이다(untangle-ios#200). Android `google-play`는 referrer 부재가 확인된 직접 설치에만 붙고 iOS `appstore`는 전원에 붙으므로, 두 값을 "스토어 설치"로 묶어 세지 않는다. GA4 내장 `first user source/medium`(SDK 자동 수집)은 원시 utm 어휘라 이 두 값과 어휘가 다르다 — 교차 검증용이지 같은 축이 아니다. 두 property는 첫 실행 뒤 비동기로 세팅되므로 SDK 자동 `first_open` 행에는 붙지 않는다 — GA4 UI 리포트는 사용자 범위 해석이라 영향이 없지만, BigQuery에서는 `user_properties`가 이벤트 행 스냅샷이라 `first_open`에 `entry_*` 키가 없다. 채널별 퍼널의 첫 단계는 `user_pseudo_id`로 뒤 이벤트의 값을 조인해서 센다.

### `app_user_id`가 `user_id`가 아닌 이유
`user_id`는 GA4 **예약** user property 이름이라 거부된다. 값 36자는 `AnalyticsParams.MAX_USER_PROPERTY_VALUE_LENGTH`(36)와 **정확히 같아** 절단되지 않는다 — 경계값이라 `AnalyticsParamsTest`가 고정한다.

`setUserId`와 값이 중복되는 것은 의도다: GA4 표준 리포트는 `user_id`를 측정기준으로 노출하지 않는다(User Explorer·BigQuery 전용). 리포트에서 자르려면 user property가 한 벌 더 필요하다.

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
