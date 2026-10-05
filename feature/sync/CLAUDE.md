# :feature:sync — 서버 동기화 (화면 없는 피처)

> 의존성·경계 규칙의 정본은 `.claude/skills/module-dependency-contract`. 여기는 이 모듈의 역할과 함정만 적는다.

## 역할
- `tasks`·`focus_records`를 서버와 맞춘다. 무엇을 어떤 순서로 보내는지, 충돌한 행을 어떻게 다루는지, 언제 도는지가 이 모듈 소유다.
- 밖으로 나가는 심볼은 `app`이 부르는 시작 신호 하나뿐이고 나머지는 전부 `internal`이다.
- `tasks`를 쓰는 다섯 피처(todo·chat·login·timer·settings)는 이 모듈을 **모른다**. 어느 방향으로도 엣지가 없고 공유하는 것은 테이블뿐이다.

## 여기 두는 것

| 파일 | 메모 |
|---|---|
| `data/remote/dto/` | 요청·응답 DTO와 ACL. **응답 DTO는 전 필드 nullable** — 서버가 빠뜨린 필드에서 역직렬화가 터지는 대신 그 행 하나만 보류한다. **요청 DTO에는 기본값을 두지 않는다** — kotlinx.serialization 이 기본값과 같은 값을 본문에서 빼는데, PATCH 에서 "생략"은 "유지한다"는 뜻이라 그 생략이 곧 계약 위반이다. 그래서 PATCH 본문은 DTO가 아니라 직렬화한 `JsonObject`(`toPatchBody`)이고, 재조회 표식이 있는 행은 거기서 `plannedTime` 키를 통째로 뺀다(null 값 키도 싣지 않는다). 다른 null 키는 그대로 실린다. |
| `data/remote/dto/SyncTimestamps` | 서버의 offset ISO-8601 ↔ Room 의 UTC 밀리초. 읽지 못한 값은 null 이고 그 행은 적용하지 않는다. `focusedSeconds`는 서버 64비트·Room 32비트라 범위를 넘으면 잘라 저장하지 않고 보류한다. |
| `data/remote/service/TaskSyncService` | 경로는 앞슬래시 없는 상대 경로(baseUrl 이 `/api/v1/` 로 끝난다). `Response<Dto>` 를 반환하고 언랩은 `checkResponse` 가 한다. |
| `data/remote/datasource/` | 언랩만 한다. 실패를 삼키거나 번역하지 않는다. |
| `data/remote/SyncFailure` | 실패 번역의 **단일 지점**. 본문을 여는 것은 409 하나뿐이다. |
| `data/remote/dto/FocusRecordDto` | 집중 구간 업로드 요청·응답. 구간은 정정 대상이 아니라 수집 기록이라 `If-Match` 가 없다. |
| `data/TaskSyncEngine` | 한 번의 실행이 도는 순서를 이 클래스 **하나가** 소유한다. 조각이 갈리면 무엇이 먼저 나가는지를 한자리에서 읽을 수 없다. 언제 실행이 시작되는지는 모른다. |
| `TaskSync` | 밖으로 나가는 유일한 심볼. 네 신호를 켜고 하나의 뮤텍스로 직렬화하며 계정 귀속을 판정한다. 컴포지션 루트가 `start()` 하나만 부른다. |

## 여기 두지 않는 것
- **공통 성공 래퍼·결과 CallAdapter.** `core:network` 는 전송 요소(구성된 `Retrofit`·인터셉터·`checkResponse`·에러 계약)만 준다.
- **에러 본문 파싱의 core 승격.** 409 의 `code` 를 읽는 것은 이 피처의 계약이다.
- **토큰 문자열.** `core:auth` 에서 읽는 것은 계정 식별자와 인증 상태뿐이고, `Authorization` 헤더와 401 재시도는 `core:network` 인터셉터가 맡는다.
- **도메인 모델 경유.** `TaskEntity`·`FocusRecordEntity` 컬럼만 읽고 쓴다. 피처의 도메인 모델을 거치면 동기화가 그 피처의 화면 코드 변경에 끌려간다.

