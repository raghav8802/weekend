package com.weekend.app.auth;

import com.weekend.app.common.ApiException;
import com.weekend.app.common.Phones;
import com.weekend.app.common.Tokens;
import com.weekend.app.config.AppProperties;
import com.weekend.app.lead.LeadRateLimiter;
import com.weekend.app.notify.Msg91Client;
import com.weekend.app.staff.StaffService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Login with a one-time code sent to the guest's mobile. Until an SMS provider is connected,
 * demo mode returns the code in the response so it can be shown on screen.
 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final Duration CODE_LIFETIME = Duration.ofMinutes(10);
    private static final Duration RESEND_WAIT = Duration.ofSeconds(30);
    private static final Duration SESSION_LIFETIME = Duration.ofDays(60);
    private static final int MAX_ATTEMPTS = 5;
    private static final int CODES_PER_PHONE_PER_DAY = 6;
    private static final int CODES_PER_IP_BEFORE_CHECK = 3;
    private static final int CODES_PER_IP_PER_HOUR = 15;
    private static final int VERIFIES_PER_IP_PER_HOUR = 40;
    private static final int ALERT_CODES_PER_HOUR = 300;

    private final JdbcClient jdbc;
    private final GuestRepository guests;
    private final AppProperties props;
    private final LeadRateLimiter limiter;
    private final BotCheck botCheck;
    private final Msg91Client sms;
    private final StaffService staff;

    public AuthService(JdbcClient jdbc, GuestRepository guests, AppProperties props, LeadRateLimiter limiter,
                       BotCheck botCheck, Msg91Client sms, StaffService staff) {
        this.staff = staff;
        this.jdbc = jdbc;
        this.guests = guests;
        this.props = props;
        this.limiter = limiter;
        this.botCheck = botCheck;
        this.sms = sms;
    }

    public record CodeSent(String phone, String demoCode) {
    }

    public record Session(String token, Guest guest) {
    }

    @Transactional
    public CodeSent sendCode(String rawPhone, String ip, String captchaToken) {
        String phone = phone(rawPhone);
        // Stop "SMS pumping": scripts asking for codes to many numbers, which costs us money per SMS.
        int fromIp = limiter.hit("otp-ip:" + ip, Duration.ofHours(1));
        if (fromIp > CODES_PER_IP_PER_HOUR) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many login attempts from your network. Try again in an hour.");
        }
        if (fromIp > CODES_PER_IP_BEFORE_CHECK && botCheck.enabled() && !botCheck.passes(captchaToken, ip)) {
            throw new ApiException(HttpStatus.PRECONDITION_REQUIRED, "Please confirm you're not a robot",
                    "CAPTCHA_REQUIRED");
        }
        Optional<OffsetDateTime> last = jdbc.sql("SELECT created_at FROM otp_codes WHERE phone = :phone")
                .param("phone", phone).query(OffsetDateTime.class).optional();
        if (last.isPresent() && last.get().isAfter(OffsetDateTime.now().minus(RESEND_WAIT))) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Please wait 30 seconds before asking for a new code");
        }
        if (limiter.hit("otp-phone:" + phone, Duration.ofDays(1)) > CODES_PER_PHONE_PER_DAY) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many codes for this number today. Try again tomorrow or contact support.");
        }
        int lastHour = limiter.hit("otp-all", Duration.ofHours(1));
        if (lastHour == ALERT_CODES_PER_HOUR) {
            log.error("Unusual number of login codes: {} in the last hour. Check for SMS abuse.", lastHour);
        }
        String code = Tokens.otp();
        jdbc.sql("""
                INSERT INTO otp_codes (phone, code_hash, attempts, expires_at, created_at)
                VALUES (:phone, :hash, 0, :expires, now())
                ON CONFLICT (phone) DO UPDATE SET code_hash = :hash, attempts = 0, expires_at = :expires,
                    created_at = now()
                """)
                .param("phone", phone)
                .param("hash", Tokens.sha256(phone + ":" + code))
                .param("expires", OffsetDateTime.now().plus(CODE_LIFETIME))
                .update();
        // Numbers that manage something (team members, hosts) always get a real SMS, so a test site that shows
        // codes on screen can't be used to open team or host pages.
        if (props.demo().otpOnScreen() && !managesSomething(phone)) {
            return new CodeSent(phone, code);
        }
        if (!sms.enabled()) {
            log.error("No SMS provider configured: login code for {} was not sent", Phones.mask(phone));
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Login codes can't be sent right now. Please try again in a few minutes.");
        }
        try {
            sms.sendOtp(phone, code);
        } catch (RuntimeException e) {
            log.error("MSG91 could not send a login code to {}: {}", Phones.mask(phone), e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "We couldn't send the SMS. Please try again.");
        }
        return new CodeSent(phone, null);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public Session verify(String rawPhone, String code, String ip) {
        String phone = phone(rawPhone);
        if (!limiter.tryAcquire("verify-ip:" + ip, VERIFIES_PER_IP_PER_HOUR, Duration.ofHours(1))) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again in an hour.");
        }
        var row = jdbc.sql("SELECT code_hash, attempts, expires_at FROM otp_codes WHERE phone = :phone FOR UPDATE")
                .param("phone", phone)
                .query((rs, i) -> new Object[]{rs.getString(1), rs.getInt(2), rs.getObject(3, OffsetDateTime.class)})
                .optional()
                .orElseThrow(() -> ApiException.badRequest("Ask for a code first"));
        if (((OffsetDateTime) row[2]).isBefore(OffsetDateTime.now()) || (int) row[1] >= MAX_ATTEMPTS) {
            jdbc.sql("DELETE FROM otp_codes WHERE phone = :phone").param("phone", phone).update();
            throw ApiException.badRequest("This code has expired. Ask for a new one.");
        }
        if (code == null || !Tokens.sha256(phone + ":" + code.trim()).equals(row[0])) {
            jdbc.sql("UPDATE otp_codes SET attempts = attempts + 1 WHERE phone = :phone").param("phone", phone).update();
            throw ApiException.badRequest("That code is not right. Check the SMS and try again.");
        }
        jdbc.sql("DELETE FROM otp_codes WHERE phone = :phone").param("phone", phone).update();

        Guest guest = guests.findOrCreate(phone);
        String token = Tokens.sessionToken();
        jdbc.sql("INSERT INTO sessions (token_hash, guest_id, expires_at) VALUES (:hash, :guest, :expires)")
                .param("hash", Tokens.sha256(token))
                .param("guest", guest.id())
                .param("expires", OffsetDateTime.now().plus(SESSION_LIFETIME))
                .update();
        return new Session(token, guest);
    }

    public void logout(HttpServletRequest request) {
        sessionToken(request).ifPresent(t -> jdbc.sql("DELETE FROM sessions WHERE token_hash = :hash")
                .param("hash", Tokens.sha256(t)).update());
    }

    /** The logged-in person, if the request carries a valid session (cookie, or a Bearer token for API clients). */
    public Optional<Guest> current(HttpServletRequest request) {
        Object cached = request.getAttribute(CURRENT);
        if (cached instanceof Guest g) {
            return Optional.of(g);
        }
        Optional<Guest> found = sessionToken(request).flatMap(token -> jdbc.sql("""
                        SELECT guest_id FROM sessions WHERE token_hash = :hash AND expires_at > now()
                        """)
                .param("hash", Tokens.sha256(token))
                .query(java.util.UUID.class).optional())
                .flatMap(guests::findById);
        found.ifPresent(g -> request.setAttribute(CURRENT, g));
        return found;
    }

    private static final String CURRENT = AuthService.class.getName() + ".current";

    /** Bearer header first (API clients and tests), then the httpOnly cookie the website uses. */
    public static Optional<String> sessionToken(HttpServletRequest request) {
        return bearer(request).or(() -> SessionCookie.read(request));
    }

    /** Logs out every device this person is logged in on. */
    public void logoutEverywhere(Guest guest) {
        jdbc.sql("DELETE FROM sessions WHERE guest_id = :g").param("g", guest.id()).update();
    }

    /** Expired sessions and login codes, removed by the nightly clean-up. */
    public int purgeExpired() {
        int n = jdbc.sql("DELETE FROM sessions WHERE expires_at < now()").update();
        n += jdbc.sql("DELETE FROM otp_codes WHERE expires_at < now() - interval '1 day'").update();
        return n;
    }

    private boolean managesSomething(String phone) {
        return staff.isStaff(phone) || jdbc.sql("SELECT EXISTS (SELECT 1 FROM properties WHERE host_phone = :p)")
                .param("p", phone).query(Boolean.class).single();
    }

    public Guest require(HttpServletRequest request) {
        return current(request).orElseThrow(
                () -> new ApiException(HttpStatus.UNAUTHORIZED, "Please log in with your mobile number"));
    }

    static Optional<String> bearer(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            return Optional.empty();
        }
        String token = header.substring(7).trim();
        return token.isEmpty() ? Optional.empty() : Optional.of(token);
    }

    private static String phone(String raw) {
        return Phones.normalizeIndianMobile(raw)
                .orElseThrow(() -> ApiException.badRequest("Enter a valid 10-digit Indian mobile number"));
    }
}
