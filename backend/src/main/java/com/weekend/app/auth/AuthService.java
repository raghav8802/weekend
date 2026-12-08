package com.weekend.app.auth;

import com.weekend.app.common.ApiException;
import com.weekend.app.common.Phones;
import com.weekend.app.common.Tokens;
import com.weekend.app.config.AppProperties;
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

    private final JdbcClient jdbc;
    private final GuestRepository guests;
    private final AppProperties props;

    public AuthService(JdbcClient jdbc, GuestRepository guests, AppProperties props) {
        this.jdbc = jdbc;
        this.guests = guests;
        this.props = props;
    }

    public record CodeSent(String phone, String demoCode) {
    }

    public record Session(String token, Guest guest) {
    }

    @Transactional
    public CodeSent sendCode(String rawPhone) {
        String phone = phone(rawPhone);
        Optional<OffsetDateTime> last = jdbc.sql("SELECT created_at FROM otp_codes WHERE phone = :phone")
                .param("phone", phone).query(OffsetDateTime.class).optional();
        if (last.isPresent() && last.get().isAfter(OffsetDateTime.now().minus(RESEND_WAIT))) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Please wait 30 seconds before asking for a new code");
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
        if (props.demo().otpOnScreen()) {
            return new CodeSent(phone, code);
        }
        // An SMS provider (MSG91, Twilio...) plugs in here.
        log.warn("No SMS provider configured: login code for {} was not sent", phone.substring(0, 6) + "******");
        return new CodeSent(phone, null);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public Session verify(String rawPhone, String code) {
        String phone = phone(rawPhone);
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
        String token = Tokens.hostToken();
        jdbc.sql("INSERT INTO sessions (token_hash, guest_id, expires_at) VALUES (:hash, :guest, :expires)")
                .param("hash", Tokens.sha256(token))
                .param("guest", guest.id())
                .param("expires", OffsetDateTime.now().plus(SESSION_LIFETIME))
                .update();
        return new Session(token, guest);
    }

    public void logout(HttpServletRequest request) {
        bearer(request).ifPresent(t -> jdbc.sql("DELETE FROM sessions WHERE token_hash = :hash")
                .param("hash", Tokens.sha256(t)).update());
    }

    /** The logged-in guest, if the request carries a valid session token. */
    public Optional<Guest> current(HttpServletRequest request) {
        return bearer(request).flatMap(token -> jdbc.sql("""
                        SELECT guest_id FROM sessions WHERE token_hash = :hash AND expires_at > now()
                        """)
                .param("hash", Tokens.sha256(token))
                .query(java.util.UUID.class).optional())
                .flatMap(guests::findById);
    }

    public Guest require(HttpServletRequest request) {
        return current(request).orElseThrow(
                () -> new ApiException(HttpStatus.UNAUTHORIZED, "Please log in with your mobile number"));
    }

    private static Optional<String> bearer(HttpServletRequest request) {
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