## 관례
- 실행 신호는 앱 시작 · 포그라운드 복귀 · 활성 10분 · 재연결 **넷뿐**이다. 앞의 둘은 프로세스 생명주기의 같은 콜백이 답한다. 사용자의 쓰기 경로는 동기화를 부르지 않는다 — 저장하는 자리는 저장만 하고 전송은 다음 실행이 가져간다.
- 네 신호는 하나의 뮤텍스를 지나고, 이미 실행 중이면 **그 신호를 버린다**. 큐에 쌓을 이유가 없다 — 실행 하나가 끝나면 그 시점의 미전송 행이 이미 전부 대상이다.
- 인증 상태가 `Authenticated` 가 아니면 실행하지 않는다. 판정이 `Loading` 이면 신호를 버리지 않고 판정이 나올 때까지 기다린다 — 콜드 스타트의 첫 전면 진입은 하이드레이션이 끝나기 전에 온다.
- 계정이 달라진 실행은 `task_sync_state` 를 비우고 시작한다. **할 일 행은 지우지 않고** 재조회 표식도 남긴다 — 지우는 결정은 초기화 화면의 것이다. 계정 식별자는 `core:auth` 가 노출하는 값을 읽고 토큰 문자열을 해석하지 않는다.
- 동기화의 실패도 마지막 성공 시각도 화면에 드러내지 않는다. 보여주기로 하면 그것은 후속 문서의 일이다.
- 실행은 내려받기 → 올려보내기 순서다. 올려보내기 안에서는 생성 → 수정 → 삭제이고, 생성과 적용은 **부모가 먼저**다(`tasks.parent_id` 자기 참조 FK).
- 내려받을 대상은 기기에 없는 id 와 저장한 revision 이 서버와 다른 id, 재조회 표식이 있는 id 다(revision 이 같아도 서버의 시작 시각을 아직 받지 못했다). 캐시가 비어 있으면 전부가 대상이고 그것이 곧 복구 경로다 — 복구를 위한 별도 분기를 두지 않는다.
- **미전송 행에는 서버 값을 쓰지 않는다.** 같은 행이 양쪽에서 바뀌면 기기 값이 남고, 412 를 만난 행은 revision 만 갱신해 다음 실행에서 같은 기기 값이 새 revision 으로 다시 나간다. 저장된 revision 을 서버 응답 없이 올려 재전송하지 않는다. 예외는 표식 행의 PATCH 성공 응답 하나다 — `plannedTime` 만 `applyPatchedPlannedTime` 으로 쓰고 `updated_at` 은 바꾸지 않는다(올리면 방금 올린 행이 다시 미전송이 된다).
- **로컬 행을 지우는 근거는 서버의 `deletedAt` 하나뿐이다.** ID 목록에 없다는 것도, 상세 조회에 돌아오지 않았다는 것도 삭제의 근거가 아니다 — 아직 올리지 않은 행과 다른 사용자의 id 가 거기 섞인다.
- 한 행의 실패는 그 행에서 끝난다. 실행 전체를 멈추는 것은 인증 실패뿐이다.
- 서버가 내려준 `focusedSeconds` 를 기기 누적값과 더하거나 구간 합으로 재계산하지 않는다. 집중 시간의 정본은 기기의 `tasks.focused_seconds` 다.
- `If-Match` 에는 저장한 `last_server_revision` 을 **큰따옴표로 감싸** 보낸다. 값이 없는 행은 그 요청을 보내지 않고 생성 경로로 간다.
- 요청에 싣는 시각은 Room 에 저장된 값 그대로다. 보내는 시점의 현재 시각으로 바꾸면 재시도마다 본문이 달라져 서버가 같은 요청으로 알아보지 못한다.
- 서버 값을 기존 행에 반영할 때 `due_date`·`due_time`·`reminder_minutes_before`·`source_excerpt`·`edited_at` 을 null 로 덮지 않는다. 이번 계약의 범위 밖이라 서버가 값을 모른다. `plannedTime` 은 반대로 서버 값을 따르고 기존 행에서 넘겨받지 않는다 — 넘겨받으면 서버가 지운 시각이 기기에 남는다.
- **재조회 표식이 있는 행은 `plannedTime` 을 올리지 않는다** — 그 행의 기기 값 null 은 "시각 없음"이 아니라 "아직 모름"이라 실으면 서버가 다른 기기가 정한 시각을 지운다. 생성 요청은 표식과 관계없이 기기 값을 싣는다. 표식은 `releaseRefetchMark` 하나로만 지우고 풀린 경로를 함께 넘긴다: 일괄 조회 반영(`BATCH_READ`)·생성 성공(`CREATED`)·PATCH 응답(`PATCH_RESPONSE`, 409 뒤의 PATCH 포함 — `sendPatch` 를 공유한다). 412·404·`RemotelyDeleted`·삭제와 미전송이라 건너뛴 행은 표식을 그대로 둔다.
- `upload()` 는 재조회 표식을 `getPendingSync` **뒤에** 읽는다. 역순이면 그 사이 사용자가 시각을 정해 표식이 풀린 행이 시각 없이 나가고 전송 완료로 적혀, 사용자의 시각이 영영 올라가지 않는다.
- 응답 배열의 순서에 기대지 않고 `id` 로 로컬 행과 맞춘다. 요청한 id 집합에서 응답에 온 id 를 뺀 것이 미발견 id 이고, 그것만으로 로컬 행을 지우지 않는다.
- 한 요청의 크기는 ID 대조 1~200(기본 100), 상세 일괄 조회 100 이다.
- 구간은 **할 일 전송이 끝난 뒤에** 올리고, 올리기 전에 `task_id` 와 `root_task_id` 가 서버에 있는지 확인한다. 그 시점에 서버에 없는 할 일은 이번 실행에서 못 올린 할 일이라, 보내 봐야 결과가 같고 왕복만 는다.
- 샘플 할 일(`tasks.is_sample`)과 그 구간은 서버에 없어야 한다. 제외는 `getPendingSync`·`getPendingUpload` 쿼리가 하므로 이 모듈이 다시 거르지 않는다 — 양쪽 쿼리를 우회해 `tasks`를 직접 읽으면 샘플이 새어 나간다.
- 업로드 대상은 확인 표식이 없는 구간뿐이고 판정은 **구간 `id`** 로만 한다. 타이머의 `session_id` 로 중복을 제거하지 않는다 — 한 번의 타이머 실행이 여러 구간을 만든다.
- 같은 id 에 다른 내용이라는 충돌은 보류한다. 새 id 를 발급해 우회하면 같은 집중 시간이 서버에 두 번 쌓인다.
- 업로드가 성공해도 `tasks.focused_seconds` 를 건드리지 않는다. 누적은 구간을 저장할 때 이미 한 번 더했다.

## 의존성
- plugins: `untangle.android.library`, `untangle.android.hilt`, `kotlin.serialization`. **`untangle.android.feature` 는 쓰지 않는다** — 화면·Route·NavKey 가 없어 그 플러그인이 붙이는 Compose·Nav3·`core:ui`·`core:designsystem`·`core:navigation` 이 전부 미사용 의존이 된다.
- 의존 가능: `core:common` · `core:database` · `core:network` · `core:auth` · `core:datastore`. 금지: 다른 feature · app.
