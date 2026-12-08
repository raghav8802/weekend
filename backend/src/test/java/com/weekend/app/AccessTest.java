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
}
