# :feature:notice

## 책임

서버 소식의 전송과 도메인 해석을 소유한다. 저장·읽음 상태·화면·app 진입 배선은 없다. 공개 진입점이 없는 동안 모든 구현 심볼은 `internal`이다.

## 의존성

- 프로젝트 의존은 `core:network`뿐이다. 구성된 `Retrofit`, `checkResponse`, 전송 예외 계약을 사용한다.
- service·DTO가 직접 사용하는 Retrofit과 kotlinx.serialization을 선언한다. 테스트의 전송 계약 검증에 MockWebServer와 Retrofit converter를 사용한다.
- 다른 피처·app을 의존하지 않는다. 저장·인증·UI core 의존을 미리 추가하지 않는다.
- Route·NavKey가 없으므로 `untangle.android.library`와 Hilt를 사용한다. `untangle.android.feature`의 Compose·Nav3·UI 자동 의존은 필요하지 않다.

## 경계

DTO와 매퍼는 `data/remote/dto`가, 전송 예외의 도메인 실패 번역은 `data/repository`가 소유한다. RemoteDataSource는 service 호출과 `checkResponse` 언랩만 한다. Repository 계약은 `Result<List<Notice>>`이고 모든 실패 값은 `NoticeFailure`다. 매퍼의 응답 해석 실패는 그대로 보존하고, 전송 실패는 원인을 가진 도메인 실패로 번역한다. 취소는 실패 값으로 반환하지 않고 다시 전파한다.

유효한 빈 목록과 해석 불가능한 응답은 서로 다른 결과다. 응답 필터링과 기본값 계약은 매퍼 테스트가 고정한다.
