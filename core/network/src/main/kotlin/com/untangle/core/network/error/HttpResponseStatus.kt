package com.untangle.core.network.error

enum class HttpResponseStatus(val code: Int, val msg: String) {
    Ok(200, "Ok"),
    Created(201, "Created"),
    Accepted(202, "Accepted"),
    NoContent(204, "No Content"),
    BadRequest(400, "Bad Request"),
    Unauthorized(401, "Unauthorized"),
    Forbidden(403, "Forbidden"),
    NotFound(404, "Not Found"),
    MethodNotAllowed(405, "Method Not Allowed"),
    RequestTimeout(408, "Request Timeout"),
    Conflict(409, "Conflict"),
    Gone(410, "Gone"),
    UnprocessableEntity(422, "Unprocessable Entity"),
    TooManyRequests(429, "Too Many Requests"),
    InternalServerError(500, "Internal Server Error"),
    NotImplemented(501, "Not Implemented"),
    BadGateway(502, "Bad Gateway"),
    ServiceUnavailable(503, "Service Unavailable"),
    GatewayTimeout(504, "Gateway Timeout"),
    Unknown(-1, "Unknown"),
    ;

    companion object {
        fun create(code: Int): HttpResponseStatus =
            entries.firstOrNull { it.code == code } ?: Unknown
    }
}

/** `null`(응답 없음)과 [HttpResponseStatus.Unknown]은 null — -1은 코드가 아니라 "모델에 없음"이다. */
fun HttpResponseStatus?.httpCodeOrNull(): Int? = this?.code?.takeIf { it > 0 }
