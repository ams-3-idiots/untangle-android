package com.untangle.feature.login.domain.model

/** [wire]는 백엔드 login body `provider` 필드가 기대하는 정확한 문자열이다. */
internal enum class LoginProvider(val wire: String) {
    GOOGLE("GOOGLE"),
}
