package com.weekend.app.jobs;

import com.weekend.app.payment.PaymentRepository;
import com.weekend.app.payment.PaymentService;
import java.time.Duration;
import java.time.OffsetDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Payments still unpaid 30 minutes after they started are marked failed, and the guest is told.
 * Money that arrives later anyway is refunded in full automatically.
 */
@Component
public class PaymentExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentExpiryJob.class);
    public static final Duration UNPAID_TIMEOUT = Duration.ofMinutes(30);

    private final PaymentRepository payments;
    private final PaymentService service;
    private final Environment env;

    public PaymentExpiryJob(PaymentRepository payments, PaymentService service, Environment env) {
        this.payments = payments;
        this.service = service;
        this.env = env;
    }

    @Scheduled(fixedDelayString = "${app.jobs.expiry-delay-ms:300000}", initialDelay = 60000)
    public void run() {
        if (env.getProperty("app.jobs.enabled", Boolean.class, true)) {
            expireUnpaid(OffsetDateTime.now().minus(UNPAID_TIMEOUT));
        }
    }

    public int expireUnpaid(OffsetDateTime startedBefore) {
        int n = 0;
        for (var p : payments.unpaidBefore(startedBefore, 200)) {
            try {
                service.expire(p.reference());
                n++;
            } catch (RuntimeException e) {
                log.error("Could not expire payment {}", p.reference(), e);
            }
        }
        if (n > 0) {
            log.info("Expired {} unpaid payments", n);
        }
        return n;
    }
}
