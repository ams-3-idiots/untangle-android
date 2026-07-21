package com.untangle.core.network

/**
 * Recursion-guard sentinel header for the shared auth stack.
 *
 * Requests to the **auth endpoints themselves** (login / token refresh) carry
 * this header so the auth machinery does not try to authenticate — or refresh —
 * them and spiral into infinite recursion:
 *  - the application [com.untangle.core.network.interceptor.AuthInterceptor]
 *    **strips** the header (so it never reaches the server) and sends the request
 *    unauthenticated (no `Authorization: Bearer`);
 *  - the [com.untangle.core.network.interceptor.TokenAuthenticator] **skips**
 *    refresh when a 401 response carries a request bearing this header.
 *
 * `feature:login` attaches it on its own login/refresh calls (e.g. via a
 * per-request header on that feature's Retrofit service).
 */
const val AUTH_SKIP_HEADER = "X-Untangle-Auth-Skip"
