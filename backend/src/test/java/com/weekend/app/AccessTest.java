package com.weekend.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.weekend.app.auth.SessionCookie;
import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

/** Team roles, the audit log, host access by login, cookie sessions and the request guard. */
@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:postgresql://localhost:5432/weekend_test}",
        "app.owner-phones=9800000001",
        "app.demo.otp-on-screen=true",
        "app.demo.payments=true",
        "app.jobs.enabled=false"
})
class AccessTest extends IntegrationTestBase {

    @Test
    void ownerAddsTeamAndRolesLimitWhatTheyCanDo() throws Exception {
        mvc.perform(admin(get("/api/admin/me"))).andExpect(jsonPath("$.role").value("OWNER"));
        mvc.perform(admin(post("/api/admin/staff")).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("phone", "98000 00002", "name", "Sunita",
                                "role", "SUPPORT"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.phone").value("919800000002"));
        String support = sessionFor("919800000002");

        mvc.perform(get("/api/admin/properties").header("Authorization", "Bearer " + support))
                .andExpect(status().isOk());
        mvc.perform(post("/api/admin/properties").header("Authorization", "Bearer " + support)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(form("X", "Chhattarpur", 10))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/staff").header("Authorization", "Bearer " + support))
                .andExpect(status().isForbidden());

        // Team numbers never get their login code on screen, even on a test site.
        mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9800000002\"}"))
                .andExpect(jsonPath("$.demoCode").doesNotExist());

        // Owners can't lock themselves out, and a removed member loses access at once.
        mvc.perform(admin(post("/api/admin/staff")).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("phone", "9800000001", "name", "Me",
                                "role", "MANAGER"))))
                .andExpect(status().isBadRequest());
        mvc.perform(admin(post("/api/admin/staff")).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("phone", "9800000002", "name", "Sunita",
                                "role", "SUPPORT", "active", false))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/properties").header("Authorization", "Bearer " + support))
                .andExpect(status().isUnauthorized());

        JsonNode audit = json.readTree(mvc.perform(admin(get("/api/admin/audit")))
                .andReturn().getResponse().getContentAsString());
        assertThat(audit.findValuesAsText("action")).contains("POST /api/admin/staff");
        assertThat(audit.get(0).get("staffPhone").asText()).isEqualTo(OWNER_PHONE);
    }

    @Test
    void onlyTheHostAndManagersOpenAHostPage() throws Exception {
        JsonNode p = createProperty("Green Valley", "Chhattarpur", 40);
        String path = "/api/host/" + p.get("id").asText();
        mvc.perform(get(path)).andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization", "Bearer " + guestToken())).andExpect(status().isNotFound());
        mvc.perform(admin(get(path))).andExpect(status().isOk());

        // The host sees the farmhouse in their account once logged in with its number.
        mvc.perform(get("/api/me/hosting").header("Authorization", "Bearer " + hostSession()))
                .andExpect(jsonPath("$[0].id").value(p.get("id").asText()));
        // Host numbers never get their code on screen either.
        mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9812345678\"}"))
                .andExpect(jsonPath("$.demoCode").doesNotExist());
    }

    @Test
    void cookieSessionsNeedTheRequestHeaderAndCanBeEndedEverywhere() throws Exception {
        String token = login("9876500011");
        Cookie cookie = new Cookie(SessionCookie.NAME, token);
        String other = login("9876500011");

        mvc.perform(get("/api/me").cookie(cookie)).andExpect(status().isOk());
        // A change sent with only the cookie (as a form on another website would) is refused.
        mvc.perform(post("/api/auth/logout-all").cookie(cookie)).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout-all").cookie(cookie).header("X-Requested-With", "weekend"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/me").cookie(cookie)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + other)).andExpect(status().isUnauthorized());
    }

    @Test
    void searchPagesSortsAndFilters() throws Exception {
        for (int i = 0; i < 26; i++) {
            goLive(createProperty("Farm " + (char) ('A' + i), i % 2 == 0 ? "Chhattarpur" : "Sohna Road", 20 + i * 5));
        }
        mvc.perform(get("/api/properties"))
                .andExpect(jsonPath("$.total").value(26))
                .andExpect(jsonPath("$.pageSize").value(24))
                .andExpect(jsonPath("$.items.length()").value(24));
        mvc.perform(get("/api/properties").param("page", "2")).andExpect(jsonPath("$.items.length()").value(2));
        mvc.perform(get("/api/properties").param("page", "9")).andExpect(jsonPath("$.total").value(26))
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get("/api/properties").param("filter", "EVENTS")).andExpect(jsonPath("$.total").value(10));
        mvc.perform(get("/api/properties").param("sort", "NOPE")).andExpect(status().isBadRequest());
    }

    @Test
    void teamListsSearchAndExport() throws Exception {
        login("9876500021");
        login("9876500022");
        mvc.perform(admin(get("/api/admin/guests")).param("q", "500021"))
                .andExpect(jsonPath("$.length()").value(1));
        String csv = mvc.perform(admin(get("/api/admin/guests.csv")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(csv).startsWith("Phone,Name,Joined").contains("919876500021").contains("919876500022");
        mvc.perform(admin(get("/api/admin/bookings.csv"))).andExpect(status().isOk());
        mvc.perform(admin(get("/api/admin/leads.csv"))).andExpect(status().isOk());
    }

    @Autowired
    com.weekend.app.jobs.CleanupJob cleanup;

    @Test
    void nightlyCleanupRemovesExpiredSessions() throws Exception {
        String token = sessionFor("919876500031");
        jdbc.sql("UPDATE sessions SET expires_at = now() - interval '1 day'").update();
        assertThat(cleanup.run()).isGreaterThanOrEqualTo(1);
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    @Test
    void pagesCarrySecurityHeaders() throws Exception {
        mvc.perform(get("/api/config"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Content-Security-Policy", org.hamcrest.Matchers.containsString("checkout.razorpay.com")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("X-Frame-Options", "DENY"));
    }

    @Test
    void linkPreviewsSitemapAndRobots() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Sohna Road", 40));
        String slug = p.get("slug").asText();
        String html = mvc.perform(get("/farmhouse/" + slug)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains("<title>Green Valley, Sohna Road · Weekend</title>")
                .contains("property=\"og:title\" content=\"Green Valley, Sohna Road · Weekend\"")
                .contains("https://example.com/1.jpg")
                .contains("\"@type\":\"LodgingBusiness\"")
                .doesNotContain("noindex");
        mvc.perform(get("/farmhouse/no-such-place")).andExpect(status().isNotFound());
        assertThat(mvc.perform(get("/account")).andReturn().getResponse().getContentAsString()).contains("noindex");
        mvc.perform(get("/farmhouses-in/sohna-road")).andExpect(status().isOk());
        mvc.perform(get("/farmhouses-in/atlantis")).andExpect(status().isNotFound());
        assertThat(mvc.perform(get("/sitemap.xml")).andReturn().getResponse().getContentAsString())
                .contains("/farmhouse/" + slug).contains("/farmhouses-in/sohna-road");
        assertThat(mvc.perform(get("/robots.txt")).andReturn().getResponse().getContentAsString())
                .contains("Disallow: /admin").contains("Sitemap: ");
    }
}
