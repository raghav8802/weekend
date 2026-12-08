package com.weekend.app.lead;

import com.weekend.app.config.AppProperties;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Counts requests per key (an IP address, a phone number) in fixed time windows, stored in the database
 * so the limits hold across restarts and across several servers.
 */
@Component
public class LeadRateLimiter {

    private static final Duration HOUR = Duration.ofHours(1);

    private final JdbcClient jdbc;
    private final int leadsPerHour;

    public LeadRateLimiter(JdbcClient jdbc, AppProperties props) {
        this.jdbc = jdbc;
        this.leadsPerHour = props.leads().maxPerHourPerIp();
    }

    /** Enquiries: the configured number per IP address per hour. */
    public boolean tryAcquire(String key) {
        return tryAcquire(key, leadsPerHour, HOUR);
    }

    /** Records a hit and returns false when the key is over max hits in the current window. */
    public boolean tryAcquire(String key, int max, Duration window) {
        return hit(key, window) <= max;
    }

    /** Records a hit and returns how many there have been in the current window. */
    public int hit(String key, Duration window) {
        return jdbc.sql("""
                INSERT INTO rate_hits (key, window_start, hits) VALUES (:key, :start, 1)
                ON CONFLICT (key, window_start) DO UPDATE SET hits = rate_hits.hits + 1
                RETURNING hits
                """)
                .param("key", key.length() > 120 ? key.substring(0, 120) : key)
                .param("start", windowStart(window))
                .query(Integer.class).single();
    }

    /** Hits so far in the current window, without adding one. */
    public int count(String key, Duration window) {
        return jdbc.sql("SELECT coalesce(max(hits), 0) FROM rate_hits WHERE key = :key AND window_start = :start")
                .param("key", key).param("start", windowStart(window))
                .query(Integer.class).single();
    }

    /** Removes windows older than two days. Run by the housekeeping job. */
    public int purgeOld() {
        return jdbc.sql("DELETE FROM rate_hits WHERE window_start < now() - INTERVAL '2 days'").update();
    }

    public void reset() {
        jdbc.sql("DELETE FROM rate_hits").update();
    }

    private static OffsetDateTime windowStart(Duration window) {
        long size = window.toSeconds();
        long now = Instant.now().getEpochSecond();
        return OffsetDateTime.ofInstant(Instant.ofEpochSecond(now - now % size), ZoneOffset.UTC);
    }
}
