# :feature:notice:api · :impl

## 책임

서버 소식의 전송·도메인 해석, 피처 전용 Room DB의 마지막 수신 목록·읽음 상태, 소식 목록 화면을 소유한다. impl은 app에 목록 진입점(`NoticeRoute`·`noticeEntry`)만 공개한다. api는 키 `NoticeNavKey`(`data object : NavKey`)를 내놓는다.

## 의존성

- `core:auth`에서는 저장 직전의 인증 상태만 읽는다. 토큰 문자열은 읽지 않는다.
- 세션이 사라지면 자기 DB를 비우도록 `NoticeStorageCleaner`를 `core:cache`의 `CacheCleaner`로 등록한다. 언제 부를지는 `core:auth`가 정한다. DB 모듈이 삭제 의도 기록을 감싼 cleaner를 등록하며, 미완료 파일 초기화는 다음 프로세스의 저장소 생성 전에 수행한다. 시작 초기화에 실패한 DB는 onOpen에서 접근을 막는다.
- `core:database`에서는 무한 DAO Flow의 `retryOnError`만 사용한다. 소식 데이터와 DB는 이 피처가 계속 소유한다.
- 카드의 원격 이미지는 Coil의 독립 OkHttp 클라이언트로 불러와 앱 API의 인증 헤더를 붙이지 않는다.

## 경계

DTO와 매퍼는 `data/remote/dto`가, 전송 예외의 도메인 실패 번역은 `data/repository`가 소유한다. RemoteDataSource는 service 호출과 `checkResponse` 언랩만 한다. Repository 계약은 `Result<List<Notice>>`이고 모든 실패 값은 `NoticeFailure`다. 매퍼의 응답 해석 실패는 그대로 보존하고, 전송 실패는 원인을 가진 도메인 실패로 번역한다. 취소는 실패 값으로 반환하지 않고 다시 전파한다.

Room이 화면 목록의 정본이다. 수신 이력은 저장하지 않으며, 요청 상태는 화면의 메모리에만 둔다. 성공적으로 해석한 응답만 저장 목록 전체를 교체한다. 인증 상태가 `Authenticated`가 아니면 응답을 저장하지 않는다.

`NoticeLocalStore`의 쓰기 mutex가 목록 교체·읽음 저장·비우기를 직렬화하고, 인증 상태 확인은 그 mutex 안에서 저장 직전에 한다. `core:auth`가 인증 상태를 바꾼 뒤에 비우므로, 비운 뒤 도착한 응답은 이 확인에서 걸러진다. 별도 세션 식별자나 행별 소유자 가드는 두지 않으므로 삭제 실패와 재인증 뒤 도착한 이전 요청까지 차단하는 계약은 아니다.

유효한 빈 목록과 해석 불가능한 응답은 서로 다른 결과다. 응답 필터링·기본값·저장 교체·읽음 보존 계약은 data 층 테스트가 고정한다.

모든 소식의 사진과 본문은 목록 카드 안에서 펼친다. 별도 상세 화면과 단건 소식 조회 계약은 두지 않는다.
