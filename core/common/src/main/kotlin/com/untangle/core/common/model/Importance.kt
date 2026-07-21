package com.untangle.core.common.model

/**
 * 할 일의 중요도(우선순위) 3단계. **피처 공유 도메인 타입**이다(#110).
 *
 * todo·chat이 각자 자기 `domain/`에 중복 정의하던 `Importance`(+ 서로를 잇던 `ImportanceBridge`)를
 * 폐기하고 core:common의 단일 타입으로 합쳤다. 이제 두 피처와 core:ui(색 매핑·배지)가 이 enum을
 * 그대로 import한다 — 브리지 변환이 사라진다. compose-free(Color 의존 없음)이므로 색은 core:ui의
 * `UntangleColors.priority(Importance)` 확장이 담당하고, 여기서는 배지 마이크로카피만 [label]로 쥔다.
 *
 * ### 영속화 코드 매핑(#108)
 * DB의 `tasks.importance`는 정수(1=HIGH · 2=MEDIUM · 3=LOW, NULL=미지정)로 저장된다. enum ↔ 정수
 * 변환은 각 피처 `data/mapper`의 ACL(`Importance.toCode`/`Int?.toImportance`)이 소유한다 —
 * 이 타입 자체는 저장 표현을 모른다(정수 코드를 여기 박아두지 않는다). NULL 폴백은 피처별로 다르다
 * (todo=LOW·chat=MEDIUM)라 각 매퍼가 결정한다.
 *
 * @property label 배지에 노출하는 한국어 라벨.
 */
enum class Importance(val label: String) {
    HIGH("높음"),
    MEDIUM("중간"),
    LOW("낮음"),
}
