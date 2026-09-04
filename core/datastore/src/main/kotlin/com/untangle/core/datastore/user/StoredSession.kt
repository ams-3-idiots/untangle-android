package com.untangle.core.datastore.user

/**
 * @property userId 계측 신원의 정본. 서버가 빠뜨린 응답으로 덮이지 않도록 nullable이며, 부재는
 *   "없다"가 아니라 "모른다"라서 기존 값을 승계한다.
 */
data class StoredSession(
    val accessToken: String,
    val refreshToken: String,
    val userId: String? = null,
)
