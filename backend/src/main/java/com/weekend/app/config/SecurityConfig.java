package com.weekend.app.config;

import com.weekend.app.auth.AuthService;
import com.weekend.app.auth.RequestGuard;
import com.weekend.app.staff.AuditFilter;
import com.weekend.app.staff.StaffAuthFilter;
import com.weekend.app.staff.StaffRepository;
import com.weekend.app.staff.StaffService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.csrf.CsrfFilter;

/**
 * Everyone logs in with a mobile number and a one-time code. Team pages (/api/admin/**) also need the number to be
 * on the team, with a role:
 * OWNER everything; MANAGER everything except the team list and audit log; SUPPORT read-only plus host sign-ups and
 * hiding reviews. Host pages check the farmhouse's host number in HostAccess. Public endpoints are open.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, AuthService auth, StaffService staff,
                                    StaffRepository staffRepo) throws Exception {
        http
                // Replaced by RequestGuard: the session cookie needs an X-Requested-With header on changes.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(b -> b.disable())
                .formLogin(f -> f.disable())
                .addFilterBefore(new RequestGuard(), CsrfFilter.class)
                .addFilterBefore(new StaffAuthFilter(auth, staff), AnonymousAuthenticationFilter.class)
                .addFilterAfter(new AuditFilter(staffRepo), AuthorizationFilter.class)
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/admin/staff/**", "/api/admin/staff", "/api/admin/audit").hasRole("OWNER")
                        .requestMatchers(HttpMethod.GET, "/api/admin/**").hasRole("STAFF")
                        .requestMatchers(HttpMethod.POST, "/api/admin/reviews/*/hidden",
                                "/api/admin/applications/*/status").hasRole("STAFF")
                        .requestMatchers("/api/admin/**").hasAnyRole("OWNER", "MANAGER")
                        .anyRequest().permitAll())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((req, res, ex) -> json(res, 401, "Please log in with a team number"))
                        .accessDeniedHandler((req, res, ex) -> json(res, 403, "Your team role can't do this")));
        return http.build();
    }

    private static void json(HttpServletResponse res, int status, String message) throws java.io.IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
