package com.weekend.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import com.weekend.app.jobs.PaymentExpiryJob;
import com.weekend.app.payment.RefundWorker;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Real-payment mode against a fake Razorpay server: orders, signatures, webhooks, refunds, expiry. */
@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:postgresql://localhost:5432/weekend_test}",
        "app.admin.username=admin",
        "app.admin.password=secret",
        "app.demo.seed=false",
        "app.demo.otp-on-screen=true",
        "app.demo.payments=false",
        "app.jobs.enabled=false",
        "integrations.razorpay.key-id=rzp_test_key",
        "integrations.razorpay.key-secret=test_secret",
        "integrations.razorpay.webhook-secret=hook_secret"
})
@AutoConfigureMockMvc
class RazorpayIntegrationTest extends IntegrationTestBase {

    static final List<String> calls = new CopyOnWriteArrayList<>();
    static final AtomicInteger orders = new AtomicInteger();
    static final HttpServer fake = startFake();

    @Autowired
    RefundWorker refundWorker;
    @Autowired
    PaymentExpiryJob expiry;

    static HttpServer startFake() {
        try {
            HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            s.createContext("/", ex -> {
                String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                calls.add(ex.getRequestMethod() + " " + ex.getRequestURI().getPath() + " " + body);
                String res = ex.getRequestURI().getPath().endsWith("/refund")
                        ? "{\"id\":\"rfnd_1\",\"status\":\"processed\"}"
                        : "{\"id\":\"order_" + orders.incrementAndGet() + "\",\"status\":\"created\"}";
                byte[] bytes = res.getBytes(StandardCharsets.UTF_8);
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, bytes.length);
                ex.getResponseBody().write(bytes);
                ex.close();
            });
            s.start();
            return s;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void razorpayUrl(DynamicPropertyRegistry r) {
        r.add("integrations.razorpay.base-url", () -> "http://127.0.0.1:" + fake.getAddress().getPort());
    }

    @AfterAll
    static void stop() {
        fake.stop(0);
    }

    @Test
    void realPaymentsNeedAValidSignatureAndRefundThroughRazorpay() throws Exception {
        calls.clear();
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String slug = p.get("slug").asText();
        String token = login("9876512345");
        Map<String, Object> stay = Map.of("slotType", "DAY_USE", "startDate", weekday().toString(),
                "guests", 10);
        JsonNode started = startBooking(token, slug, stay);
        String payRef = started.get("paymentReference").asText();
        String ref = started.get("reference").asText();

        // Test checkout is off in real mode.
        demoPay(payRef, true).andExpect(status().isForbidden());

        JsonNode order = json.readTree(mvc.perform(post("/api/payments/" + payRef + "/order"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        String orderId = order.get("orderId").asText();
        assertThat(order.get("keyId").asText()).isEqualTo("rzp_test_key");
        assertThat(order.get("amountPaise").asLong()).isEqualTo(1588500L);
        assertThat(calls.get(0)).startsWith("POST /v1/orders").contains("\"amount\":1588500");
        // Asking again reuses the same order.
        mvc.perform(post("/api/payments/" + payRef + "/order")).andExpect(jsonPath("$.orderId").value(orderId));

        // A forged success is refused and changes nothing.
        confirm(payRef, orderId, "pay_1", "deadbeef").andExpect(status().isBadRequest());
        mvc.perform(get("/api/bookings/" + ref).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));

        confirm(payRef, orderId, "pay_1", hmac("test_secret", orderId + "|pay_1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
        mvc.perform(get("/api/bookings/" + ref).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        // The webhook for the same payment is harmless; a webhook with a bad signature is refused.
        String event = "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_1\","
                + "\"order_id\":\"" + orderId + "\"}}}}";
        webhook(event, hmac("hook_secret", event)).andExpect(status().isOk());
        webhook(event, "bad").andExpect(status().isUnauthorized());

        // Cancelling queues a refund that the worker sends to Razorpay against the right payment.
        mvc.perform(post("/api/bookings/" + ref + "/cancel").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.refundAmount").value(15000));
        assertThat(refundWorker.sendDue()).isEqualTo(1);
        assertThat(calls).anyMatch(c -> c.startsWith("POST /v1/payments/pay_1/refund") && c.contains("1500000"));
        assertThat(jdbc.sql("SELECT status FROM refunds").query(String.class).single()).isEqualTo("PROCESSED");
    }

    @Test
    void webhookCreditsAPaymentWhenTheGuestClosedThePage() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String token = login("9876512346");
        JsonNode started = startBooking(token, p.get("slug").asText(), Map.of("slotType", "DAY_USE",
                "startDate", weekday().toString(), "guests", 10));
        String payRef = started.get("paymentReference").asText();
        String orderId = json.readTree(mvc.perform(post("/api/payments/" + payRef + "/order"))
                .andReturn().getResponse().getContentAsString()).get("orderId").asText();

        String event = "{\"event\":\"order.paid\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_9\","
                + "\"order_id\":\"" + orderId + "\"}}}}";
        webhook(event, hmac("hook_secret", event)).andExpect(status().isOk());
        mvc.perform(get("/api/payments/" + payRef)).andExpect(jsonPath("$.status").value("PAID"));
        assertThat(queued("BOOKING_CONFIRMED_GUEST")).containsExactly("919876512346");
    }

    @Test
    void unpaidPaymentsExpireAndLateMoneyIsRefunded() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String token = login("9876512347");
        JsonNode started = startBooking(token, p.get("slug").asText(), Map.of("slotType", "DAY_USE",
                "startDate", weekday().toString(), "guests", 10));
        String payRef = started.get("paymentReference").asText();
        String orderId = json.readTree(mvc.perform(post("/api/payments/" + payRef + "/order"))
                .andReturn().getResponse().getContentAsString()).get("orderId").asText();

        assertThat(expiry.expireUnpaid(OffsetDateTime.now().minusMinutes(30))).isZero();
        assertThat(expiry.expireUnpaid(OffsetDateTime.now().plusSeconds(1))).isEqualTo(1);
        mvc.perform(get("/api/payments/" + payRef)).andExpect(jsonPath("$.status").value("FAILED"));
        assertThat(queued("PAYMENT_FAILED_GUEST")).containsExactly("919876512347");

        // The UPI approval comes in after we gave up: the money goes straight back.
        String event = "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_late\","
                + "\"order_id\":\"" + orderId + "\"}}}}";
        webhook(event, hmac("hook_secret", event)).andExpect(status().isOk());
        mvc.perform(get("/api/payments/" + payRef)).andExpect(jsonPath("$.status").value("REFUNDED"));
        mvc.perform(get("/api/bookings/" + started.get("reference").asText())
                .header("Authorization", "Bearer " + token)).andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));
        assertThat(refundWorker.sendDue()).isEqualTo(1);
    }

    private org.springframework.test.web.servlet.ResultActions confirm(String payRef, String orderId,
                                                                       String paymentId, String signature)
            throws Exception {
        return mvc.perform(post("/api/payments/" + payRef + "/confirm").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("orderId", orderId, "paymentId", paymentId,
                        "signature", signature))));
    }

    private org.springframework.test.web.servlet.ResultActions webhook(String body, String signature)
            throws Exception {
        return mvc.perform(post("/api/payments/razorpay/webhook").contentType(MediaType.APPLICATION_JSON)
                .header("X-Razorpay-Signature", signature).content(body));
    }

    /** A Monday-to-Friday date about two weeks out, so the weekday price applies. */
    private java.time.LocalDate weekday() {
        java.time.LocalDate d = today.plusDays(12);
        while (com.weekend.app.property.Property.isWeekend(d, false)) {
            d = d.plusDays(1);
        }
        return d;
    }

    private static String hmac(String secret, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return java.util.HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }
}
