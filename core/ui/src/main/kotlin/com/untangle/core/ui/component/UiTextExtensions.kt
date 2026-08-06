package com.untangle.core.ui.component

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.untangle.core.common.ui.UiText

@Composable
fun UiText.asString(): String = when (this) {
    // 인자가 없으면 String.format을 태우지 않는다 — 문구 속 `%`가 그대로 남아야 한다.
    is UiText.Res -> if (args.isEmpty()) stringResource(id) else stringResource(id, *args.toTypedArray())
    is UiText.Raw -> value
}

// [asString]으로 대체하면 도착분을 상태에 담아 두는 우회가 필요해지고, 그러면 같은 문구가
// 연달아 올 때 조용히 드롭되며 `showSnackbar`의 서스펜드가 만들던 backpressure도 사라진다.
fun UiText.resolve(context: Context): String = when (this) {
    is UiText.Res -> if (args.isEmpty()) context.getString(id) else context.getString(id, *args.toTypedArray())
    is UiText.Raw -> value
}
