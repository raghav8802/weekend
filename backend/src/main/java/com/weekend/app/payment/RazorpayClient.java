package com.weekend.app.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.weekend.app.config.Integrations;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Razorpay orders, refunds and signature checks. Amounts sent to Razorpay are in paise. */
@Component
public class RazorpayClient {

    private final Integrations.Razorpay config;
    private final RestClient http;

    public RazorpayClient(Integrations integrations) {
        this.config = integrations.razorpay();
        String auth = (config.keyId() == null ? "" : config.keyId()) + ":"
                + (config.keySecret() == null ? "" : config.keySecret());
        this.http = RestClient.builder()
                .baseUrl(config.baseUrl() == null || config.baseUrl().isBlank() ? "https://api.razorpay.com"
                        : config.baseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION,
                        "Basic " + Base64.getEncoder().encodeToString(auth.getBytes(StandardCharsets.UTF_8)))
                .build();
    }

    public boolean enabled() {
        return config.enabled();
    }

    public String keyId() {
        return config.keyId();
    }

    /** Creates an order that captures automatically once paid. Returns the order id. */
    public String createOrder(int rupees, String receipt, Map<String, String> notes) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", rupees * 100L);
        body.put("currency", "INR");
        body.put("receipt", receipt);
        body.put("notes", notes);
        JsonNode res = http.post().uri("/v1/orders").contentType(MediaType.APPLICATION_JSON).body(body)
                .retrieve().body(JsonNode.class);
        return res.get("id").asText();
    }

    public record RefundResult(String id, String status) {
    }

    public RefundResult refund(String paymentId, int rupees, String receipt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", rupees * 100L);
        body.put("speed", "normal");
        body.put("receipt", receipt);
        JsonNode res = http.post().uri("/v1/payments/{id}/refund", paymentId)
                .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
        return new RefundResult(res.get("id").asText(), res.path("status").asText("pending"));
    }

    /** The checkout's success callback: signature = HMAC-SHA256(order_id|payment_id, key secret). */
    public boolean checkoutSignatureValid(String orderId, String paymentId, String signature) {
        return matches(hmac(config.keySecret(), orderId + "|" + paymentId), signature);
    }

    /** Webhooks: X-Razorpay-Signature = HMAC-SHA256(raw body, webhook secret). */
    public boolean webhookSignatureValid(String body, String signature) {
        String secret = config.webhookSecret();
        return secret != null && !secret.isBlank() && matches(hmac(secret, body), signature);
    }

    static String hmac(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean matches(String expected, String given) {
        return given != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                given.trim().toLowerCase().getBytes(StandardCharsets.UTF_8));
    }
}
