package com.weekend.app.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Cross-site request forgery guard. The session cookie is SameSite=Lax, and on top of that every change sent with
 * the cookie must carry an X-Requested-With header. Other websites can't add that header without our permission
 * (the browser asks first, and we don't allow other origins), so a form or script elsewhere can't act as the user.
 */
public class RequestGuard extends OncePerRequestFilter {

    private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return SAFE.contains(request.getMethod()) || AuthService.bearer(request).isPresent()
                || SessionCookie.read(request).isEmpty();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("X-Requested-With");
        if (header == null || header.isBlank()) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"Please reload the page and try again\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
