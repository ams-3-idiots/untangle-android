# :feature:notice

## 책임

서버 소식의 전송·도메인 해석, 피처 전용 Room DB의 마지막 수신 목록·읽음 상태, 소식 목록·상세 화면을 소유한다. app에는 `NoticeStorageWipe`와 목록·상세 Route 진입점만 공개한다.

## 의존성

- `core:network`의 구성된 `Retrofit`, `checkResponse`, 전송 예외 계약을 사용한다.
- `core:auth`의 인증 상태만 관찰한다. 토큰 문자열은 읽지 않으며 `Unauthenticated`에서 자기 DB를 비운다.
- `core:database`에서는 무한 DAO Flow의 `retryOnError`만 사용한다. 소식 데이터와 DB는 이 피처가 계속 소유한다.
- service·DTO가 직접 사용하는 Retrofit과 kotlinx.serialization을 선언한다. 테스트의 전송 계약 검증에 MockWebServer와 Retrofit converter를 사용한다.
- 목록·상세 화면은 feature convention의 Compose·Nav3·designsystem·UI 의존을 사용한다. 상세 원격 이미지는 Coil의 독립 OkHttp 클라이언트로 불러와 앱 API의 인증 헤더를 붙이지 않는다.
- 다른 피처·app을 의존하지 않는다.
- `untangle.android.feature`와 Room·serialization을 사용한다.

## 경계

DTO와 매퍼는 `data/remote/dto`가, 전송 예외의 도메인 실패 번역은 `data/repository`가 소유한다. RemoteDataSource는 service 호출과 `checkResponse` 언랩만 한다. Repository 계약은 `Result<List<Notice>>`이고 모든 실패 값은 `NoticeFailure`다. 매퍼의 응답 해석 실패는 그대로 보존하고, 전송 실패는 원인을 가진 도메인 실패로 번역한다. 취소는 실패 값으로 반환하지 않고 다시 전파한다.

Room이 화면의 정본이다. 성공적으로 해석한 응답만 저장 목록 전체를 교체하며, 남아 있는 id의 읽음은 보존하고 빠진 id는 지운다. 빈 성공 응답도 목록을 비우고 수신 이력은 남긴다. 인증 상태가 `Authenticated`가 아니면 응답을 저장하지 않는다.

`NoticeLocalStore`의 쓰기 mutex가 목록 교체·읽음 저장·인증 해제 비우기를 직렬화한다. 응답 저장 직전에 인증 상태를 확인하고 `Authenticated`가 아니면 저장하지 않는다. `Loading`과 `Authenticated`는 비우지 않고, 상태 판정이라 앱 시작 시 이미 `Unauthenticated`여도 비운다. 별도 세션 식별자나 행별 소유자 가드는 두지 않으므로 삭제 실패와 재인증 뒤 도착한 이전 요청까지 차단하는 계약은 아니다.

유효한 빈 목록과 해석 불가능한 응답은 서로 다른 결과다. 응답 필터링·기본값·저장 교체·읽음 보존 계약은 data 층 테스트가 고정한다.

목록 화면은 저장 목록을 최신순으로 보여 준다. 이미지가 없고 본문이 사용자 인지 문자 150자 이하면 카드 안에서 여러 항목을 독립적으로 펼치며, 그 밖에는 상세로 이동한다. 재수신으로 카드가 상세 대상이 되면 펼침을 해제한다. 펼침 상태는 저장하지 않고 읽음은 누를 때 낙관적으로 반영하며, 읽음 저장은 화면 수명이 끝나도 완료한다. 저장 실패는 기록하되 화면 상태를 되돌리지 않는다. 저장 목록이 있으면 재수신 중이거나 실패해도 목록을 유지하고, 수신 이력이 있는 빈 목록은 빈 상태로 유지한다. 목록과 수신 이력의 관찰 실패는 기록하고 재구독한다.

상세 화면은 Room의 단일 소식을 관찰하고 진입 때 읽음으로 바꾼다. 관찰 실패는 기록하고 재구독하며, 읽음 저장은 화면 수명이 끝나도 완료하고 실패하면 기록하되 화면을 닫지 않는다. id가 없거나 표시 중 삭제되면 뒤로 가며, 이미지 로드가 실패하면 이미지 영역과 간격을 함께 제거한다. 본문은 서버 문자열을 그대로 표시하고 별도 마크다운 해석을 하지 않는다.
