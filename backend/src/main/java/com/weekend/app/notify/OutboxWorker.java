package com.weekend.app.notify;

import com.weekend.app.common.Phones;
import java.sql.Array;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Arrays;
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
 * Sends queued messages: WhatsApp first, SMS as the backup, with growing waits between retries.
 * Several servers can run it at once: each claims different rows (SKIP LOCKED).
 */
@Component
public class OutboxWorker {

    private static final Logger log = LoggerFactory.getLogger(OutboxWorker.class);
    private static final List<Duration> BACKOFF = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5),
            Duration.ofMinutes(30), Duration.ofHours(2), Duration.ofHours(6));
    private static final int BATCH = 50;

    record Row(UUID id, Message message, String phone, List<String> vars, int attempts) {
    }

    private final JdbcClient jdbc;
    private final Msg91Client msg91;
    private final Environment env;
    private final TransactionTemplate tx;

    public OutboxWorker(JdbcClient jdbc, Msg91Client msg91, Environment env, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.msg91 = msg91;
        this.env = env;
        this.tx = tx;
    }

    @Scheduled(fixedDelayString = "${app.jobs.outbox-delay-ms:15000}", initialDelay = 10000)
    public void run() {
        if (!env.getProperty("app.jobs.enabled", Boolean.class, true)) {
            return;
        }
        sendDue();
    }

    /** Sends what is due now. Returns how many rows were handled. */
    public int sendDue() {
        Integer handled = tx.execute(status -> {
            List<Row> rows = jdbc.sql("""
                    SELECT id, message, phone, vars, attempts FROM notifications
                    WHERE status = 'PENDING' AND next_attempt_at <= now()
                    ORDER BY next_attempt_at LIMIT :batch FOR UPDATE SKIP LOCKED
                    """)
                    .param("batch", BATCH)
                    .query((rs, n) -> new Row(rs.getObject("id", UUID.class), Message.valueOf(rs.getString("message")),
                            rs.getString("phone"), strings(rs.getArray("vars")), rs.getInt("attempts")))
                    .list();
            rows.forEach(this::deliver);
            return rows.size();
        });
        return handled == null ? 0 : handled;
    }

    private void deliver(Row r) {
        if (!msg91.enabled()) {
            mark(r.id(), "SKIPPED", null, "No message provider configured");
            return;
        }
        String whatsappError;
        try {
            msg91.sendWhatsapp(r.message().template(), r.phone(), r.vars());
            mark(r.id(), "SENT", "WHATSAPP", null);
            return;
        } catch (RuntimeException e) {
            whatsappError = e.getMessage();
        }
        String flow = env.getProperty("MSG91_FLOW_" + r.message().name());
        if (flow != null && !flow.isBlank()) {
            try {
                msg91.sendSms(flow, r.phone(), r.vars());
                mark(r.id(), "SENT", "SMS", null);
                return;
            } catch (RuntimeException e) {
                whatsappError = whatsappError + " / SMS: " + e.getMessage();
            }
        }
        int attempts = r.attempts() + 1;
        if (attempts > BACKOFF.size()) {
            log.error("Gave up sending {} to {}: {}", r.message(), Phones.mask(r.phone()), whatsappError);
            jdbc.sql("UPDATE notifications SET status = 'FAILED', attempts = :a, last_error = :e WHERE id = :id")
                    .param("a", attempts).param("e", clip(whatsappError)).param("id", r.id()).update();
        } else {
            log.warn("Could not send {} to {} (try {}): {}", r.message(), Phones.mask(r.phone()), attempts,
                    whatsappError);
            jdbc.sql("""
                    UPDATE notifications SET attempts = :a, last_error = :e, next_attempt_at = :next WHERE id = :id
                    """)
                    .param("a", attempts).param("e", clip(whatsappError))
                    .param("next", OffsetDateTime.now().plus(BACKOFF.get(attempts - 1)))
                    .param("id", r.id()).update();
        }
    }

    private void mark(UUID id, String status, String channel, String note) {
        jdbc.sql("""
                UPDATE notifications SET status = :s, channel = :c, last_error = :n,
                    sent_at = CASE WHEN :s = 'SENT' THEN now() ELSE sent_at END
                WHERE id = :id
                """)
                .param("s", status).param("c", channel).param("n", note).param("id", id).update();
    }

    private static String clip(String s) {
        return s == null ? null : s.length() > 500 ? s.substring(0, 500) : s;
    }

    private static List<String> strings(Array a) throws java.sql.SQLException {
        return a == null ? List.of() : Arrays.asList((String[]) a.getArray());
    }
}
