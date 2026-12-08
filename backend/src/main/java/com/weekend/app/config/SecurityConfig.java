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
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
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

    /**
     * What the browser may load. Outside services: Razorpay checkout, Cloudflare Turnstile (bot check), Google
     * Fonts, Google Analytics, Cloudinary photos and uploads, and Sentry error reports.
     */
    static final String CSP = String.join("; ",
            "default-src 'self'",
            "script-src 'self' https://checkout.razorpay.com https://challenges.cloudflare.com"
                    + " https://www.googletagmanager.com",
            "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com",
            "font-src 'self' https://fonts.gstatic.com data:",
            "img-src 'self' data: blob: https://res.cloudinary.com https://*.razorpay.com"
                    + " https://www.googletagmanager.com https://*.google-analytics.com",
            "connect-src 'self' https://api.cloudinary.com https://*.razorpay.com https://*.google-analytics.com"
                    + " https://*.analytics.google.com https://www.googletagmanager.com https://*.sentry.io",
            "frame-src https://*.razorpay.com https://challenges.cloudflare.com",
            "frame-ancestors 'none'",
            "form-action 'self'",
            "base-uri 'self'",
            "object-src 'none'");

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
                .headers(h -> h
                        .contentSecurityPolicy(c -> c.policyDirectives(CSP))
                        .httpStrictTransportSecurity(t -> t.includeSubDomains(true).maxAgeInSeconds(31_536_000))
                        .referrerPolicy(r -> r.policy(ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .frameOptions(f -> f.deny())
                        .permissionsPolicyHeader(pp -> pp.policy(
                                "camera=(), microphone=(), geolocation=(self), payment=(self \"https://checkout.razorpay.com\")")))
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
