package com.rentador.shared.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Eagerly materialises the deferred {@link CsrfToken} on every request so the {@code XSRF-TOKEN}
 * cookie is written even for safe / initial GET requests.
 *
 * <p>Without this, the token is only rendered when something reads it, which means a freshly loaded
 * SPA has no cookie to echo on its first login POST and that POST fails CSRF validation. Forcing the
 * token to render here guarantees the cookie is present after the SPA's first GET (the bootstrap).
 */
final class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
        HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
        throws ServletException, IOException {
        CsrfToken csrfToken = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        // Reading the token value triggers the repository to persist the cookie.
        if (csrfToken != null) {
            csrfToken.getToken();
        }
        filterChain.doFilter(request, response);
    }
}
