package com.weekend.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.weekend.app.booking.BookingService;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

/** Request-to-book, part payments and security deposits. */
@SpringBootTest(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:postgresql://localhost:5432/weekend_test}",
        "app.admin.username=admin",
        "app.admin.password=secret",
        "app.demo.otp-on-screen=true",
        "app.demo.payments=true",
        "app.jobs.enabled=false",
        "integrations.site.team-alert-phones=9811100000",
        "integrations.cloudinary.cloud-name=demo-cloud",
        "integrations.cloudinary.api-key=123",
        "integrations.cloudinary.api-secret=shh",
        "integrations.cloudinary.folder=weekend"
})
@AutoConfigureMockMvc
class BookingOptionsTest extends IntegrationTestBase {

    @Autowired
    BookingService bookingService;

    @Test
    void requestToBookWaitsForTheHost() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String slug = p.get("slug").asText();
        String host = p.get("hostToken").asText();
        jdbc.sql("UPDATE properties SET instant_book = false").update();
        String token = login("9876520001");
        Map<String, Object> stay = dayUse(weekday(20));

        quote(slug, stay).andExpect(jsonPath("$.instantBook").value(false));
        JsonNode a = book(token, slug, stay, null);
        assertThat(a.get("requested").asBoolean()).isTrue();
        assertThat(a.hasNonNull("paymentReference")).isFalse();
        String ref = a.get("reference").asText();
        mvc.perform(post("/api/bookings/" + ref + "/pay").header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
        // The host sees the request and the guest's note, but not their number yet.
        mvc.perform(get("/api/host/" + host))
                .andExpect(jsonPath("$.bookings[0].status").value("REQUESTED"))
                .andExpect(jsonPath("$.bookings[0].guestNote").value("Birthday lunch"))
                .andExpect(jsonPath("$.bookings[0].guestPhone").doesNotExist());

        mvc.perform(post("/api/host/" + host + "/bookings/" + ref + "/accept"))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"));
        String pay = json.readTree(mvc.perform(post("/api/bookings/" + ref + "/pay")
                .header("Authorization", "Bearer " + token)).andReturn().getResponse().getContentAsString())
                .get("paymentReference").asText();
        demoPay(pay, true).andExpect(jsonPath("$.status").value("PAID"));
        mvc.perform(get("/api/host/" + host))
                .andExpect(jsonPath("$.bookings[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$.bookings[0].guestPhone").value("919876520001"));

        // Declined, and unanswered for 24 hours.
        JsonNode b = book(token, slug, dayUse(weekday(21)), null);
        mvc.perform(post("/api/host/" + host + "/bookings/" + b.get("reference").asText() + "/decline")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Family function\"}"))
                .andExpect(jsonPath("$.status").value("DECLINED"));
        JsonNode c = book(token, slug, dayUse(weekday(22)), null);
        bookingService.runTimedJobs(today, OffsetDateTime.now().plusHours(25), false);
        mvc.perform(get("/api/bookings/" + c.get("reference").asText()).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.status").value("DECLINED"));

        assertThat(queued("BOOKING_REQUEST_HOST")).hasSize(3);
        assertThat(queued("BOOKING_APPROVED_GUEST")).containsExactly("919876520001");
        assertThat(queued("BOOKING_DECLINED_GUEST")).hasSize(2);
    }

    @Test
    void partPaymentThenBalanceThenDepositReturned() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String slug = p.get("slug").asText();
        jdbc.sql("UPDATE properties SET security_deposit = 5000").update();
        String token = login("9876520002");
        LocalDate start = weekday(20);
        Map<String, Object> stay = dayUse(start);
        // Rent 15,000; fee 750 + GST 135; deposit 5,000. Advance = fee + 30% of the stay.
        quote(slug, stay).andExpect(jsonPath("$.deposit").value(5000))
                .andExpect(jsonPath("$.total").value(20885))
                .andExpect(jsonPath("$.advanceAmount").value(5385))
                .andExpect(jsonPath("$.balanceDueOn").value(start.minusDays(7).toString()));

