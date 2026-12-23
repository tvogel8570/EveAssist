package com.eveassist.identity.internal;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Sends the session cookie again with each signed-in request. A browser counts the cookie's {@code Max-Age} from when it
 * was last sent, and Spring Session sends it only for a new or changed session id, so without this a user would be signed
 * out 30 days after sign-in however often they came back (see identity-and-tokens.md, Sessions).
 * <p>
 * It runs after Spring Security, so sign-out, which the security chain answers itself, never gets here. A visitor who is
 * not signed in is left alone: a late answer to an old request could otherwise put back the id that sign-in replaced.
 */
@Component
class SessionCookieRenewal extends OncePerRequestFilter {

    private final CookieSerializer cookies;

    SessionCookieRenewal(CookieSerializer cookies) {
        this.cookies = cookies;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (request.getUserPrincipal() != null && request.isRequestedSessionIdValid()) {
            // before the chain: afterwards the response may be sent already
            cookies.writeCookieValue(
                    new CookieSerializer.CookieValue(request, response, request.getRequestedSessionId()));
        }
        chain.doFilter(request, response);
    }
}
