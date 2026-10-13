# :feature:notice

## 책임

서버 소식의 전송·도메인 해석과 피처 전용 Room DB의 마지막 수신 목록·읽음 상태를 소유한다. 화면과 내비게이션은 아직 없다. app에 공개하는 진입점은 인증 해제 관찰을 켜는 `NoticeStorageWipe`뿐이다.

## 의존성

- `core:network`의 구성된 `Retrofit`, `checkResponse`, 전송 예외 계약을 사용한다.
- `core:auth`의 인증 상태와 영속된 비민감 `sessionInstanceId`를 관찰한다. 토큰 문자열과 nullable 계측 사용자 ID는 저장 소유권 판정에 쓰지 않으며 `Unauthenticated`이거나 세션 인스턴스가 바뀌면 자기 DB를 비운다.
- service·DTO가 직접 사용하는 Retrofit과 kotlinx.serialization을 선언한다. 테스트의 전송 계약 검증에 MockWebServer와 Retrofit converter를 사용한다.
- 다른 피처·app을 의존하지 않는다.
- Route·NavKey가 없으므로 `untangle.android.library`와 Hilt·Room을 사용한다. `untangle.android.feature`의 Compose·Nav3·UI 자동 의존은 필요하지 않다.

## 경계

DTO와 매퍼는 `data/remote/dto`가, 전송 예외의 도메인 실패 번역은 `data/repository`가 소유한다. RemoteDataSource는 service 호출과 `checkResponse` 언랩만 한다. Repository 계약은 `Result<List<Notice>>`이고 모든 실패 값은 `NoticeFailure`다. 매퍼의 응답 해석 실패는 그대로 보존하고, 전송 실패는 원인을 가진 도메인 실패로 번역한다. 취소는 실패 값으로 반환하지 않고 다시 전파한다.

Room이 화면의 정본이다. 성공적으로 해석한 응답만 저장 목록 전체를 교체하며, 같은 `sessionInstanceId`에 남아 있는 id의 읽음은 보존하고 빠진 id는 지운다. 빈 성공 응답도 목록을 비우고 수신 이력과 세션 인스턴스 식별자는 남긴다. 요청 시작 식별자와 저장 시점의 식별자가 다르면 응답을 저장하지 않는다. 세션이 바뀌면 SQL 관찰도 새 식별자로 전환해, 프로세스가 다시 시작됐거나 비우기가 지연·실패해도 옛 행을 노출하지 않는다.

`NoticeLocalStore`의 쓰기 mutex가 목록 교체·읽음 저장·세션 재조정을 직렬화한다. 요청 시작 식별자를 저장 직전·직후에 다시 확인해 인증 해제 직후 늦게 끝난 이전 세션 응답이 현재 화면에 나타나지 못하게 한다. `Loading`은 비우지 않고, 앱 시작 시 이미 `Unauthenticated`여도 비운다. 재조정 신호는 진행 중인 DB 작업과 합쳐지지 않으며 실패하면 성공할 때까지 재시도한다.

유효한 빈 목록과 해석 불가능한 응답은 서로 다른 결과다. 응답 필터링·기본값·저장 교체·읽음 보존 계약은 data 층 테스트가 고정한다.
