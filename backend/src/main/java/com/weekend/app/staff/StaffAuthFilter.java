package com.weekend.app.staff;

import com.weekend.app.auth.AuthService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Team pages use the same mobile-number login as guests. For /api/admin/** this looks up whether the logged-in
 * number is on the team, and with which role. Role changes take effect on the next request.
 */
public class StaffAuthFilter extends OncePerRequestFilter {

    public static final String ATTRIBUTE = Staff.class.getName();

    private final AuthService auth;
    private final StaffService staff;

    public StaffAuthFilter(AuthService auth, StaffService staff) {
        this.auth = auth;
        this.staff = staff;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/admin/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        auth.current(request).flatMap(g -> staff.active(g.phone())).ifPresent(member -> {
            request.setAttribute(ATTRIBUTE, member);
            var token = new UsernamePasswordAuthenticationToken(member, null, List.of(
                    new SimpleGrantedAuthority("ROLE_STAFF"),
                    new SimpleGrantedAuthority("ROLE_" + member.role().name())));
            SecurityContextHolder.getContext().setAuthentication(token);
        });
        chain.doFilter(request, response);
    }
}
