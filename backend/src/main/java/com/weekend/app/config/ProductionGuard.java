package com.weekend.app.config;

import jakarta.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * With APP_ENV=production the app refuses to start if a test switch is on or the team can't log in, so a wrong
 * setting can never open login codes or free checkouts on the live site. Missing outside services are logged
 * loudly at start-up.
 */
@Component
public class ProductionGuard {

    private static final Logger log = LoggerFactory.getLogger(ProductionGuard.class);

    private final AppProperties props;
    private final Integrations integrations;
    private final String env;

    public ProductionGuard(AppProperties props, Integrations integrations, @Value("${app.env:local}") String env) {
        this.props = props;
        this.integrations = integrations;
        this.env = env;
    }

    public boolean production() {
        return "production".equalsIgnoreCase(env);
    }

    @PostConstruct
    public void check() {
        if (!production()) {
            log.info("Running as '{}' (not production)", env);
            return;
        }
        List<String> problems = problems();
        if (!problems.isEmpty()) {
            throw new IllegalStateException("Refusing to start in production: " + String.join("; ", problems));
        }
        List<String> missing = new ArrayList<>();
        if (!integrations.msg91().enabled()) {
            missing.add("MSG91 (login codes and booking messages)");
        }
        if (!integrations.razorpay().enabled()) {
            missing.add("Razorpay (payments)");
        }
        if (!integrations.cloudinary().enabled()) {
            missing.add("Cloudinary (photo uploads)");
        }
        if (!missing.isEmpty()) {
            log.error("Production is missing: {}. Those features are switched off until the keys are set.",
                    String.join(", ", missing));
        }
    }

    public List<String> problems() {
        List<String> p = new ArrayList<>();
        if (props.demo().otpOnScreen()) {
            p.add("DEMO_OTP must be false (login codes would show on screen)");
        }
        if (props.demo().payments()) {
            p.add("DEMO_PAYMENTS must be false (bookings could be 'paid' without money)");
        }
        if (props.ownerPhones() == null || props.ownerPhones().isBlank()) {
            p.add("OWNER_PHONES must list at least one owner mobile");
        }
        String url = integrations.site().url();
        if (url == null || !url.startsWith("https://")) {
            p.add("SITE_URL must be the https:// address of the site");
        }
        return p;
    }
}
