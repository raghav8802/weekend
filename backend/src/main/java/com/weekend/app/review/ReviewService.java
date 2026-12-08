package com.weekend.app.review;

import com.weekend.app.auth.Guest;
import com.weekend.app.booking.Booking;
import com.weekend.app.booking.BookingRepository;
import com.weekend.app.common.ApiException;
import com.weekend.app.lead.LeadService;
import com.weekend.app.property.Property;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reviews only from guests who booked and stayed, written within 30 days of the stay. */
@Service
public class ReviewService {

    public static final int WRITE_WITHIN_DAYS = 30;
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final JdbcClient jdbc;
    private final BookingRepository bookings;

    public ReviewService(JdbcClient jdbc, BookingRepository bookings) {
        this.jdbc = jdbc;
        this.bookings = bookings;
    }

    public record ReviewForm(@Min(1) @Max(5) int rating, @Size(max = 2000) String body) {
    }

    public record ReplyForm(@NotBlank @Size(max = 1000) String reply) {
    }

    /** As guests see it: first name and month only. */
    public record PublicReview(String guestFirstName, String stayedIn, int rating, String body, String hostReply) {
    }

    /** As the host and the team see it. */
    public record ReviewView(String bookingReference, String guestName, int rating, String body, String hostReply,
                             boolean hidden, LocalDate stayedOn, OffsetDateTime createdAt, String propertyName) {
    }

    public boolean canWrite(Booking b, LocalDate today) {
        return b.status() == Booking.Status.CONFIRMED && !today.isBefore(b.endDate())
                && !today.isAfter(b.endDate().plusDays(WRITE_WITHIN_DAYS)) && find(b.id()).isEmpty();
    }

    @Transactional
    public Review write(String reference, Guest guest, ReviewForm form) {
        Booking b = bookings.findByReference(reference).filter(x -> x.guestId().equals(guest.id()))
                .orElseThrow(() -> ApiException.notFound("Booking"));
        if (find(b.id()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "You have already reviewed this stay");
        }
        if (!canWrite(b, today())) {
            throw ApiException.badRequest("You can review a stay from the day it ends until "
                    + WRITE_WITHIN_DAYS + " days after");
        }
        String body = form.body() == null ? "" : form.body().trim();
        jdbc.sql("""
                INSERT INTO reviews (booking_id, property_id, guest_id, guest_name, rating, body, stayed_on)
                VALUES (:b, :p, :g, :name, :rating, :body, :stayed)
                """)
                .param("b", b.id()).param("p", b.propertyId()).param("g", guest.id())
                .param("name", b.guestName()).param("rating", form.rating()).param("body", body)
                .param("stayed", b.startDate()).update();
        recount(b.propertyId());
        return find(b.id()).orElseThrow();
    }

    public Optional<Review> find(UUID bookingId) {
        return jdbc.sql("SELECT * FROM reviews WHERE booking_id = :b").param("b", bookingId)
                .query(ReviewService::map).optional();
    }

    public List<PublicReview> forListing(UUID propertyId, int limit, int offset) {
        return jdbc.sql("""
                SELECT * FROM reviews WHERE property_id = :p AND NOT hidden
                ORDER BY created_at DESC LIMIT :n OFFSET :o
                """)
                .param("p", propertyId).param("n", limit).param("o", offset)
                .query(ReviewService::map).list().stream()
                .map(r -> new PublicReview(r.guestName().trim().split("\\s+")[0], MONTH.format(r.stayedOn()),
                        r.rating(), r.body(), r.hostReply()))
                .toList();
    }

    public List<ReviewView> forHost(Property p) {
        return views("WHERE r.property_id = :p", p.id());
    }

    public List<ReviewView> forTeam() {
        return views("", null);
    }

    @Transactional
    public void reply(Property host, String reference, String reply) {
        Booking b = bookings.findByReference(reference).filter(x -> x.propertyId().equals(host.id()))
                .orElseThrow(() -> ApiException.notFound("Review"));
        int n = jdbc.sql("""
                UPDATE reviews SET host_reply = :reply, host_replied_at = now()
                WHERE booking_id = :b AND host_reply IS NULL
                """).param("reply", reply.trim()).param("b", b.id()).update();
        if (n == 0) {
            throw ApiException.badRequest("There is no review to reply to, or you already replied");
        }
    }

    @Transactional
    public void setHidden(String reference, boolean hidden) {
        Booking b = bookings.findByReference(reference).orElseThrow(() -> ApiException.notFound("Review"));
        if (jdbc.sql("UPDATE reviews SET hidden = :h WHERE booking_id = :b").param("h", hidden)
                .param("b", b.id()).update() == 0) {
            throw ApiException.notFound("Review");
        }
        recount(b.propertyId());
    }

    private void recount(UUID propertyId) {
        jdbc.sql("""
                UPDATE properties SET
                    rating_count = (SELECT count(*) FROM reviews WHERE property_id = :p AND NOT hidden),
                    rating_sum = (SELECT coalesce(sum(rating), 0) FROM reviews WHERE property_id = :p AND NOT hidden)
                WHERE id = :p
                """).param("p", propertyId).update();
    }

    private List<ReviewView> views(String where, UUID propertyId) {
        var q = jdbc.sql("""
                SELECT r.*, b.reference, p.name AS property_name FROM reviews r
                JOIN bookings b ON b.id = r.booking_id JOIN properties p ON p.id = r.property_id
                """ + where + " ORDER BY r.created_at DESC LIMIT 500");
        if (propertyId != null) {
            q = q.param("p", propertyId);
        }
        return q.query((rs, i) -> new ReviewView(rs.getString("reference"), rs.getString("guest_name"),
                rs.getInt("rating"), rs.getString("body"), rs.getString("host_reply"), rs.getBoolean("hidden"),
                rs.getObject("stayed_on", LocalDate.class), rs.getObject("created_at", OffsetDateTime.class),
                rs.getString("property_name"))).list();
    }

    private static Review map(ResultSet rs, int row) throws SQLException {
        return new Review(rs.getObject("booking_id", UUID.class), rs.getObject("property_id", UUID.class),
                rs.getObject("guest_id", UUID.class), rs.getString("guest_name"), rs.getInt("rating"),
                rs.getString("body"), rs.getString("host_reply"),
                rs.getObject("host_replied_at", OffsetDateTime.class), rs.getBoolean("hidden"),
                rs.getObject("stayed_on", LocalDate.class), rs.getObject("created_at", OffsetDateTime.class));
    }

    private static LocalDate today() {
        return LocalDate.now(LeadService.INDIA);
    }
}
