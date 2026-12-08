package com.weekend.app.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;

/**
 * The login session lives in an httpOnly cookie: page scripts can't read it, so a malicious script can't steal it.
 * SameSite=Lax stops other sites from sending it with form posts; the X-Requested-With check in RequestGuard
 * covers the rest.
 */
public final class SessionCookie {

    public static final String NAME = "wk_session";
    public static final Duration LIFETIME = Duration.ofDays(60);

    private SessionCookie() {
    }

    public static void set(HttpServletResponse response, String token, boolean secure) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(NAME, token)
                .httpOnly(true).secure(secure).sameSite("Lax").path("/").maxAge(LIFETIME).build().toString());
    }

    public static void clear(HttpServletResponse response, boolean secure) {
        response.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(NAME, "")
                .httpOnly(true).secure(secure).sameSite("Lax").path("/").maxAge(0).build().toString());
    }

    public static Optional<String> read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        return Arrays.stream(cookies).filter(c -> NAME.equals(c.getName())).map(Cookie::getValue)
                .filter(v -> v != null && !v.isBlank()).findFirst();
    }

    /** Behind Render's proxy request.isSecure() is true when forward headers are on; always secure in production. */
    public static boolean secure(HttpServletRequest request) {
        return request.isSecure() || "https".equalsIgnoreCase(request.getHeader("X-Forwarded-Proto"));
    }
}
