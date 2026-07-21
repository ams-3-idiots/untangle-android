package com.untangle.feature.login.domain.model

/**
 * Identity providers this feature can log in with. [wire] is the exact string the backend's
 * `POST api/v1/auth/login` body expects for its `provider` field. Only Google ships today;
 * the enum exists so the wire value has a single source of truth (used in the login request DTO).
 */
internal enum class LoginProvider(val wire: String) {
    GOOGLE("GOOGLE"),
}
