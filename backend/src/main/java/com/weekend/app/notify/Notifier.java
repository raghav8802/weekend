package com.weekend.app.notify;

import com.weekend.app.config.Integrations;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Queues messages. Call it inside the transaction that makes the change, so a message is sent only if the
 * change is saved, and is never lost if sending fails (the outbox job retries).
 */
@Service
public class Notifier {

    private final JdbcClient jdbc;
    private final Integrations integrations;

    public Notifier(JdbcClient jdbc, Integrations integrations) {
        this.jdbc = jdbc;
        this.integrations = integrations;
    }

    /**
     * Queues one message. dedupeKey makes repeats harmless: the same key is only ever queued once.
     * demo = true for sample listings: recorded but never sent.
     */
    public void send(Message message, String phone, String dedupeKey, boolean demo, String... vars) {
        if (phone == null || phone.isBlank()) {
            return;
        }
        jdbc.sql("""
                INSERT INTO notifications (id, message, phone, vars, status, dedupe_key)
                VALUES (:id, :message, :phone, CAST(:vars AS text[]), :status, :key)
                ON CONFLICT (dedupe_key) DO NOTHING
                """)
                .param("id", UUID.randomUUID())
                .param("message", message.name())
                .param("phone", phone)
                .param("vars", Arrays.stream(vars).map(v -> v == null ? "" : clip(v)).toArray(String[]::new))
                .param("status", demo ? "SKIPPED" : "PENDING")
                .param("key", clip(dedupeKey, 120))
                .update();
    }

    /** Alerts every team number in TEAM_ALERT_PHONES. */
    public void team(Message message, String dedupeKey, String... vars) {
        for (String phone : teamPhones()) {
            send(message, phone, dedupeKey + ":" + phone, false, vars);
        }
    }

    public String link(String path) {
        String base = integrations.site().url();
        return (base == null ? "" : base.replaceAll("/+$", "")) + path;
    }

    private List<String> teamPhones() {
        String raw = integrations.site().teamAlertPhones();
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        return Arrays.stream(raw.split(","))
                .map(s -> com.weekend.app.common.Phones.normalizeIndianMobile(s.trim()).orElse(null))
                .filter(java.util.Objects::nonNull)
                .distinct().toList();
    }

    private static String clip(String v) {
        return clip(v, 300);
    }

    private static String clip(String v, int max) {
        return v.length() > max ? v.substring(0, max) : v;
    }
}
