package com.untangle.core.network

/**
 * Recursion-guard sentinel header, attached by `feature:login` on requests to the **auth
 * endpoints themselves** (login / token refresh) so the auth machinery cannot recurse:
 *  - the Auth interceptor sends such a request unauthenticated, leaving the sentinel in place;
 *  - the token authenticator **skips** refresh when a 401's request bears it (refreshing a
 *    failed refresh would recurse forever);
 *  - a network interceptor strips it just before the wire, so it never reaches the server.
 */
const val AUTH_SKIP_HEADER = "X-Untangle-Auth-Skip"
