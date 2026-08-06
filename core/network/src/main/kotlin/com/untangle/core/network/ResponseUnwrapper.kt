package com.untangle.core.network

import com.untangle.core.network.error.HttpResponseException
import com.untangle.core.network.error.HttpResponseStatus
import retrofit2.Response

/**
 * 오프라인/전송 실패는 **여기서 매핑하지 않는다** — CallAdapter가 없어 [java.io.IOException]이
 * suspend 호출에서 그대로 전파되고, 세 실패 계열(HTTP/오프라인/기타)의 구분은 피처 Repository의
 * `runCatching` 단일 지점이 맡는다.
 */
fun <T> checkResponse(response: Response<T>): T {
    if (response.isSuccessful) {
        return response.body()
            ?: throw IllegalStateException(
                "Successful response with null body: ${response.raw().request.url}",
            )
    }
    val errorBody = response.errorBody()?.string()
    throw HttpResponseException(
        status = HttpResponseStatus.create(response.code()),
        rawCode = response.code(),
        errorRequestUrl = response.raw().request.url.toString(),
        msg = "Http Request Failed (${response.code()}) ${response.message()}, $errorBody",
        cause = errorBody?.let(::Throwable),
    )
}

inline fun <T, R> checkResponse(response: Response<T>, transform: (T) -> R): R =
    transform(checkResponse(response))

/**
 * body 없는 성공(204 No Content)용. 제네릭 오버로드는 2xx+null body를 에러로 보므로 정상 204에
 * 오발화한다 — `Response<Unit>` 인자가 이 비제네릭 오버로드로 해상되어 호출부가 204-safe해진다.
 */
fun checkResponse(response: Response<Unit>) {
    if (response.isSuccessful) return
    val errorBody = response.errorBody()?.string()
    throw HttpResponseException(
        status = HttpResponseStatus.create(response.code()),
        rawCode = response.code(),
        errorRequestUrl = response.raw().request.url.toString(),
        msg = "Http Request Failed (${response.code()}) ${response.message()}, $errorBody",
        cause = errorBody?.let(::Throwable),
    )
}
