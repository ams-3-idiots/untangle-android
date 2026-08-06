package com.untangle.core.common.model

import androidx.annotation.StringRes
import com.untangle.core.common.R

/**
 * 할 일의 중요도(우선순위) 3단계 — todo·chat·core:ui(색 매핑·배지)가 공유하는 도메인 enum.
 *
 * compose-free: 색은 core:ui의 `UntangleColors.priority(Importance)` 확장이 담당한다.
 * DB `tasks.importance` 정수(1=HIGH·2=MEDIUM·3=LOW, NULL=미지정)와의 변환(ACL)은 각 피처
 * `data/mapper`가 소유한다 — 이 타입은 저장 표현을 모르고, NULL 폴백도 피처별로 다르다
 * (todo=LOW·chat=MEDIUM)라 각 매퍼가 결정한다.
 *
 * @property labelRes 배지에 노출하는 라벨의 문자열 리소스 — 해석은 `stringResource`를 쓸 수 있는
 * 호출부(Compose)가 한다.
 */
enum class Importance(@StringRes val labelRes: Int) {
    HIGH(R.string.common_importance_high),
    MEDIUM(R.string.common_importance_medium),
    LOW(R.string.common_importance_low),
}
