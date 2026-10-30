# :feature:notice:api · :impl

## 책임

서버 소식의 전송·도메인 해석, 피처 전용 Room DB의 마지막 수신 목록·읽음 상태, 소식 목록 화면을 소유한다. impl은 app에 목록 진입점(`NoticeRoute`·`noticeEntry`)만 공개한다. api는 키 `NoticeNavKey(request: NoticeRequest? = null)`(`RequestKey`)와 `NoticeRequest(id, source: Source.Push)`를 내놓는다 — 요청은 푸시가 연 목록만 싣고, `navigateToNotice()`를 비롯한 앱 안 이동은 요청 없음이다. 요청 `id`는 진입마다 새로 만들어지므로 같은 푸시를 다시 탭해도 다른 키로 보아 스택에 함께 쌓인다.

푸시가 소식 목록을 여는 링크(`untangle://notices?source=push&campaign_type=…&notification_id=…`)는 impl의 `NoticeEntryLinks`가 만들고(`core:deeplink`의 `NoticeLinks`) 해석한다(`EntryLinkHandler`, Hilt 집합에 `@IntoSet`). `campaign_type`이나 `notification_id`가 없거나 `source`가 `push`가 아닌 링크는 출처 없이 목록만 연다. 푸시 요청으로 열린 목록은 `NoticeListViewModel.onExternalRequest`가 `push_opened`(`campaign_type`·`notification_id`, `feature:plan`과 같은 이름)를 요청 `id` 당 한 번 찍는다 — 키가 백스택에 남아 재구성·복원마다 요청이 다시 들어오므로 마지막 처리 `id`를 `SavedStateHandle`에 기록해 거른다(plan·todo와 같은 계약). 탭마다 새 `id`라 같은 푸시를 다시 탭하면 새 entry가 쌓이고 다시 찍힌다. 불변식은 `NoticeEntryLinksTest`·`NoticeListViewModelTest`가 잠근다.

## 의존성

- api·impl 모두 `core:deeplink`를 의존한다 — api는 키에 싣는 `Source.Push`, impl은 `NoticeLinks`·`EntryLinkHandler` 구현. 링크 형식은 이 피처 밖으로 나가지 않는다.
- `core:auth`에서는 저장 직전의 인증 상태만 읽는다. 토큰 문자열은 읽지 않는다.
- 세션이 사라지면 자기 DB를 비우도록 `NoticeStorageCleaner`를 `core:cache`의 `CacheCleaner`로 등록한다. 언제 부를지는 `core:auth`가 정한다.
- `core:database`에서는 무한 DAO Flow의 `retryOnError`만 사용한다. 소식 데이터와 DB는 이 피처가 계속 소유한다.
- 카드의 원격 이미지는 Coil의 독립 OkHttp 클라이언트로 불러와 앱 API의 인증 헤더를 붙이지 않는다.

## 경계

DTO는 `data/remote/dto`가, DTO·Entity와 도메인 사이의 변환은 `data/mapper`가 소유한다. RemoteDataSource는 service 호출과 `checkResponse` 언랩만 한다. Repository는 실패를 감싸지 않고 그대로 던지며, 매퍼는 해석할 수 없는 응답에 `IllegalStateException`을 던진다. 실패를 잡아 오류 상태로 바꾸는 일은 `NoticeListViewModel`이 한다.

Room이 화면 목록의 정본이다. 수신 이력은 저장하지 않으며, 요청 상태는 화면의 메모리에만 둔다. 성공적으로 해석한 응답만 저장 목록 전체를 교체한다. 인증 상태가 `Authenticated`가 아니면 응답을 저장하지 않는다.

`NoticeLocalStore`의 쓰기 mutex가 목록 교체·읽음 저장·비우기를 직렬화하고, 인증 상태 확인은 그 mutex 안에서 저장 직전에 한다. `core:auth`가 인증 상태를 바꾼 뒤에 비우므로, 비운 뒤 도착한 응답은 이 확인에서 걸러진다. 별도 세션 식별자나 행별 소유자 가드는 두지 않으므로 삭제 실패와 재인증 뒤 도착한 이전 요청까지 차단하는 계약은 아니다.

유효한 빈 목록과 해석 불가능한 응답은 서로 다른 결과다. 응답 필터링·기본값·저장 교체·읽음 보존 계약은 data 층 테스트가 고정한다.

모든 소식의 사진과 본문은 목록 카드 안에서 펼친다. 별도 상세 화면과 단건 소식 조회 계약은 두지 않는다.
