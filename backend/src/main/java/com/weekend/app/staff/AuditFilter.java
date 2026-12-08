package com.weekend.app.staff;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;

/** Writes every change a team member makes (any non-GET under /api/admin) to the audit log. */
public class AuditFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(AuditFilter.class);
    private static final int MAX_DETAIL = 2000;

    private final StaffRepository repo;

    public AuditFilter(StaffRepository repo) {
        this.repo = repo;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String m = request.getMethod();
        return !request.getRequestURI().startsWith("/api/admin/")
                || "GET".equals(m) || "HEAD".equals(m) || "OPTIONS".equals(m);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var wrapped = new ContentCachingRequestWrapper(request, MAX_DETAIL);
        try {
            chain.doFilter(wrapped, response);
        } finally {
            if (request.getAttribute(StaffAuthFilter.ATTRIBUTE) instanceof Staff member) {
                try {
                    String body = new String(wrapped.getContentAsByteArray(), StandardCharsets.UTF_8);
                    repo.audit(member.phone(), member.name(), request.getMethod() + " " + request.getRequestURI(),
                            response.getStatus(), body.isBlank() ? null : body, request.getRemoteAddr());
                } catch (RuntimeException e) {
                    log.error("Could not write the audit log entry", e);
                }
            }
        }
    }
}
