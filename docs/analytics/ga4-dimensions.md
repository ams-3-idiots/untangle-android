# GA4 측정기준 · 데이터 필터 등재부

앱이 보내는 **wire 이름**과 GA4 콘솔에 등록된 **표시 이름**의 대응표. 코드와 콘솔 중 한쪽만 바뀌면 조용히 어긋나므로 양쪽을 여기 함께 적는다.

- 속성: Firebase 프로젝트 `untangle-a5c8e` / 앱 `untangle.ai.kr`
- 이벤트 택소노미 자체(20종)의 정본은 issue #191. 이 문서는 **측정기준·필터·식별자**만 다룬다.

## ⚠️ 등록일이 왜 중요한가

맞춤 측정기준은 **소급 적용되지 않는다** — 등록 시점 이후 수집분에만 값이 붙는다. 등록일을 적어두지 않으면 나중에 데이터 구멍을 보고 "수집이 고장났나"를 처음부터 다시 조사하게 된다. 리포트를 공유할 때는 "이 날짜부터 유효"를 함께 밝힌다.

**보고 ID는 예외** — 보고 시점 설정이라 기존 리포트도 재처리된다.

## 맞춤 측정기준

| wire 이름 | 콘솔 표시 이름 | 범위 | 등록일 | 값 | 심는 곳 |
|---|---|---|---|---|---|
| `env` | App environment | 사용자 | _(등록 후 기입)_ | `debug` \| `release` \| `benchmark` | `FirebaseAnalyticsEnvironment` → `setUserProperty` |
| `app_user_id` | App user ID | 사용자 | _(등록 후 기입)_ | 서버 `LoginResponse.userId` (36자 UUID) | `MainActivityViewModel` (app) → `setUserProperty`, `TokenManager.userId` 관찰 |
| `entry_medium` | Entry medium | 사용자 | _(등록 후 기입)_ | `referral` \| `paid` \| `store_organic` \| `unknown` \| passthrough(#261 매핑) — iOS는 `unknown` | `InstallAttribution` (app) → `setUserProperty`, 설치당 1회 |
| `entry_source` | Entry source | 사용자 | _(등록 후 기입)_ | `utm_source` 원값(`threads`·`instagram`·`google-play`…) \| `unknown` — iOS는 `appstore` | `InstallAttribution` (app), 설치당 1회 |

`traffic_type`은 **등록하지 않는다** — 데이터 필터가 소비하는 값이지 리포트 측정기준이 아니다.

`entry_*` 두 값은 **양 플랫폼 공유 계약**이다(untangle-ios#200). Android `google-play`는 referrer 부재가 확인된 직접 설치에만 붙고 iOS `appstore`는 전원에 붙으므로, 두 값을 "스토어 설치"로 묶어 세지 않는다. GA4 내장 `first user source/medium`(SDK 자동 수집)은 원시 utm 어휘라 이 두 값과 어휘가 다르다 — 교차 검증용이지 같은 축이 아니다. 두 property는 첫 실행 뒤 비동기로 세팅되므로 SDK 자동 `first_open` 행에는 붙지 않는다 — GA4 UI 리포트는 사용자 범위 해석이라 영향이 없지만, BigQuery에서는 `user_properties`가 이벤트 행 스냅샷이라 `first_open`에 `entry_*` 키가 없다. 채널별 퍼널의 첫 단계는 `user_pseudo_id`로 뒤 이벤트의 값을 조인해서 센다.

### `env`가 user property **한 자리에만** 있는 이유

환경 태그가 두 자리에 나뉘어 있고, 둘은 같은 사실의 사본이 아니라 **서로를 대신할 수 없는 다른 경로**다.

| 자리 | 값 | 무엇을 하나 |
|---|---|---|
| 기본 이벤트 파라미터 | `traffic_type=internal` (release 제외) | **데이터 필터**가 읽는 유일한 자리 |
| user property | `env=<build type>` | **세그먼트**로 자르는 자리 |

필터는 이벤트마다 `traffic_type`이 붙어 있어야 동작하는데, SDK 자동 이벤트(`session_start`·`first_open` — **세션 수와 사용자 수를 만드는 것들**)에 기본 파라미터가 병합되는지는 실측 전까지 가정이다. 병합이 닿지 않으면 내부 기기의 **이벤트는 걸러지는데 세션·사용자 수는 남아** 리포트에 이벤트 없는 세션이 생긴다.

user property는 그 가정 밖에 있다 — 측정 서비스가 앱 인스턴스 단위로 들고 있다가 **자동 이벤트를 포함한 모든 이벤트에 조인**하므로, 필터가 못 잡는 것을 탐색 분석에서 `App environment` 세그먼트로 자를 수 있다.

**이벤트 파라미터로는 build type 이름을 싣지 않는다** — 측정기준 등록이 하나 더 늘고, 필터가 읽는 것은 어차피 `traffic_type`이다. 이벤트 단위 정확도(한 기기에 빌드를 갈아 끼워도 각 이벤트가 자기 빌드를 안다)를 포기하는 대가로 등록을 아꼈다.

### `app_user_id`가 `user_id`가 아닌 이유
`user_id`는 GA4 **예약** user property 이름이라 거부된다. 값 36자는 `AnalyticsParams.MAX_USER_PROPERTY_VALUE_LENGTH`(36)와 **정확히 같아** 절단되지 않는다 — 경계값이라 `AnalyticsParamsTest`가 고정한다.

`setUserId`와 값이 중복되는 것은 의도다: GA4 표준 리포트는 `user_id`를 측정기준으로 노출하지 않는다(User Explorer·BigQuery 전용). 리포트에서 자르려면 user property가 한 벌 더 필요하다.

## 데이터 필터 — 내부 트래픽

Admin → 데이터 수집 및 수정 → 데이터 필터

| 항목 | 값 |
|---|---|
| 유형 | 내부 트래픽 |
| 작업 | 제외 |
| 조건 | `traffic_type` **정확히 일치** `internal` |
| 상태 | **테스트** _(승격 시 이 표와 사유 갱신)_ |

**테스트 상태를 유지한다.** 테스트 상태에선 매칭 이벤트가 버려지지 않고 라벨링되며, GA4가 내장 측정기준 **"테스트 데이터 필터 이름"**을 노출한다 → 어느 리포트에서든 비교(comparison)로 내부 트래픽만 보거나 빼고 볼 수 있다. **사용 중(Active)으로 올리면 수집 시점에 영구 폐기되고 복구 수단이 없다.**

적용 시작까지 24~36시간. 어느 상태든 소급 없음.

### release가 `traffic_type`을 보내지 않는 이유
GA4는 `traffic_type` **부재**를 external로 본다. `external` 같은 값을 굳이 실으면 프로덕션 전 이벤트에 파라미터가 하나 늘 뿐이고, 무엇보다 필터가 "존재 여부"로 잘못 설정됐을 때 프로덕션 데이터를 통째로 버린다. **부재는 매칭될 수 없다** — fail-safe 방향이라 이쪽을 고른다.

그래서 release가 세우는 기본 파라미터는 **빈 집합**이고, 코드에서 그것은 `setDefaultEventParameters(null)` = **기존 기본 파라미터 해제**가 된다. 아래 이월 문제를 닫는 것이 바로 이 해제다.

### `setDefaultEventParameters`가 SDK 자동 이벤트까지 덮는가

**덮는다** — `play-services-measurement 23.2.0` 아티팩트에서 확인:
- 기본 파라미터는 클라이언트가 호출마다 들고 있는 값이 아니라 **측정 서비스 쪽 SQLite 테이블**에 영속된다: `CREATE TABLE IF NOT EXISTS default_event_params (app_id TEXT NOT NULL, parameters BLOB NOT NULL, PRIMARY KEY (app_id))`. `app_id` 하나가 키라 특정 `logEvent` 호출에 매이지 않는다.
- 실험 플래그 이름이 `measurement.set_default_event_parameters.fix_app_update_logging`이다. `app_update`는 **SDK 자동 이벤트**다 — 기본 파라미터가 자동 이벤트로 흐르지 않는다면 고칠 대상 자체가 없다.

그래도 **DebugView에서 `session_start`를 직접 열어 확인한 뒤** 필터를 사용 중(Active)으로 올린다. 위 근거는 메커니즘을 설명할 뿐 이 앱·이 버전에서의 실측이 아니다.

`first_open`은 별개 문제다 — 메커니즘이 아니라 **순서**다(아래).

### ⚠️ 빌드 타입을 갈아 설치한 기기는 첫 세션에 이전 태그를 이월한다

기본 파라미터는 앱 데이터 디렉토리의 `google_app_measurement.db`(테이블 `default_event_params`, PK가 `app_id` 하나)에 **영속된다**. 세 빌드 타입이 `applicationId`를 공유하므로(별도 Firebase 앱을 만들지 않기로 한 결정의 직접 귀결), **debug 위에 release를 덮어 설치하면** 이전의 `traffic_type=internal`이 DB에 남은 채 프로세스가 시작되고 그 프로세스의 `Application.onCreate`가 태그를 덮어쓰기 전까지의 이벤트는 **internal로 라벨링된다**. 필터가 사용 중(Active)이면 그 이벤트는 **영구 폐기**된다.

창은 밀리초 단위지만 하필 `session_start`가 뜨는 구간이고, 실사용자는 debug 빌드를 가진 적이 없으므로 **영향 범위는 개발·테스트 기기뿐**이다. 그래서 코드로 막지 않는다(다음 `onCreate`가 자기 교정한다).

**실무 규칙**: 필터를 Active로 올린 뒤 프로덕션 수치를 볼 때는 **빌드를 갈아 끼운 개발 기기를 모집단에서 제외**한다. 한 기기에서 깨끗한 release 수치가 필요하면 install-over가 아니라 **`adb uninstall` 후 설치**한다(uninstall은 앱 데이터와 함께 이 DB도 지운다). 근본 회피책은 `applicationIdSuffix`로 빌드 타입을 분리하는 것이지만, 패키지명·debug SHA-1 재등록·로컬 데이터 유실 비용 때문에 채택하지 않았다.

`setDefaultEventParameters`는 집합을 **통째로 교체**하므로 release의 빈 집합(=`null`)이 이월분을 지운다 — 창은 프로세스 시작부터 그 `onCreate`까지다.

user property `env`도 같은 창에서 이월되지만 이쪽은 **데이터가 버려지지 않는다** — 세그먼트가 한 세션 갈릴 뿐이고 다음 `onCreate`가 덮어쓴다.

### 보조: IP 기반 정의 (선택)
Admin → 데이터 스트림 → Android 스트림 → 태그 설정 → 내부 트래픽 정의.
서버 측에서 `traffic_type`을 붙이므로 `first_open`을 포함한 **100% 이벤트**를 덮는다 — 신규 설치의 첫 이벤트가 `Application.onCreate`를 앞지르는 경합을 닫는 유일한 수단이다(설치당 최대 1건). 모바일 IP는 불안정하니 클라이언트 태그를 주로 두고 사무실·개발 IP를 보조로 등록한다.

## 보고 ID

Admin → 데이터 표시 → 보고 ID → **혼합(Blended)** (최소 *관찰됨*).

역할 분담을 헷갈리지 말 것:
- **보고 ID** = GA4가 `user_id`로 세션을 **묶는다**(교차 기기 결합, 사용자 수 계산).
- **`app_user_id` 측정기준** = 그 id가 리포트에서 **보인다**(슬라이스·필터).
둘은 대체재가 아니라 각각 필요하다.

## 검증

```bash
adb shell setprop debug.firebase.analytics.app untangle.ai.kr   # DebugView 스트림 on
adb logcat -s Analytics                                          # debug 빌드 logcat 미러
adb shell setprop debug.firebase.analytics.app .none.            # off
```

DebugView에서 **내가 보낸 이벤트가 아니라 `session_start`·`user_engagement`를 열어** 태그 부착을 확인한다 — 사용자·세션 지표를 오염시키는 건 그쪽이다. `first_open`은 `adb uninstall` 후 신규 설치에서만 발화한다.

benchmark 빌드는 release 바인딩이라 **logcat 미러가 없다** — DebugView가 유일한 창이다.

지연: DebugView 실시간 → 실시간 리포트 수 분 → 표준 리포트 24~48시간 → BigQuery 익일.
