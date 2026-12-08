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

/** Runs against a real Postgres (the overlap rule needs it). Point TEST_DB_URL at an empty database. */
@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:postgresql://localhost:5432/weekend_test}",
        "app.admin.username=admin",
        "app.admin.password=secret",
        "app.leads.max-per-hour-per-ip=5",
        "app.brand-name=Weekend",
        "app.demo.seed=false",
        "app.demo.otp-on-screen=true",
        "app.demo.payments=true",
        "app.pricing.free-contacts-per-month=3",
        "app.jobs.enabled=false",
        "integrations.site.team-alert-phones=9811100000"
})
@AutoConfigureMockMvc
class ApiIntegrationTest {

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

    private final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @BeforeEach
    void clean() {
        jdbc.sql("""
                TRUNCATE availability_blocks, leads, properties, guests, sessions, otp_codes, payments, bookings,
                    booking_addons, addons, host_applications, special_prices,
                    notifications CASCADE
                """).update();
        rateLimiter.reset();
    }

    @Test
    void adminEndpointsNeedLogin() throws Exception {
        mvc.perform(get("/api/admin/properties")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/properties").with(httpBasic("admin", "wrong"))).andExpect(status().isUnauthorized());
        mvc.perform(admin(get("/api/admin/properties"))).andExpect(status().isOk());
    }

    @Test
    void newListingIsHiddenUntilLive() throws Exception {
        JsonNode created = createProperty("Green Valley", "Chhattarpur", 40);
        String slug = created.get("slug").asText();
        assertThat(slug).isEqualTo("green-valley-chhattarpur");
        assertThat(created.get("status").asText()).isEqualTo("PENDING");
        assertThat(created.get("hostPhone").asText()).isEqualTo("919812345678");

        mvc.perform(get("/api/properties")).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/properties/" + slug)).andExpect(status().isNotFound());

        goLive(created);

        mvc.perform(get("/api/properties/" + slug))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.hostFirstName").value("Ramesh"))
                .andExpect(jsonPath("$.hostPhone").doesNotExist())
                .andExpect(jsonPath("$.hostToken").doesNotExist())
                .andExpect(jsonPath("$.address").doesNotExist());
        mvc.perform(get("/api/areas")).andExpect(jsonPath("$[0]").value("Chhattarpur"));
    }

    @Test
    void duplicateNamesGetUniqueSlugs() throws Exception {
        createProperty("Green Valley", "Chhattarpur", 40);
        JsonNode second = createProperty("Green Valley", "Chhattarpur", 40);
        assertThat(second.get("slug").asText()).isEqualTo("green-valley-chhattarpur-2");
    }

    @Test
    void listingValidationRejectsBadInput() throws Exception {
        Map<String, Object> form = form("No Price", "Sohna Road", 20);
        form.remove("dayUsePriceMin");
        form.remove("nightPriceMin");
        mvc.perform(admin(post("/api/admin/properties")).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(form)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.priceShown").exists());

        Map<String, Object> badPhone = form("Bad Phone", "Sohna Road", 20);
        badPhone.put("hostPhone", "12345");
        mvc.perform(admin(post("/api/admin/properties")).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(badPhone)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Host phone must be a valid Indian mobile number"));
    }

    @Test
    void searchFiltersByAreaGuestsAndDate() throws Exception {
        JsonNode big = goLive(createProperty("Big Lawn", "Chhattarpur", 100));
        JsonNode small = goLive(createProperty("Small Villa", "Chhattarpur", 15));
        goLive(createProperty("Sohna Retreat", "Sohna Road", 60));

        mvc.perform(get("/api/properties").param("area", "chhattarpur")).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/properties").param("area", "Chhattarpur").param("guests", "30"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].slug").value(big.get("slug").asText()));

        LocalDate nye = today.plusDays(20);
        block(big, nye, nye.plusDays(1)).andExpect(status().isCreated());

        mvc.perform(get("/api/properties").param("area", "Chhattarpur").param("date", nye.toString()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].slug").value(small.get("slug").asText()));
        // A 3-night stay starting the day before still overlaps the block.
        mvc.perform(get("/api/properties").param("area", "Chhattarpur")
                        .param("date", nye.minusDays(1).toString()).param("nights", "3"))
                .andExpect(jsonPath("$.length()").value(1));
        // The day after the block ends is free again.
        mvc.perform(get("/api/properties").param("area", "Chhattarpur").param("date", nye.plusDays(2).toString()))
                .andExpect(jsonPath("$.length()").value(2));

        mvc.perform(get("/api/properties/" + big.get("slug").asText() + "/blocked-dates")
                        .param("from", nye.minusDays(5).toString()).param("to", nye.plusDays(5).toString()))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0]").value(nye.toString()))
                .andExpect(jsonPath("$[1]").value(nye.plusDays(1).toString()));
    }

    @Test
    void overlappingBlocksAreRefusedByTheDatabase() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        LocalDate d = today.plusDays(10);
        block(p, d, d.plusDays(2)).andExpect(status().isCreated());
        block(p, d.plusDays(2), d.plusDays(3))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("These dates are already blocked"));
        block(p, d.plusDays(3), d.plusDays(3)).andExpect(status().isCreated());
    }

    @Test
    void leadReturnsWhatsappLinkAndShowsOnHostPage() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String slug = p.get("slug").asText();
        LocalDate date = today.plusDays(14);

        JsonNode lead = createLead(slug, date, "NIGHT", 2, 25, "WHATSAPP", status().isCreated());
        String url = lead.get("contactUrl").asText();
        assertThat(url).startsWith("https://wa.me/919812345678?text=");
        assertThat(url).doesNotContain("+");
        assertThat(lead.get("message").asText())
                .startsWith("Hi Ramesh, I found Green Valley on Weekend (ref " + lead.get("reference").asText() + ")")
                .contains("2 nights from")
                .contains("for 25 guests");

        JsonNode call = createLead(slug, date, "DAY_USE", null, 10, "CALL", status().isCreated());
        assertThat(call.get("contactUrl").asText()).isEqualTo("tel:+919812345678");

        String token = p.get("hostToken").asText();
        mvc.perform(get("/api/host/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.total").value(2))
                .andExpect(jsonPath("$.summary.lastThirtyDays").value(2))
                .andExpect(jsonPath("$.leads[0].reference").exists())
                .andExpect(jsonPath("$.property.name").value("Green Valley"));
        mvc.perform(get("/api/host/not-a-real-token")).andExpect(status().isNotFound());
        mvc.perform(admin(get("/api/admin/leads"))).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void leadValidation() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String slug = p.get("slug").asText();
        createLead(slug, today.minusDays(1), "DAY_USE", null, 10, "WHATSAPP", status().isBadRequest());
        createLead(slug, today.plusDays(3), "DAY_USE", null, 41, "WHATSAPP", status().isBadRequest());

        LocalDate booked = today.plusDays(5);
        block(p, booked, booked);
        createLead(slug, booked, "EVENT", null, 30, "WHATSAPP", status().isConflict());

        JsonNode pending = createProperty("Hidden Farm", "Chhattarpur", 40);
        createLead(pending.get("slug").asText(), today.plusDays(3), "DAY_USE", null, 10, "WHATSAPP",
                status().isNotFound());
    }

    @Test
    void leadsAreRateLimitedPerIp() throws Exception {
        String slug = goLive(createProperty("Green Valley", "Chhattarpur", 40)).get("slug").asText();
        for (int i = 0; i < 5; i++) {
            createLead(slug, today.plusDays(3), "DAY_USE", null, 10, "WHATSAPP", status().isCreated());
        }
        createLead(slug, today.plusDays(3), "DAY_USE", null, 10, "WHATSAPP", status().isTooManyRequests());
    }

    @Test
    void bookedOutcomeBlocksTheDates() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String slug = p.get("slug").asText();
        String token = p.get("hostToken").asText();
        LocalDate date = today.plusDays(30);
        String leadId = leadId(token, createLead(slug, date, "NIGHT", 2, 20, "WHATSAPP", status().isCreated()));

        outcome(token, leadId, "BOOKED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lead.status").value("BOOKED"))
                .andExpect(jsonPath("$.datesBlocked").value(true));
        mvc.perform(get("/api/host/" + token))
                .andExpect(jsonPath("$.summary.booked").value(1))
                .andExpect(jsonPath("$.blocks[0].fromDate").value(date.toString()))
                .andExpect(jsonPath("$.blocks[0].toDate").value(date.plusDays(1).toString()))
                .andExpect(jsonPath("$.blocks[0].source").value("DIRECT_CONFIRMED"));
        mvc.perform(get("/api/properties").param("date", date.plusDays(1).toString()))
                .andExpect(jsonPath("$.length()").value(0));

        // Marking it booked twice does not create a second block.
        outcome(token, leadId, "BOOKED").andExpect(jsonPath("$.datesBlocked").value(false));
        outcome(token, leadId, "NEW").andExpect(status().isBadRequest());
    }

    @Test
    void bookedOutcomeOnAlreadyBlockedDatesStillCounts() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String token = p.get("hostToken").asText();
        LocalDate date = today.plusDays(8);
        String leadId = leadId(token,
                createLead(p.get("slug").asText(), date, "DAY_USE", null, 20, "CALL", status().isCreated()));
        block(p, date, date);
        outcome(token, leadId, "BOOKED")
                .andExpect(jsonPath("$.lead.status").value("BOOKED"))
                .andExpect(jsonPath("$.datesBlocked").value(false))
                .andExpect(jsonPath("$.datesAlreadyBlocked").value(true));
    }

    @Test
    void hostCanRemoveOnlyTheirOwnBlocks() throws Exception {
        JsonNode a = goLive(createProperty("Farm A", "Chhattarpur", 40));
        JsonNode b = goLive(createProperty("Farm B", "Chhattarpur", 40));
        LocalDate d = today.plusDays(4);
        String blockId = json.readTree(block(a, d, d).andReturn().getResponse().getContentAsString())
                .get("id").asText();

        mvc.perform(delete("/api/host/" + b.get("hostToken").asText() + "/blocks/" + blockId))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/host/" + a.get("hostToken").asText() + "/blocks/" + blockId))
                .andExpect(status().isNoContent());
    }

    @Test
    void adminCanEditAndRotateHostLink() throws Exception {
        JsonNode p = createProperty("Green Valley", "Chhattarpur", 40);
        String id = p.get("id").asText();
        Map<String, Object> form = form("Green Valley Farms", "Chhattarpur", 60);
        mvc.perform(admin(put("/api/admin/properties/" + id)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(form)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Green Valley Farms"))
                .andExpect(jsonPath("$.maxGuests").value(60))
                .andExpect(jsonPath("$.slug").value(p.get("slug").asText()));

        String oldToken = p.get("hostToken").asText();
        mvc.perform(admin(post("/api/admin/properties/" + id + "/rotate-host-link")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/host/" + oldToken)).andExpect(status().isNotFound());
    }

    // --- accounts, contacts, bookings, plans ---

    @Test
    void contactsNeedLoginAndWrongCodesAreRefused() throws Exception {
        String slug = goLive(createProperty("Green Valley", "Chhattarpur", 40)).get("slug").asText();
        mvc.perform(post("/api/properties/" + slug + "/leads").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(leadBody(today.plusDays(3)))))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON).content("{\"phone\":\"12345\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9876511111\"}"))
                .andExpect(jsonPath("$.demoCode").exists());
        mvc.perform(post("/api/auth/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9876511111\",\"code\":\"000000x\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/me").header("Authorization", "Bearer nonsense")).andExpect(status().isUnauthorized());
    }

    @Test
    void freeContactsRunOutThenAPackAddsTen() throws Exception {
        String token = login("9876522222");
        String[] slugs = new String[5];
        for (int i = 0; i < 5; i++) {
            slugs[i] = goLive(createProperty("Farm " + i, "Chhattarpur", 40)).get("slug").asText();
        }
        // 3 free contacts (the test limit); asking the same farmhouse again is free.
        for (int i = 0; i < 3; i++) {
            contact(token, slugs[i]).andExpect(status().isCreated()).andExpect(jsonPath("$.charge").value("FREE"));
        }
        contact(token, slugs[0]).andExpect(status().isCreated()).andExpect(jsonPath("$.charge").value("REPEAT"));
        contact(token, slugs[3]).andExpect(status().isPaymentRequired());

        String pay = json.readTree(mvc.perform(post("/api/me/contact-pack").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.amount").value(99))
                .andReturn().getResponse().getContentAsString()).get("paymentReference").asText();
        demoPay(pay, true).andExpect(jsonPath("$.status").value("PAID"));
        // Paying twice changes nothing.
        demoPay(pay, true);
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.contacts.credits").value(10))
                .andExpect(jsonPath("$.contacts.freeUsed").value(3));
        contact(token, slugs[3]).andExpect(status().isCreated()).andExpect(jsonPath("$.charge").value("CREDIT"));
        mvc.perform(get("/api/me/contacts").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[0].hostPhone").value("919812345678"));
    }

    @Test
    void protectedBookingPaysBlocksAndRefundsByPolicy() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String slug = p.get("slug").asText();
        String hostToken = p.get("hostToken").asText();
        String addonId = json.readTree(mvc.perform(post("/api/host/" + hostToken + "/addons")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Veg buffet\",\"price\":500,\"unit\":\"PER_GUEST\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asText();

        LocalDate start = today.plusDays(10);
        Map<String, Object> stay = Map.of("slotType", "NIGHT", "startDate", start.toString(), "nights", 2,
                "guests", 20, "addons", java.util.List.of(Map.of("addonId", addonId)));
        // Rent 2 x 20,000; buffet 20 x 500; fee 5% of rent = 2,000; GST 18% of fee = 360.
        mvc.perform(post("/api/properties/" + slug + "/quote").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(stay)))
                .andExpect(jsonPath("$.rent").value(40000))
                .andExpect(jsonPath("$.addonsTotal").value(10000))
                .andExpect(jsonPath("$.fee").value(2000))
                .andExpect(jsonPath("$.feeGst").value(360))
                .andExpect(jsonPath("$.total").value(52360));

        String token = login("9876533333");
        JsonNode started = startBooking(token, slug, stay);
        String ref = started.get("reference").asText();
        demoPay(started.get("paymentReference").asText(), false).andExpect(jsonPath("$.status").value("FAILED"));
        mvc.perform(get("/api/bookings/" + ref).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));
        String retry = json.readTree(mvc.perform(post("/api/bookings/" + ref + "/pay")
                .header("Authorization", "Bearer " + token)).andReturn().getResponse().getContentAsString())
                .get("paymentReference").asText();
        demoPay(retry, true);

        mvc.perform(get("/api/bookings/" + ref).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.hostPhone").value("919812345678"))
                .andExpect(jsonPath("$.refundIfCancelledNow").value(50000));
        // The dates are now taken for everyone.
        mvc.perform(get("/api/properties").param("date", start.plusDays(1).toString()))
                .andExpect(jsonPath("$.length()").value(0));
        // Another guest can't see the booking.
        mvc.perform(get("/api/bookings/" + ref).header("Authorization", "Bearer " + login("9876544444")))
                .andExpect(status().isNotFound());
        // The host sees it with the guest's number and their payout (rent + add-ons - 12% of add-ons).
        mvc.perform(get("/api/host/" + hostToken))
                .andExpect(jsonPath("$.bookings[0].reference").value(ref))
                .andExpect(jsonPath("$.bookings[0].guestPhone").value("919876533333"))
                .andExpect(jsonPath("$.bookings[0].payoutAmount").value(48800))
                .andExpect(jsonPath("$.bookings[0].fee").doesNotExist());

        // Cancelling 10 days ahead refunds rent and add-ons; the fee is kept.
        mvc.perform(post("/api/bookings/" + ref + "/cancel").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.refundAmount").value(50000));
        mvc.perform(get("/api/properties").param("date", start.plusDays(1).toString()))
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(admin(get("/api/admin/revenue")))
                .andExpect(jsonPath("$.thisMonth.streams[4].key").value("PROTECTION_FEE"))
                .andExpect(jsonPath("$.thisMonth.streams[4].gross").value(2360))
                .andExpect(jsonPath("$.thisMonth.streams[5].gross").value(0));

        // Every step queued a message for the right person; the team number got alerts too.
        assertThat(queued("PAYMENT_FAILED_GUEST")).containsExactly("919876533333");
        assertThat(queued("BOOKING_CONFIRMED_GUEST")).containsExactly("919876533333");
        assertThat(queued("BOOKING_CONFIRMED_HOST")).containsExactly("919812345678");
        assertThat(queued("BOOKING_CANCELLED_GUEST")).containsExactly("919876533333");
        assertThat(queued("BOOKING_CANCELLED_HOST")).containsExactly("919812345678");
        assertThat(queued("BOOKING_TEAM_ALERT")).containsExactly("919811100000", "919811100000");
        assertThat(jdbc.sql("SELECT vars FROM notifications WHERE message = 'BOOKING_CONFIRMED_GUEST'")
                .query(String.class).single()).contains(ref).contains("Rs 52,360");

        // The day before a stay, guest and host get a reminder, once even if the job runs twice.
        String token2 = login("9876577777");
        JsonNode next = startBooking(token2, slug, Map.of("slotType", "DAY_USE",
                "startDate", today.plusDays(1).toString(), "guests", 10));
        demoPay(next.get("paymentReference").asText(), true);
        dailyJobs.sendReminders(today);
        dailyJobs.sendReminders(today);
        assertThat(queued("STAY_REMINDER_GUEST")).containsExactly("919876577777");
        assertThat(queued("STAY_REMINDER_HOST")).containsExactly("919812345678");

        // Without MSG91 keys nothing is sent: queued messages are marked skipped, never retried forever.
        outbox.sendDue();
        assertThat(jdbc.sql("SELECT DISTINCT status FROM notifications").query(String.class).list())
                .containsExactly("SKIPPED");
    }

    private java.util.List<String> queued(String message) {
        return jdbc.sql("SELECT phone FROM notifications WHERE message = :m ORDER BY created_at")
                .param("m", message).query(String.class).list();
    }

    @Test
    void hostCancellationAndTeamGuaranteeRefundEverything() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String slug = p.get("slug").asText();
        String token = login("9876555555");
        Map<String, Object> stay = Map.of("slotType", "DAY_USE", "startDate", today.plusDays(2).toString(),
                "guests", 10);
        JsonNode a = startBooking(token, slug, stay);
        demoPay(a.get("paymentReference").asText(), true);
        // Under 3 days before: a guest cancellation would refund nothing of the rent.
        mvc.perform(get("/api/bookings/" + a.get("reference").asText()).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.refundIfCancelledNow").value(0));
        mvc.perform(post("/api/host/" + p.get("hostToken").asText() + "/bookings/" + a.get("reference").asText()
                        + "/cancel").contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Water problem\"}"))
                .andExpect(jsonPath("$.refundAmount").value(15000 + 750 + 135))
                .andExpect(jsonPath("$.cancelledBy").value("HOST"));

        JsonNode b = startBooking(token, slug, stay);
        demoPay(b.get("paymentReference").asText(), true);
        mvc.perform(admin(post("/api/admin/bookings/" + b.get("reference").asText() + "/refund")))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.refundAmount").value(15885));
        // Paying for the same dates as a confirmed booking is refunded automatically.
        JsonNode c = startBooking(token, slug, stay);
        JsonNode d = startBooking(login("9876566666"), slug, stay);
        demoPay(c.get("paymentReference").asText(), true);
        demoPay(d.get("paymentReference").asText(), true).andExpect(jsonPath("$.status").value("REFUNDED"));
    }

    @Test
    void expiredPlanHidesListingAndHostCanRenewOrBoost() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        assertThat(p.get("plan").asText()).isEqualTo("FOUNDING");
        String id = p.get("id").asText();
        String hostToken = p.get("hostToken").asText();
        goLive(createProperty("Sohna Retreat", "Sohna Road", 60));

        jdbc.sql("UPDATE properties SET plan_until = :d WHERE id = CAST(:id AS uuid)")
                .param("d", today.minusDays(1)).param("id", id).update();
        mvc.perform(get("/api/properties")).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/properties/" + p.get("slug").asText())).andExpect(status().isNotFound());
        mvc.perform(post("/api/host/" + hostToken + "/boost").contentType(MediaType.APPLICATION_JSON)
                .content("{\"weeks\":1}")).andExpect(status().isBadRequest());

        String pay = json.readTree(mvc.perform(post("/api/host/" + hostToken + "/plan")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"plan\":\"MONTHLY\"}"))
                .andExpect(jsonPath("$.amount").value(1999))
                .andReturn().getResponse().getContentAsString()).get("paymentReference").asText();
        demoPay(pay, true);
        mvc.perform(get("/api/host/" + hostToken))
                .andExpect(jsonPath("$.plan.plan").value("MONTHLY"))
                .andExpect(jsonPath("$.plan.listed").value(true))
                .andExpect(jsonPath("$.plan.planUntil").value(today.plusMonths(1).toString()));

        String boost = json.readTree(mvc.perform(post("/api/host/" + hostToken + "/boost")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"weeks\":2}"))
                .andExpect(jsonPath("$.amount").value(998))
                .andReturn().getResponse().getContentAsString()).get("paymentReference").asText();
        demoPay(boost, true);
        // Boosted listings come first and are marked featured.
        mvc.perform(get("/api/properties"))
                .andExpect(jsonPath("$[0].name").value("Green Valley"))
                .andExpect(jsonPath("$[0].featured").value(true))
                .andExpect(jsonPath("$[1].featured").value(false));
        mvc.perform(admin(get("/api/admin/revenue")))
                .andExpect(jsonPath("$.thisMonth.streams[0].gross").value(1999))
                .andExpect(jsonPath("$.thisMonth.streams[0].gst").value(305))
                .andExpect(jsonPath("$.thisMonth.streams[1].gross").value(998));
    }

    @Test
    void pricesFollowWeekendsSpecialDatesAndGroupSize() throws Exception {
        Map<String, Object> f = form("Price Farm", "Bijwasan", 60);
        f.put("nightPriceMax", 30000);
        f.put("baseGuests", 20);
        f.put("extraGuestPrice", 500);
        JsonNode p = json.readTree(mvc.perform(admin(post("/api/admin/properties"))
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(f)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
        goLive(p);
        String slug = p.get("slug").asText();
        String hostToken = p.get("hostToken").asText();
        LocalDate sat = today.plusDays(3);
        while (sat.getDayOfWeek() != java.time.DayOfWeek.SATURDAY) {
            sat = sat.plusDays(1);
        }

        // Saturday day-use uses the weekend price; Monday the weekday price plus 5 extra guests.
        quote(slug, Map.of("slotType", "DAY_USE", "startDate", sat.toString(), "guests", 20))
                .andExpect(jsonPath("$.rent").value(25000))
                .andExpect(jsonPath("$.days[0].label").value("Weekend"));
        quote(slug, Map.of("slotType", "DAY_USE", "startDate", sat.plusDays(2).toString(), "guests", 25))
                .andExpect(jsonPath("$.rent").value(17500))
                .andExpect(jsonPath("$.extraGuests").value(5))
                .andExpect(jsonPath("$.extraGuestCharge").value(2500));
        // Friday and Saturday nights are both weekend nights.
        quote(slug, Map.of("slotType", "NIGHT", "startDate", sat.minusDays(1).toString(), "nights", 2, "guests", 10))
                .andExpect(jsonPath("$.rent").value(60000));

        // The host sets a special price for one date; it replaces the weekend price.
        LocalDate party = sat.plusDays(7);
        mvc.perform(put("/api/host/" + hostToken + "/special-prices").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("day", party.toString(), "label", "New Year's Eve",
                                "dayUsePrice", 60000))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].label").value("New Year's Eve"));
        quote(slug, Map.of("slotType", "DAY_USE", "startDate", party.toString(), "guests", 20))
                .andExpect(jsonPath("$.rent").value(60000))
                .andExpect(jsonPath("$.days[0].label").value("New Year's Eve"));
        // No special night price that date, so the night stays at the weekend price.
        quote(slug, Map.of("slotType", "NIGHT", "startDate", party.toString(), "nights", 1, "guests", 10))
                .andExpect(jsonPath("$.rent").value(30000));
        mvc.perform(get("/api/properties/" + slug + "/prices").param("from", sat.toString())
                        .param("to", party.toString()))
                .andExpect(jsonPath("$[0].dayUse").value(25000))
                .andExpect(jsonPath("$[2].dayUse").value(15000))
                .andExpect(jsonPath("$[7].dayUse").value(60000))
                .andExpect(jsonPath("$[7].label").value("New Year's Eve"));

        mvc.perform(delete("/api/host/" + hostToken + "/special-prices/" + party))
                .andExpect(jsonPath("$.length()").value(0));

        Map<String, Object> bad = form("Bad Prices", "Bijwasan", 60);
        bad.put("dayUsePriceMax", 10000);
        mvc.perform(admin(post("/api/admin/properties")).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(bad)))
                .andExpect(status().isBadRequest());
    }

    private org.springframework.test.web.servlet.ResultActions quote(String slug, Map<String, Object> stay)
            throws Exception {
        return mvc.perform(post("/api/properties/" + slug + "/quote").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(stay)))
                .andExpect(status().isOk());
    }

    @Test
    void loginCodesAreLimitedPerNetworkAndPerNumber() throws Exception {
        // One network address can ask for 15 codes an hour, whatever numbers it uses.
        for (int i = 0; i < 15; i++) {
            mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"phone\":\"98765100" + String.format("%02d", i) + "\"}")
                            .with(r -> { r.setRemoteAddr("10.0.0.7"); return r; }))
                    .andExpect(status().isOk());
        }
        mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9876510099\"}")
                        .with(r -> { r.setRemoteAddr("10.0.0.7"); return r; }))
                .andExpect(status().isTooManyRequests());
        // Other networks are not affected.
        mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"9876510099\"}")
                        .with(r -> { r.setRemoteAddr("10.0.0.8"); return r; }))
                .andExpect(status().isOk());
        // Non-Indian or invalid numbers are refused before anything is sent.
        mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"12345\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void hostApplicationsReachTheTeam() throws Exception {
        mvc.perform(post("/api/host-applications").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Sunil\",\"phone\":\"98100 00000\",\"farmhouseName\":\"Bhatia Farms\","
                                + "\"area\":\"Chhattarpur\",\"maxGuests\":60}"))
                .andExpect(status().isCreated());
        mvc.perform(admin(get("/api/admin/applications")))
                .andExpect(jsonPath("$[0].farmhouseName").value("Bhatia Farms"))
                .andExpect(jsonPath("$[0].phone").value("919810000000"));
        mvc.perform(get("/api/config")).andExpect(jsonPath("$.pricing.contactPackPrice").value(99));
    }

    private Map<String, Object> leadBody(LocalDate date) {
        return Map.of("guestName", "Priya", "eventDate", date.toString(), "guests", 10, "slotType", "DAY_USE",
                "channel", "WHATSAPP");
    }

    private org.springframework.test.web.servlet.ResultActions contact(String token, String slug) throws Exception {
        return mvc.perform(post("/api/properties/" + slug + "/leads").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(leadBody(today.plusDays(3)))));
    }

    private org.springframework.test.web.servlet.ResultActions demoPay(String reference, boolean success)
            throws Exception {
        return mvc.perform(post("/api/payments/" + reference + "/demo-complete")
                .contentType(MediaType.APPLICATION_JSON).content("{\"success\":" + success + "}"));
    }

    private JsonNode startBooking(String token, String slug, Map<String, Object> stay) throws Exception {
        return json.readTree(mvc.perform(post("/api/properties/" + slug + "/bookings")
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("guestName", "Priya", "stay", stay))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    // --- helpers ---

    private String defaultGuest;

    /** One logged-in guest shared by a test, so contact limits add up across calls. */
    private String guestToken() throws Exception {
        if (defaultGuest == null) {
            defaultGuest = login("9876500000");
        }
        return defaultGuest;
    }

    private String login(String phone) throws Exception {
        String code = json.readTree(mvc.perform(post("/api/auth/code").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("demoCode").asText();
        return json.readTree(mvc.perform(post("/api/auth/verify").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("phone", phone, "code", code))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("token").asText();
    }

    private MockHttpServletRequestBuilder admin(MockHttpServletRequestBuilder b) {
        return b.with(httpBasic("admin", "secret"));
    }

    private Map<String, Object> form(String name, String area, int maxGuests) {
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

    private JsonNode createProperty(String name, String area, int maxGuests) throws Exception {
        String body = mvc.perform(admin(post("/api/admin/properties")).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(form(name, area, maxGuests))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private JsonNode goLive(JsonNode property) throws Exception {
        String body = mvc.perform(admin(post("/api/admin/properties/" + property.get("id").asText() + "/status"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"LIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verifiedAt").exists())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    private org.springframework.test.web.servlet.ResultActions block(JsonNode p, LocalDate from, LocalDate to)
            throws Exception {
        return mvc.perform(post("/api/host/" + p.get("hostToken").asText() + "/blocks")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("fromDate", from.toString(), "toDate", to.toString()))));
    }

    private JsonNode createLead(String slug, LocalDate date, String slot, Integer nights, int guests, String channel,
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

    private String leadId(String token, JsonNode lead) throws Exception {
        JsonNode view = json.readTree(mvc.perform(get("/api/host/" + token)).andReturn().getResponse()
                .getContentAsString());
        for (JsonNode l : view.get("leads")) {
            if (l.get("reference").asText().equals(lead.get("reference").asText())) {
                return l.get("id").asText();
            }
        }
        throw new AssertionError("lead not found");
    }

    private org.springframework.test.web.servlet.ResultActions outcome(String token, String leadId, String status)
            throws Exception {
        return mvc.perform(post("/api/host/" + token + "/leads/" + leadId + "/outcome")
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + status + "\"}"));
    }
}
