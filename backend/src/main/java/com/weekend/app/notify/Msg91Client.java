package com.weekend.app.notify;

import com.weekend.app.config.Integrations;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Talks to MSG91. Login codes use the OTP API; booking messages use WhatsApp templates, with SMS flows
 * as the backup. Template names and ids are set up in the MSG91 panel.
 */
@Component
public class Msg91Client {

    private final Integrations.Msg91 config;
    private final RestClient http;

    public Msg91Client(Integrations integrations) {
        this.config = integrations.msg91();
        this.http = RestClient.builder()
                .baseUrl(config.baseUrl() == null || config.baseUrl().isBlank() ? "https://control.msg91.com"
                        : config.baseUrl())
                .defaultHeader("authkey", config.authKey() == null ? "" : config.authKey())
                .build();
    }

    public boolean enabled() {
        return config.enabled();
    }

    /** Sends our own 6-digit code through MSG91's OTP template (DLT-approved). phone is 91XXXXXXXXXX. */
    public void sendOtp(String phone, String code) {
        http.post()
                .uri(u -> u.path("/api/v5/otp")
                        .queryParam("template_id", config.otpTemplateId())
                        .queryParam("mobile", phone)
                        .queryParam("otp", code)
                        .build())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of())
                .retrieve().toBodilessEntity();
    }

    /** An SMS from an approved flow template; vars fill ##var1##, ##var2##... */
    public void sendSms(String flowId, String phone, List<String> vars) {
        Map<String, Object> recipient = new LinkedHashMap<>();
        recipient.put("mobiles", phone);
        for (int i = 0; i < vars.size(); i++) {
            recipient.put("var" + (i + 1), vars.get(i));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("template_id", flowId);
        body.put("short_url", "0");
        body.put("recipients", List.of(recipient));
        http.post().uri("/api/v5/flow").contentType(MediaType.APPLICATION_JSON).body(body)
                .retrieve().toBodilessEntity();
    }

    /** A WhatsApp template message; vars fill {{1}}, {{2}}... in the template body. */
    public void sendWhatsapp(String template, String phone, List<String> vars) {
        Map<String, Object> components = new LinkedHashMap<>();
        for (int i = 0; i < vars.size(); i++) {
            components.put("body_" + (i + 1), Map.of("type", "text", "value", vars.get(i)));
        }
        Map<String, Object> templateBody = new LinkedHashMap<>();
        templateBody.put("name", template);
        templateBody.put("language", Map.of("code", "en", "policy", "deterministic"));
        if (config.whatsappNamespace() != null && !config.whatsappNamespace().isBlank()) {
            templateBody.put("namespace", config.whatsappNamespace());
        }
        templateBody.put("to_and_components", List.of(Map.of("to", List.of(phone), "components", components)));
        Map<String, Object> body = Map.of(
                "integrated_number", config.whatsappNumber(),
                "content_type", "template",
                "payload", Map.of("messaging_product", "whatsapp", "type", "template", "template", templateBody));
        http.post().uri("/api/v5/whatsapp/whatsapp-outbound-message/bulk/")
                .contentType(MediaType.APPLICATION_JSON).body(body)
                .retrieve().toBodilessEntity();
    }
}
