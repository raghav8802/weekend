package com.weekend.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.weekend.app.lead.LeadRateLimiter;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Shared setup and helpers for the integration tests. Each subclass sets its own properties. */
abstract class IntegrationTestBase {

    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper json;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    com.weekend.app.jobs.DailyJobs dailyJobs;
    @Autowired
    com.weekend.app.notify.OutboxWorker outbox;
    @Autowired
    LeadRateLimiter rateLimiter;

    protected final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @BeforeEach
    void clean() {
        jdbc.sql("""
                TRUNCATE availability_blocks, leads, properties, guests, sessions, otp_codes, payments, bookings,
                    booking_addons, addons, host_applications, special_prices,
                    notifications, refunds, reviews, invoices, invoice_counters CASCADE
                """).update();
        rateLimiter.reset();
    }

    protected String defaultGuest;

    protected java.util.List<String> queued(String message) {
        return jdbc.sql("SELECT phone FROM notifications WHERE message = :m ORDER BY created_at")
                .param("m", message).query(String.class).list();
    }

    protected org.springframework.test.web.servlet.ResultActions quote(String slug, Map<String, Object> stay)
            throws Exception {
        return mvc.perform(post("/api/properties/" + slug + "/quote").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(stay)))
                .andExpect(status().isOk());
    }

    protected Map<String, Object> leadBody(LocalDate date) {
        return Map.of("guestName", "Priya", "eventDate", date.toString(), "guests", 10, "slotType", "DAY_USE",
                "channel", "WHATSAPP");
    }

    protected org.springframework.test.web.servlet.ResultActions contact(String token, String slug) throws Exception {
        return mvc.perform(post("/api/properties/" + slug + "/leads").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(leadBody(today.plusDays(3)))));
    }

    protected org.springframework.test.web.servlet.ResultActions demoPay(String reference, boolean success)
            throws Exception {
        return mvc.perform(post("/api/payments/" + reference + "/demo-complete")
                .contentType(MediaType.APPLICATION_JSON).content("{\"success\":" + success + "}"));
    }

    protected JsonNode startBooking(String token, String slug, Map<String, Object> stay) throws Exception {
        return json.readTree(mvc.perform(post("/api/properties/" + slug + "/bookings")
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("guestName", "Priya", "stay", stay))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    /** One logged-in guest shared by a test, so contact limits add up across calls. */
    protected String guestToken() throws Exception {
        if (defaultGuest == null) {
            defaultGuest = login("9876500000");
        }
        return defaultGuest;
    }

    protected String login(String phone) throws Exception {
        String code = json.readTree(mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("demoCode").asText();
        return json.readTree(mvc.perform(post("/api/auth/verify").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("phone", phone, "code", code))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    protected MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder b) {
        return b.with(httpBasic("admin", "secret"));
    }

    protected Map<String, Object> form(String name, String area, int maxGuests) {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("name", name);
        m.put("area", area);
        m.put("address", "Farm 12, " + area + ", New Delhi");
        m.put("description", "Lawn, pool and 4 rooms.");
        m.put("houseRules", "Music off by 10 PM.");
        m.put("maxGuests", maxGuests);
        m.put("bedrooms", 4);
        m.put("hasPool", true);
        m.put("amenities", java.util.List.of("Pool", "Lawn", "Parking"));
        m.put("photoUrls", java.util.List.of("https://example.com/1.jpg"));
        m.put("dayUsePriceMin", 15000);
        m.put("dayUsePriceMax", 25000);
        m.put("nightPriceMin", 20000);
        m.put("hostName", "Ramesh Kumar");
        m.put("hostPhone", "+91 98123 45678");
        return m;
    }

    protected JsonNode createProperty(String name, String area, int maxGuests) throws Exception {
        String body = mvc.perform(admin(post("/api/admin/properties")).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(form(name, area, maxGuests))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    protected JsonNode goLive(JsonNode property) throws Exception {
        String body = mvc.perform(admin(post("/api/admin/properties/" + property.get("id").asText() + "/status"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"LIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verifiedAt").exists())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    protected org.springframework.test.web.servlet.ResultActions block(JsonNode p, LocalDate from, LocalDate to)
            throws Exception {
        return mvc.perform(post("/api/host/" + p.get("hostToken").asText() + "/blocks")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("fromDate", from.toString(), "toDate", to.toString()))));
    }

    protected JsonNode createLead(String slug, LocalDate date, String slot, Integer nights, int guests, String channel,
                                org.springframework.test.web.servlet.ResultMatcher expected) throws Exception {
        Map<String, Object> req = new java.util.LinkedHashMap<>();
        req.put("guestName", "Priya");
        req.put("eventDate", date.toString());
        if (nights != null) {
            req.put("nights", nights);
        }
        req.put("guests", guests);
        req.put("slotType", slot);
        req.put("channel", channel);
        String body = mvc.perform(post("/api/properties/" + slug + "/leads").contentType(MediaType.APPLICATION_JSON)
                        .header("Authorization", "Bearer " + guestToken())
                        .content(json.writeValueAsString(req)))
                .andExpect(expected)
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    protected String leadId(String token, JsonNode lead) throws Exception {
        JsonNode view = json.readTree(mvc.perform(get("/api/host/" + token)).andReturn().getResponse()
                .getContentAsString());
        for (JsonNode l : view.get("leads")) {
            if (l.get("reference").asText().equals(lead.get("reference").asText())) {
                return l.get("id").asText();
            }
        }
        throw new AssertionError("lead not found");
    }

    protected org.springframework.test.web.servlet.ResultActions outcome(String token, String leadId, String status)
            throws Exception {
        return mvc.perform(post("/api/host/" + token + "/leads/" + leadId + "/outcome")
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + status + "\"}"));
    }
}
