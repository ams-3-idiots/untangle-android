package com.untangle.core.common.time

import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * DB `tasks`의 시각 컬럼(created_at·updated_at·deleted_at·edited_at)에 쓰는 표준 포맷 —
 * UTC ISO-8601 + 밀리초 3자리 고정. 밀리초를 3자리로 못박아 **사전순 정렬 = 시간순 정렬**이
 * 성립한다(불변식은 TimestampsTest가 고정). [Locale.ROOT]·[ZoneOffset.UTC]로 로케일/존 영향 배제.
 */
private val TIMESTAMP_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.ROOT)

/**
 * 지금 시각을 [TIMESTAMP_FORMAT] 문자열로 반환한다. 시각 스탬프가 필요한 모든 지점
 * (생성·수정·soft delete)이 이 함수 하나를 쓴다.
 */
fun utcNowIsoMillis(): String =
    ZonedDateTime.now(ZoneOffset.UTC).format(TIMESTAMP_FORMAT)
