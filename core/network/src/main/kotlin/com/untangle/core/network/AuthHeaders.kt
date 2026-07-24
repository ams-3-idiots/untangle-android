package com.untangle.core.network

/**
 * Recursion-guard sentinel header, attached by `feature:login` on requests to the **auth
 * endpoints themselves** (login / token refresh) so the auth machinery cannot recurse:
 *  - [com.untangle.core.network.interceptor.AuthInterceptor] **strips** it (never reaches
 *    the server) and sends the request unauthenticated;
 *  - [com.untangle.core.network.interceptor.TokenAuthenticator] **skips** refresh when a
 *    401's request bears it (refreshing a failed refresh would recurse forever).
 */
const val AUTH_SKIP_HEADER = "X-Untangle-Auth-Skip"