        JsonNode a = book(token, slug, stay, true);
        assertThat(a.get("amount").asInt()).isEqualTo(5385);
        String ref = a.get("reference").asText();
        demoPay(a.get("paymentReference").asText(), true);
        mvc.perform(get("/api/bookings/" + ref).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.payPlan").value("PART"))
                .andExpect(jsonPath("$.balanceDue").value(15500))
                .andExpect(jsonPath("$.pendingPayment").value("balance"))
                .andExpect(jsonPath("$.refundIfCancelledNow").value(4500));

        JsonNode bal = json.readTree(mvc.perform(post("/api/bookings/" + ref + "/pay")
                .header("Authorization", "Bearer " + token)).andReturn().getResponse().getContentAsString());
        assertThat(bal.get("amount").asInt()).isEqualTo(15500);
        demoPay(bal.get("paymentReference").asText(), true);
        mvc.perform(get("/api/bookings/" + ref).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.balanceDue").value(0))
                .andExpect(jsonPath("$.amountPaid").value(20885))
                .andExpect(jsonPath("$.depositStatus").value("HELD"))
                .andExpect(jsonPath("$.refundIfCancelledNow").value(20000));

        // Two days after the stay with no claim, the deposit goes back by itself.
        LocalDate after = start.plusDays(1 + 3);
        bookingService.runTimedJobs(after, OffsetDateTime.now(), true);
        mvc.perform(get("/api/bookings/" + ref).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.depositStatus").value("RETURNED"));
        assertThat(jdbc.sql("SELECT coalesce(sum(amount), 0) FROM refunds").query(Integer.class).single())
                .isEqualTo(5000);
        assertThat(queued("DEPOSIT_RETURNED_GUEST")).containsExactly("919876520002");
    }

    @Test
    void unpaidBalanceCancelsUnderTheGuestPolicy() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String token = login("9876520003");
        LocalDate start = weekday(20);
        JsonNode a = book(token, p.get("slug").asText(), dayUse(start), true);
        demoPay(a.get("paymentReference").asText(), true);
        LocalDate due = start.minusDays(7);

        bookingService.runTimedJobs(due.minusDays(3), OffsetDateTime.now(), true);
        bookingService.runTimedJobs(due, OffsetDateTime.now(), true);
        assertThat(queued("BALANCE_DUE_GUEST")).hasSize(2);

        // Day after the due date: cancelled. Six days out the host keeps half the rent, more than the advance.
        bookingService.runTimedJobs(due.plusDays(1), OffsetDateTime.now(), true);
        mvc.perform(get("/api/host/" + p.get("hostToken").asText()))
                .andExpect(jsonPath("$.bookings[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$.bookings[0].refundAmount").value(0))
                .andExpect(jsonPath("$.bookings[0].payoutAmount").value(4500));
    }

    @Test
    void hostClaimsDepositAndTeamDecides() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String host = p.get("hostToken").asText();
        jdbc.sql("UPDATE properties SET security_deposit = 5000").update();
        String token = login("9876520004");
        JsonNode a = book(token, p.get("slug").asText(), dayUse(today), null);
        String ref = a.get("reference").asText();
        demoPay(a.get("paymentReference").asText(), true);

        mvc.perform(get("/api/host/" + host)).andExpect(jsonPath("$.bookings[0].canClaimDeposit").value(true));
        mvc.perform(post("/api/host/" + host + "/bookings/" + ref + "/deposit-claim")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":3000,\"reason\":\"Broken glass table\"}"))
                .andExpect(jsonPath("$.depositStatus").value("CLAIMED"))
                .andExpect(jsonPath("$.depositKept").value(3000));
        assertThat(queued("DEPOSIT_CLAIM_TEAM")).containsExactly("919811100000");
        // A claimed deposit is never returned by the timer, and the host isn't paid until it is settled.
        bookingService.runTimedJobs(today.plusDays(5), OffsetDateTime.now(), true);
        mvc.perform(admin(post("/api/admin/bookings/" + ref + "/payout-paid"))).andExpect(status().isBadRequest());

