package com.weekend.app.admin;

import com.weekend.app.auth.GuestRepository;
import com.weekend.app.auth.GuestRepository.GuestSummary;
import com.weekend.app.booking.BookingService;
import com.weekend.app.booking.BookingService.BookingView;
import com.weekend.app.lead.LeadService;
import com.weekend.app.property.Plan;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Team-only: bookings, refunds, payouts, guests, host sign-ups and revenue. Login required (SecurityConfig). */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final BookingService bookings;
    private final GuestRepository guests;
    private final PropertyService propertyService;
    private final JdbcClient jdbc;

    private final com.weekend.app.review.ReviewService reviewService;

    public AdminController(BookingService bookings, GuestRepository guests, PropertyService propertyService,
                           JdbcClient jdbc, com.weekend.app.review.ReviewService reviewService) {
        this.reviewService = reviewService;
        this.bookings = bookings;
        this.guests = guests;
        this.propertyService = propertyService;
        this.jdbc = jdbc;
    }

    public record Reason(@Size(max = 300) String reason) {
    }

    public record PlanChange(@NotNull Plan plan, LocalDate until) {
    }

    public record ApplicationStatus(@NotNull @Pattern(regexp = "NEW|CONTACTED|LISTED|REJECTED") String status) {
    }

    public record Application(UUID id, String name, String phone, String farmhouseName, String area,
                              Integer maxGuests, String message, String status, OffsetDateTime createdAt) {
    }

    /** One way we earn. gross includes GST; net is what we keep after GST. */
    public record Stream(String key, String label, int count, int gross, int gst, int net) {
    }

    public record Period(String label, List<Stream> streams, int gross, int gst, int net) {
    }

    public record Revenue(Period thisMonth, Period allTime, int bookingValue, int payoutsPending, int payoutsPaid,
                          int refunds, int liveListings, int foundingListings, int paidListings, int boosted,
                          int guests, int contactsThisMonth, List<RefundIssue> refundIssues) {
    }

    /** A refund Razorpay refused, or one stuck for over an hour: the team refunds it by hand. */
    public record RefundIssue(UUID id, String paymentReference, String gatewayPaymentId, int amount, String status,
                              int attempts, String lastError, OffsetDateTime createdAt) {
    }

    @GetMapping("/reviews")
    public List<com.weekend.app.review.ReviewService.ReviewView> reviews() {
        return reviewService.forTeam();
    }

    public record Hidden(boolean hidden) {
    }

    @PostMapping("/reviews/{reference}/hidden")
    public void hideReview(@PathVariable String reference, @RequestBody Hidden h) {
        reviewService.setHidden(reference, h.hidden());
    }

    @PostMapping("/refunds/{id}/done")
    public void refundDoneByHand(@PathVariable UUID id) {
        jdbc.sql("UPDATE refunds SET status = 'PROCESSED', processed_at = now(), last_error = 'Refunded by hand' "
                + "WHERE id = :id AND status <> 'PROCESSED'").param("id", id).update();
    }

    private List<RefundIssue> refundIssues() {
        return jdbc.sql("""
                SELECT r.*, p.reference, p.gateway_payment_id FROM refunds r JOIN payments p ON p.id = r.payment_id
                WHERE r.status = 'FAILED' OR (r.status IN ('PENDING', 'SENT') AND r.created_at < now() - interval '1 hour')
                ORDER BY r.created_at LIMIT 100
                """)
                .query((rs, i) -> new RefundIssue(rs.getObject("id", UUID.class), rs.getString("reference"),
                        rs.getString("gateway_payment_id"), rs.getInt("amount"), rs.getString("status"),
                        rs.getInt("attempts"), rs.getString("last_error"),
                        rs.getObject("created_at", OffsetDateTime.class)))
                .list();
    }

    /** Rows per page on the team lists; "load more" passes the createdAt of the last row as before. */
    public static final int PAGE = 200;

    @GetMapping("/bookings")
    public List<BookingView> bookings(@RequestParam(required = false) String q,
                                      @RequestParam(required = false) String status,
                                      @RequestParam(required = false) OffsetDateTime before) {
        return bookings.forTeam(q, status, before, PAGE);
    }

    @PostMapping("/bookings/{reference}/refund")
    public BookingView refund(@PathVariable String reference, @Valid @RequestBody(required = false) Reason r) {
        return bookings.refundInFull(reference, r == null ? null : r.reason());
    }

    public record DepositDecision(@jakarta.validation.constraints.Min(0) int keep) {
    }

    /** Settle a deposit: keep goes to the host, the rest back to the guest. */
    @PostMapping("/bookings/{reference}/deposit")
    public BookingView settleDeposit(@PathVariable String reference, @Valid @RequestBody DepositDecision d) {
        return bookings.settleDeposit(reference, d.keep());
    }

    @PostMapping("/bookings/{reference}/payout-paid")
    public BookingView payoutPaid(@PathVariable String reference) {
        return bookings.markPayoutPaid(reference);
    }

    @GetMapping("/guests")
    public List<GuestSummary> guests(@RequestParam(required = false) String q,
                                     @RequestParam(required = false) OffsetDateTime before) {
        return guests.summaries(q, before, PAGE);
    }

    @PostMapping("/properties/{id}/plan")
    public Property plan(@PathVariable UUID id, @Valid @RequestBody PlanChange change) {
        LocalDate today = LocalDate.now(LeadService.INDIA);
        LocalDate until = change.until() != null ? change.until() : switch (change.plan()) {
            case NONE -> null;
            case MONTHLY -> today.plusMonths(1);
            case YEARLY, FOUNDING -> today.plusYears(1);
        };
        return propertyService.setPlan(id, change.plan(), until);
    }

    @GetMapping("/applications")
    public List<Application> applications() {
        return jdbc.sql("SELECT * FROM host_applications ORDER BY created_at DESC LIMIT 500")
                .query((rs, i) -> new Application(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("phone"), rs.getString("farmhouse_name"), rs.getString("area"),
                        (Integer) rs.getObject("max_guests"), rs.getString("message"), rs.getString("status"),
                        rs.getObject("created_at", OffsetDateTime.class)))
                .list();
    }

    @PostMapping("/applications/{id}/status")
    public void applicationStatus(@PathVariable UUID id, @Valid @RequestBody ApplicationStatus s) {
        jdbc.sql("UPDATE host_applications SET status = :s WHERE id = :id").param("s", s.status()).param("id", id)
                .update();
    }

    @GetMapping("/revenue")
    public Revenue revenue() {
        OffsetDateTime monthStart = ZonedDateTime.now(LeadService.INDIA).withDayOfMonth(1).toLocalDate()
                .atStartOfDay(LeadService.INDIA).toOffsetDateTime();
        OffsetDateTime epoch = OffsetDateTime.parse("2000-01-01T00:00:00Z");
        LocalDate today = LocalDate.now(LeadService.INDIA);
        return new Revenue(period("This month", monthStart), period("All time", epoch),
                integer("SELECT coalesce(sum(total), 0) FROM bookings WHERE status = 'CONFIRMED'"),
                integer("SELECT coalesce(sum(payout_amount), 0) FROM bookings WHERE payout_status = 'PENDING'"),
                integer("SELECT coalesce(sum(payout_amount), 0) FROM bookings WHERE payout_status = 'PAID'"),
                integer("SELECT coalesce(sum(refund_amount), 0) FROM bookings"),
                jdbc.sql("SELECT count(*) FROM properties WHERE status = 'LIVE' AND plan_until >= :t")
                        .param("t", today).query(Integer.class).single(),
                integer("SELECT count(*) FROM properties WHERE plan = 'FOUNDING'"),
                jdbc.sql("SELECT count(*) FROM properties WHERE plan IN ('MONTHLY', 'YEARLY') AND plan_until >= :t")
                        .param("t", today).query(Integer.class).single(),
                integer("SELECT count(*) FROM properties WHERE boosted_until > now()"),
                integer("SELECT count(*) FROM guests"),
                jdbc.sql("SELECT count(*) FROM leads WHERE created_at >= :m").param("m", monthStart)
                        .query(Integer.class).single(),
                refundIssues());
    }

    private Period period(String label, OffsetDateTime from) {
        List<Stream> streams = new java.util.ArrayList<>();
        streams.add(payments("SUBSCRIPTION", "Host listing plans", from));
        streams.add(payments("BOOST", "Boosts", from));
        streams.add(payments("CONTACT_PACK", "Contact packs (₹99)", from));
        streams.add(payments("PLANNER_PASS", "Planner passes", from));
        // Protection fee is kept unless the host or the team cancelled (then it is refunded).
        streams.add(jdbc.sql("""
                SELECT count(*) AS n, coalesce(sum(fee + fee_gst), 0) AS gross, coalesce(sum(fee_gst), 0) AS gst
                FROM bookings WHERE confirmed_at >= :from
                    AND (status = 'CONFIRMED' OR (status = 'CANCELLED' AND cancelled_by = 'GUEST'))
                """)
                .param("from", from)
                .query((rs, i) -> new Stream("PROTECTION_FEE", "Protection fees", rs.getInt("n"), rs.getInt("gross"),
                        rs.getInt("gst"), rs.getInt("gross") - rs.getInt("gst")))
                .single());
        streams.add(jdbc.sql("""
                SELECT count(*) FILTER (WHERE addon_commission > 0) AS n, coalesce(sum(addon_commission), 0) AS gross
                FROM bookings WHERE confirmed_at >= :from AND status = 'CONFIRMED'
                """)
                .param("from", from)
                .query((rs, i) -> {
                    int gross = rs.getInt("gross");
                    int gst = gross - Math.round(gross * 100f / 118);
                    return new Stream("ADDON_COMMISSION", "Add-on commission", rs.getInt("n"), gross, gst, gross - gst);
                })
                .single());
        int gross = streams.stream().mapToInt(Stream::gross).sum();
        int gst = streams.stream().mapToInt(Stream::gst).sum();
        return new Period(label, streams, gross, gst, gross - gst);
    }

    private Stream payments(String purpose, String label, OffsetDateTime from) {
        return jdbc.sql("""
                SELECT count(*) AS n, coalesce(sum(amount - refunded), 0) AS gross, coalesce(sum(gst), 0) AS gst
                FROM payments WHERE purpose = :p AND status IN ('PAID', 'PARTLY_REFUNDED') AND paid_at >= :from
                """)
                .param("p", purpose).param("from", from)
                .query((rs, i) -> new Stream(purpose, label, rs.getInt("n"), rs.getInt("gross"), rs.getInt("gst"),
                        rs.getInt("gross") - rs.getInt("gst")))
                .single();
    }

    private int integer(String sql) {
        return jdbc.sql(sql).query(Integer.class).single();
    }
}
