package com.weekend.app.jobs;

import com.weekend.app.auth.AuthService;
import com.weekend.app.lead.LeadRateLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Nightly clean-up so tables don't grow forever: old rate-limit counters, expired sessions and login codes,
 * and messages sent more than 180 days ago. The activity log, payments and invoices are kept.
 * Safe on several servers: every statement only deletes rows that are already past their date.
 */
@Component
public class CleanupJob {

    private static final Logger log = LoggerFactory.getLogger(CleanupJob.class);

    private final LeadRateLimiter limiter;
    private final AuthService auth;
    private final JdbcClient jdbc;
    private final Environment env;

    public CleanupJob(LeadRateLimiter limiter, AuthService auth, JdbcClient jdbc, Environment env) {
        this.limiter = limiter;
        this.auth = auth;
        this.jdbc = jdbc;
        this.env = env;
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Kolkata")
    public void nightly() {
        if (env.getProperty("app.jobs.enabled", Boolean.class, true)) {
            run();
        }
    }

    public int run() {
        int rates = limiter.purgeOld();
        int sessions = auth.purgeExpired();
        int messages = jdbc.sql("DELETE FROM notifications WHERE status = 'SENT' AND created_at < now() - interval '180 days'")
                .update();
        log.info("Clean-up: {} rate counters, {} sessions and codes, {} old messages", rates, sessions, messages);
        return rates + sessions + messages;
    }
}
