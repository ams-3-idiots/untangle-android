package com.untangle.core.network.error

/**
 * Well-known HTTP status codes, resolved from a raw response code. Codes not modeled here
 * resolve to [Unknown] — the exact code is always preserved on
 * [HttpResponseException.rawCode], so the coarser enum loses no information.
 */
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
        /** Resolves [code] to a known status, falling back to [Unknown]. */
        fun create(code: Int): HttpResponseStatus =
            entries.firstOrNull { it.code == code } ?: Unknown
    }
}
