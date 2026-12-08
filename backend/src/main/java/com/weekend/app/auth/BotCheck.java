package com.weekend.app.auth;

import com.weekend.app.config.Integrations;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

/** Cloudflare Turnstile: an invisible check that a real browser, not a script, is asking for codes. */
@Component
public class BotCheck {

    private static final Logger log = LoggerFactory.getLogger(BotCheck.class);

    private final Integrations.Turnstile config;
    private final RestClient http = RestClient.create("https://challenges.cloudflare.com");

    public BotCheck(Integrations integrations) {
        this.config = integrations.turnstile();
    }

    public boolean enabled() {
        return config != null && config.enabled();
    }

    public String siteKey() {
        return enabled() ? config.siteKey() : null;
    }

    public boolean passes(String token, String ip) {
        if (!enabled()) {
            return true;
        }
        if (token == null || token.isBlank()) {
            return false;
        }
        try {
            var form = new LinkedMultiValueMap<String, String>();
            form.add("secret", config.secret());
            form.add("response", token);
            form.add("remoteip", ip);
            JsonNode res = http.post().uri("/turnstile/v0/siteverify")
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                    .retrieve().body(JsonNode.class);
            return res != null && res.path("success").asBoolean(false);
        } catch (RuntimeException e) {
            // If Cloudflare is down, let people log in; the hourly limits still apply.
            log.warn("Turnstile check failed: {}", e.getMessage());
            return true;
        }
    }
}
