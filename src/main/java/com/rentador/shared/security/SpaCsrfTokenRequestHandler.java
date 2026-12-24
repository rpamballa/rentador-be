package com.rentador.shared.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.function.Supplier;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;

/**
 * CSRF request handler implementing the Spring Security "Single-Page Application" recipe.
 *
 * <p>The admin SPA reads the raw {@code XSRF-TOKEN} cookie value (written by {@link
 * org.springframework.security.web.csrf.CookieCsrfTokenRepository#withHttpOnlyFalse()}) and echoes
 * it verbatim in the {@code X-XSRF-TOKEN} header. Spring Security 6's default {@link
 * XorCsrfTokenRequestAttributeHandler} expects a BREACH-masked token, so it rejects the raw value
 * and the request fails with 403.
 *
 * <p>This handler keeps the Xor handler for {@link #handle} (so tokens rendered into the response /
 * cookie remain masked, preserving BREACH protection) but resolves the incoming token with the
 * plain handler when the value arrives via the header (the SPA case), accepting the raw token. Form
 * posts (no header) continue to be resolved with the Xor handler so masked tokens still validate.
 */
final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {

    private final XorCsrfTokenRequestAttributeHandler xor = new XorCsrfTokenRequestAttributeHandler();
    private final CsrfTokenRequestAttributeHandler plain = new CsrfTokenRequestAttributeHandler();

    @Override
    public void handle(
        HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
        // Render/defer the token using the Xor handler to retain BREACH protection.
        this.xor.handle(request, response, csrfToken);
    }

    @Override
    public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
        // If the token arrives in the header (SPA echoing the raw cookie value), resolve it as-is.
        // Otherwise (form body parameter), resolve via the Xor handler to validate the masked token.
        if (request.getHeader(csrfToken.getHeaderName()) != null) {
            return this.plain.resolveCsrfTokenValue(request, csrfToken);
        }
        return this.xor.resolveCsrfTokenValue(request, csrfToken);
    }
}
