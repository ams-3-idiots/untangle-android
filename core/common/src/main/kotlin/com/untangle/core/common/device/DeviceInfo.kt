package com.untangle.core.common.device

import android.os.Build

/**
 * 서버가 세션에 붙여 두는 기기 설명. `const`가 아닌 이유는 [Build] 값이 런타임에 정해지기 때문이다.
 *
 * 실 로그인과 debug `test-login`이 **같은 문자열**을 보내야 서버의 세션 목록에서 한 기기로 읽힌다 —
 * 두 벌로 두면 포맷이 갈릴 때 같은 기기가 둘로 보인다.
 */
val DEVICE_INFO: String = "Android ${Build.VERSION.RELEASE} / ${Build.MODEL}"