        mvc.perform(admin(post("/api/admin/bookings/" + ref + "/deposit")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"keep\":2000}"))
                .andExpect(jsonPath("$.depositStatus").value("KEPT"))
                .andExpect(jsonPath("$.payoutAmount").value(17000));
        assertThat(jdbc.sql("SELECT amount FROM refunds").query(Integer.class).single()).isEqualTo(3000);
    }

    @Test
    void onlyGuestsWhoStayedCanReviewOnce() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String slug = p.get("slug").asText();
        String host = p.get("hostToken").asText();
        String token = login("9876520005");
        JsonNode a = book(token, slug, dayUse(today.plusDays(3)), null);
        String ref = a.get("reference").asText();
        demoPay(a.get("paymentReference").asText(), true);
        String review = "{\"rating\":5,\"body\":\"Lovely lawn, very helpful caretaker.\"}";

        // Not before the stay.
        mvc.perform(post("/api/bookings/" + ref + "/review").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(review)).andExpect(status().isBadRequest());
        jdbc.sql("UPDATE bookings SET start_date = :d").param("d", today.minusDays(2)).update();
        mvc.perform(get("/api/bookings/" + ref).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.canReview").value(true));
        // Someone else can't review this stay.
        mvc.perform(post("/api/bookings/" + ref + "/review").header("Authorization", "Bearer " + login("9876520006"))
                .contentType(MediaType.APPLICATION_JSON).content(review)).andExpect(status().isNotFound());
        mvc.perform(post("/api/bookings/" + ref + "/review").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(review)).andExpect(status().isCreated());
        mvc.perform(post("/api/bookings/" + ref + "/review").header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(review)).andExpect(status().isConflict());

        mvc.perform(get("/api/properties/" + slug))
                .andExpect(jsonPath("$.rating").value(5.0)).andExpect(jsonPath("$.reviewCount").value(1));
        mvc.perform(post("/api/host/" + host + "/reviews/" + ref + "/reply").contentType(MediaType.APPLICATION_JSON)
                .content("{\"reply\":\"Thank you, come again!\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/properties/" + slug + "/reviews"))
                .andExpect(jsonPath("$[0].guestFirstName").value("Priya"))
                .andExpect(jsonPath("$[0].hostReply").value("Thank you, come again!"))
                .andExpect(jsonPath("$[0].guestPhone").doesNotExist());

        // The team can hide a review; it then stops counting.
        mvc.perform(admin(post("/api/admin/reviews/" + ref + "/hidden")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"hidden\":true}")).andExpect(status().isOk());
        mvc.perform(get("/api/properties/" + slug)).andExpect(jsonPath("$.reviewCount").value(0));
        mvc.perform(get("/api/properties/" + slug + "/reviews")).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void paymentsGetNumberedInvoicesAndPdfs() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String slug = p.get("slug").asText();
        String token = login("9876520007");
        JsonNode a = book(token, slug, dayUse(weekday(10)), null);
        String ref = a.get("reference").asText();
        demoPay(a.get("paymentReference").asText(), true);
        // Someone paying for dates already taken is refunded at once and gets no invoice.
        JsonNode clash = book(login("9876520008"), slug, dayUse(weekday(11)), null);
        JsonNode first = book(token, slug, dayUse(weekday(11)), null);
        demoPay(first.get("paymentReference").asText(), true);
        demoPay(clash.get("paymentReference").asText(), true).andExpect(jsonPath("$.status").value("REFUNDED"));

        java.util.List<String> numbers = jdbc.sql("SELECT number FROM invoices ORDER BY number").query(String.class).list();
        assertThat(numbers).hasSize(2);
        assertThat(numbers.get(0)).matches("WKD/\\d{2}-\\d{2}/000001");
        assertThat(numbers.get(1)).endsWith("/000002");
        // The invoice covers only our fee (750 + 135 GST), not the host's rent.
        assertThat(jdbc.sql("SELECT taxable || '+' || gst FROM invoices WHERE number = :n").param("n", numbers.get(0))
                .query(String.class).single()).isEqualTo("750+135");

        byte[] receipt = mvc.perform(get("/api/bookings/" + ref + "/receipt.pdf").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .contentType(MediaType.APPLICATION_PDF))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(receipt, 0, 5)).isEqualTo("%PDF-");
        mvc.perform(get("/api/bookings/" + ref + "/receipt.pdf").header("Authorization", "Bearer " + login("9876520009")))
                .andExpect(status().isNotFound());

        JsonNode mine = json.readTree(mvc.perform(get("/api/me/invoices").header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getContentAsString());
        assertThat(mine.size()).isEqualTo(2);
        mvc.perform(get("/api/me/invoices/" + mine.get(0).get("id").asText() + ".pdf")
                .header("Authorization", "Bearer " + token)).andExpect(status().isOk());

        String month = java.time.YearMonth.from(today).toString();
        String csv = mvc.perform(admin(get("/api/admin/invoices.csv").param("month", month)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv).contains(numbers.get(0)).contains("998599").contains(",750,135,885");
        mvc.perform(get("/api/host/" + p.get("hostToken").asText() + "/statement.pdf").param("month", month))
                .andExpect(status().isOk());
        mvc.perform(get("/api/host/" + p.get("hostToken").asText() + "/statement.pdf").param("month", "2999-01"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void photoUploadsAreSignedAndHostsUseOnlyOurUploads() throws Exception {
        JsonNode p = goLive(createProperty("Green Valley", "Chhattarpur", 40));
        String host = p.get("hostToken").asText();
        JsonNode sig = json.readTree(mvc.perform(post("/api/host/" + host + "/uploads/sign"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        String folder = "weekend/" + p.get("id").asText();
        assertThat(sig.get("folder").asText()).isEqualTo(folder);
        assertThat(sig.get("uploadUrl").asText()).isEqualTo("https://api.cloudinary.com/v1_1/demo-cloud/image/upload");
        String expected = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-1").digest(
                ("allowed_formats=jpg,jpeg,png,webp,heic&folder=" + folder + "&timestamp=" + sig.get("timestamp").asLong()
                        + "shh").getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        assertThat(sig.get("signature").asText()).isEqualTo(expected);
        assertThat(sig.toString()).doesNotContain("shh");

        String own = "https://res.cloudinary.com/demo-cloud/image/upload/v1/" + folder + "/lawn.jpg";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/host/" + host + "/photos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"photoUrls\":[\"https://evil.example.com/x.jpg\"]}"))
                .andExpect(status().isBadRequest());
        // Existing photo kept, an uploaded one added in front as the cover.
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/host/" + host + "/photos")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"photoUrls\":[\"" + own + "\",\"https://example.com/1.jpg\"]}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/properties/" + p.get("slug").asText()))
                .andExpect(jsonPath("$.photoUrls[0]").value(own))
                .andExpect(jsonPath("$.photoUrls.length()").value(2));
    }

    private Map<String, Object> dayUse(LocalDate d) {
        return Map.of("slotType", "DAY_USE", "startDate", d.toString(), "guests", 10);
    }

    private JsonNode book(String token, String slug, Map<String, Object> stay, Boolean payPart) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("guestName", "Priya", "stay", stay,
                "note", "Birthday lunch"));
        if (payPart != null) {
            body.put("payPart", payPart);
        }
        return json.readTree(mvc.perform(post("/api/properties/" + slug + "/bookings")
                        .header("Authorization", "Bearer " + token).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    /** A weekday about this many days out (weekday price), so the sums are predictable. */
    private LocalDate weekday(int days) {
        LocalDate d = today.plusDays(days);
        while (com.weekend.app.property.Property.isWeekend(d, false)) {
            d = d.plusDays(1);
        }
        return d;
    }
}
