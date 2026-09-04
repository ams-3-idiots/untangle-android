---
name: 작업
about: substantive 작업의 spec·플랜·산출물 계약을 담는 단일 저장처
title: ''
labels: ''
assignees: ''
---

<!--
이 issue 본문이 spec·플랜의 단일 저장처다 — 저장소 안에 브리프 파일(.md)을 만들지 않는다.
`superpowers:brainstorming`의 spec과 `superpowers:writing-plans`의 플랜을 여기에 쓴다
(두 스킬 모두 "User preferences for location override this default"를 명시).
-->

## 목표

<!-- 완료 시 달라지는 것 1~2문장 -->

## Global Constraints

<!--
writing-plans의 Global Constraints 블록. 모든 task의 요구사항이 이 절을 암묵적으로 포함한다.
버전 하한·의존성 제한·명명/카피 규칙·정확한 값을 spec에서 그대로 옮긴다.
-->

## 산출물 계약

**4범주를 전부 점검한다 — 해당 없으면 "해당 없음"이라고 적는다.**
빈칸으로 남기지 마라. 플랜에 안 들어간 산출물은 종료 대조에서 **모든 항목이 ✅인 채로 유실된다.**

### 코드
- [ ] <!-- 수정/신규 모듈·파일 -->

### 문서
- [ ] 변경 이력 행 추가 (`docs/decisions/changelog.md` — 루트 `CLAUDE.md`가 아니다)
- [ ] `module-dependency-contract` 갱신 <!-- 모듈·의존성 변경 시 -->
- [ ] `docs/ios/iOS-Porting-Guide.md` 갱신 <!-- 구조 변경 시 동반(같은 PR) -->

### 프로세스
- [ ] 전용 브랜치 · PR 생성 · 이 issue 연결 <!-- 머지는 사용자 승인 후 -->
- [ ] iOS 반영 issue 생성 <!-- 아래 parity 판정이 ①/②면 필수 -->

### 검증 증거
- [ ] `gradle-build-check` — `:app:assembleDebug` green
- [ ] 유닛 테스트 green <!-- 수·실패 수를 명시 -->
- [ ] `verify-screen` — 에뮬 실행 확인 <!-- UI 변경 시. 못 했으면 "못 했다"고 적는다 -->

## 완료 기준

**체크 가능한 항목만.** "잘 동작한다" · "품질이 좋다" 류 금지.

- [ ]

## iOS parity 판정

`cross-repo-parity` 스킬로 판정한다. 하나 고르고 근거를 적는다.

- [ ] **① 구조 변경 → 미러 issue** (모듈·의존성·계약 §·하네스·계층 형상)
- [ ] **② 제품·데이터 변경 → 구현 issue** (화면/UX·스키마·도메인 규칙·공유 계약 값)
- [ ] **③ 플랫폼 디테일 → issue 없음** (근거를 변경 이력에 남긴다)

근거:

## 스코프 제외

<!-- 이번에 하지 않는 것 -->

## 가정

<!-- 조사로 대신 내린 결정 + 근거. 조용한 결정이 되지 않게 남긴다 -->

---

<!--
종료 시 `superpowers:verification-before-completion`으로 대조한다.
완료 기준은 "전부 ✅"가 아니라 **"모든 항목이 설명됨"** 이다 —
누락(❌)을 숨기지 말고 사유와 함께 남겨라.
-->
