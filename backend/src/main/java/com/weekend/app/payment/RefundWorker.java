package com.weekend.app.payment;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sends queued refunds to Razorpay, retrying with growing waits. Test payments are marked done at once.
 * A refund that keeps failing is marked FAILED and shows on the team dashboard for a manual refund.
 */
@Component
public class RefundWorker {

    private static final Logger log = LoggerFactory.getLogger(RefundWorker.class);
    private static final List<Duration> BACKOFF = List.of(Duration.ofMinutes(2), Duration.ofMinutes(10),
            Duration.ofHours(1), Duration.ofHours(6));

    record Due(UUID id, int amount, String provider, String gatewayPaymentId, String reference, int attempts) {
    }

    private final JdbcClient jdbc;
    private final RazorpayClient razorpay;
    private final Environment env;
    private final TransactionTemplate tx;

    public RefundWorker(JdbcClient jdbc, RazorpayClient razorpay, Environment env, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.razorpay = razorpay;
        this.env = env;
        this.tx = tx;
    }

    @Scheduled(fixedDelayString = "${app.jobs.refund-delay-ms:30000}", initialDelay = 20000)
    public void run() {
        if (env.getProperty("app.jobs.enabled", Boolean.class, true)) {
            sendDue();
        }
    }

    public int sendDue() {
        int done = 0;
        while (true) {
            Due due = tx.execute(s -> jdbc.sql("""
                    SELECT r.id, r.amount, p.provider, p.gateway_payment_id, p.reference, r.attempts
                    FROM refunds r JOIN payments p ON p.id = r.payment_id
                    WHERE r.status = 'PENDING' AND r.next_attempt_at <= now()
                    ORDER BY r.created_at LIMIT 1 FOR UPDATE OF r SKIP LOCKED
                    """).query((rs, i) -> {
                        UUID id = rs.getObject("id", UUID.class);
                        return new Due(id, rs.getInt("amount"), rs.getString("provider"),
                                rs.getString("gateway_payment_id"), rs.getString("reference"), rs.getInt("attempts"));
                    }).optional().map(d -> {
                        // Claim it for a few minutes so another server doesn't send it too.
                        jdbc.sql("UPDATE refunds SET next_attempt_at = now() + interval '5 minutes' WHERE id = :id")
                                .param("id", d.id()).update();
                        return d;
                    }).orElse(null));
            if (due == null) {
                return done;
            }
            send(due);
            done++;
        }
    }

    private void send(Due due) {
        if (!"RAZORPAY".equals(due.provider())) {
            jdbc.sql("UPDATE refunds SET status = 'PROCESSED', processed_at = now() WHERE id = :id")
                    .param("id", due.id()).update();
            return;
        }
        try {
            if (due.gatewayPaymentId() == null) {
                throw new IllegalStateException("No Razorpay payment id recorded");
            }
            var result = razorpay.refund(due.gatewayPaymentId(), due.amount(), "R-" + due.id().toString().substring(0, 8));
            jdbc.sql("""
                    UPDATE refunds SET status = :status, gateway_refund_id = :rid, attempts = attempts + 1,
                        processed_at = CASE WHEN :status = 'PROCESSED' THEN now() END
                    WHERE id = :id
                    """)
                    .param("status", "processed".equals(result.status()) ? "PROCESSED" : "SENT")
                    .param("rid", result.id()).param("id", due.id()).update();
        } catch (Exception e) {
            int attempts = due.attempts() + 1;
            boolean giveUp = attempts > BACKOFF.size();
            log.error("Refund of Rs {} for payment {} failed (attempt {}): {}", due.amount(), due.reference(),
                    attempts, e.getMessage());
            jdbc.sql("""
                    UPDATE refunds SET attempts = :a, last_error = :err, status = :status, next_attempt_at = :next
                    WHERE id = :id
                    """)
                    .param("a", attempts).param("err", String.valueOf(e.getMessage()))
                    .param("status", giveUp ? "FAILED" : "PENDING")
                    .param("next", OffsetDateTime.now().plus(giveUp ? Duration.ZERO : BACKOFF.get(attempts - 1)))
                    .param("id", due.id()).update();
        }
    }

    /** Razorpay webhook: refund.processed / refund.failed. */
    public void gatewayUpdate(String refundId, boolean processed) {
        jdbc.sql("""
                UPDATE refunds SET status = :s, processed_at = CASE WHEN :s = 'PROCESSED' THEN now() END
                WHERE gateway_refund_id = :rid
                """).param("s", processed ? "PROCESSED" : "FAILED").param("rid", refundId).update();
    }
}
