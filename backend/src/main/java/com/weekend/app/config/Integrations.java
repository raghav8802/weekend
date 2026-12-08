package com.weekend.app.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Outside services and business details. Every service is off until its keys are set, so the site still
 * runs locally and on staging without them. Secrets come only from environment variables.
 */
@ConfigurationProperties("integrations")
public record Integrations(Site site, Turnstile turnstile, Msg91 msg91, Razorpay razorpay, Cloudinary cloudinary,
                           Analytics analytics, Sentry sentry) {

    /** Public details shown on legal pages and in messages. */
    public record Site(String url, String companyName, String companyAddress, String supportPhone,
                       String supportEmail, String grievanceOfficer, String teamAlertPhones, String gstin) {
    }

    /** Cloudflare Turnstile bot check, asked for after repeated login-code requests. */
    public record Turnstile(String siteKey, String secret) {
        public boolean enabled() {
            return notBlank(siteKey) && notBlank(secret);
        }
    }

    /**
     * MSG91: login codes by SMS, booking messages by WhatsApp with SMS as backup.
     * Template ids are created and approved in the MSG91 panel (SMS templates also need DLT approval).
     */
    public record Msg91(String authKey, String otpTemplateId, String smsSender, String whatsappNumber,
                        String whatsappNamespace, String baseUrl) {
        public boolean enabled() {
            return notBlank(authKey);
        }
    }

    /** Razorpay: keyId is public (used by the checkout), keySecret and webhookSecret never leave the server. */
    public record Razorpay(String keyId, String keySecret, String webhookSecret, String baseUrl) {
        public boolean enabled() {
            return notBlank(keyId) && notBlank(keySecret);
        }
    }

    /** Cloudinary: photo uploads go straight from the browser with a signature made here. */
    public record Cloudinary(String cloudName, String apiKey, String apiSecret, String folder) {
        public boolean enabled() {
            return notBlank(cloudName) && notBlank(apiKey) && notBlank(apiSecret);
        }
    }

    /** Google Analytics 4 measurement id (G-XXXX), sent to the browser. */
    public record Analytics(String gaMeasurementId) {
    }

    /** Sentry DSN for the browser and the server. */
    public record Sentry(String dsn, String environment) {
    }

    static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
