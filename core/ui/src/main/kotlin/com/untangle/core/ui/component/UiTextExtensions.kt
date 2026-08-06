package com.untangle.core.ui.component

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.untangle.core.common.ui.UiText

/**
 * [UiText] 해석 지점 — `core:common`은 compose-free라 리소스 조회를 할 수 없고, 그 해석을
 * Compose를 볼 수 있는 이 층이 소유한다(`PriorityColorMapping`과 같은 형태).
 */
@Composable
fun UiText.asString(): String = when (this) {
    // 인자가 없으면 String.format을 태우지 않는다 — 문구 속 `%`가 그대로 남아야 한다.
    is UiText.Res -> if (args.isEmpty()) stringResource(id) else stringResource(id, *args.toTypedArray())
    is UiText.Raw -> value
}

/**
 * 컴포지션 밖에서 쓰는 해석 — SideEffect 수집 코루틴처럼 `@Composable`을 부를 수 없는 자리용.
 * 컨텍스트는 `LocalContext.current`로 컴포지션에서 읽어 넘긴다.
 *
 * [asString]으로 대체하면 "메시지가 도착한 순간"과 "그 문자열을 읽는 순간"이 갈라져,
 * 도착분을 상태에 담아 두는 우회가 필요해진다 — 그러면 같은 문구가 연달아 올 때 조용히 드롭되고
 * `showSnackbar`의 서스펜드가 만들던 backpressure도 사라진다.
 */
fun UiText.resolve(context: Context): String = when (this) {
    is UiText.Res -> if (args.isEmpty()) context.getString(id) else context.getString(id, *args.toTypedArray())
    is UiText.Raw -> value
}
