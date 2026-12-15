# :core:report — 신고 전송(`POST report`)

> 의존성·경계 규칙 정본: `.claude/skills/module-dependency-contract`.

## 역할
- chat(대화 신고)·settings(피드백 신고)·todo(피드백 요청 시트)가 같은 엔드포인트로 보내는 신고 전송을 한 곳에 둔다. 공개 표면은 `ReportRemoteDataSource.submit` 하나이고, service·DTO·Hilt 모듈은 internal이다.
- **서버 계약은 여기서 지킨다** — `content` 2000자·`sessionText` 20000자로 자르고, 빈 `content`는 `reportType`(wire 코드)으로 채운다. 사람이 읽는 라벨로 채우면 기기 언어가 신고 본문을 바꾼다. `ReportRemoteDataSourceTest`가 잠근다.
- 실패는 잡지 않고 던진다(`HttpResponseException`·`IOException`). 잡아서 문구를 고르는 일은 쓰는 피처의 ViewModel이다.

## 여기 두지 않는 것
- 신고 유형 enum과 그 wire 변환, 화면 문구·선언 순서 계약 → 쓰는 피처의 `domain/model/`·`data/mapper/`. 이 모듈은 wire 문자열만 받는다(피처 domain이 core 타입을 import하지 않게).
- 피드백 요청 시점 판정·경로 표식(`intent: `) → `feature:todo`.

## 의존성
- `:core:network`(`checkResponse`·공유 `Retrofit`)만 의존한다. 외부는 retrofit·kotlinx-serialization·Hilt다.
- 이 모듈을 의존하는 곳은 신고를 보내는 피처 impl(`feature:chat`·`feature:settings`·`feature:todo`)의 `data/repository/` 구현이다.
