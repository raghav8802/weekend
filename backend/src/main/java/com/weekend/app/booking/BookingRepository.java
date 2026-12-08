package com.weekend.app.booking;

import com.weekend.app.booking.Booking.Slot;
import com.weekend.app.booking.Booking.Status;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class BookingRepository {

    private static final RowMapper<Booking> MAPPER = BookingRepository::map;

    private final JdbcClient jdbc;

    public BookingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Line(UUID addonId, String name, String unit, int unitPrice, int quantity, int amount) {
    }

    public void insert(Booking b, List<Line> lines) {
        jdbc.sql("""
                INSERT INTO bookings (id, reference, property_id, guest_id, guest_name, guest_phone, slot_type,
                    start_date, nights, guests, rent, addons_total, fee, fee_gst, total, addon_commission, status)
                VALUES (:id, :ref, :property, :guest, :guestName, :guestPhone, :slot, :start, :nights, :guests,
                    :rent, :addonsTotal, :fee, :feeGst, :total, :commission, :status)
                """)
                .param("id", b.id()).param("ref", b.reference()).param("property", b.propertyId())
                .param("guest", b.guestId()).param("guestName", b.guestName()).param("guestPhone", b.guestPhone())
                .param("slot", b.slotType().name()).param("start", b.startDate()).param("nights", b.nights())
                .param("guests", b.guests()).param("rent", b.rent()).param("addonsTotal", b.addonsTotal())
                .param("fee", b.fee()).param("feeGst", b.feeGst()).param("total", b.total())
                .param("commission", b.addonCommission()).param("status", b.status().name())
                .update();
        for (Line l : lines) {
            jdbc.sql("""
                    INSERT INTO booking_addons (booking_id, addon_id, name, unit, unit_price, quantity, amount)
                    VALUES (:b, :a, :name, :unit, :price, :qty, :amount)
                    """)
                    .param("b", b.id()).param("a", l.addonId()).param("name", l.name()).param("unit", l.unit())
                    .param("price", l.unitPrice()).param("qty", l.quantity()).param("amount", l.amount())
                    .update();
        }
    }

    public Optional<Booking> findByReference(String reference) {
        return jdbc.sql("SELECT * FROM bookings WHERE reference = :ref").param("ref", reference)
                .query(MAPPER).optional();
    }

    public Optional<Booking> findById(UUID id) {
        return jdbc.sql("SELECT * FROM bookings WHERE id = :id").param("id", id).query(MAPPER).optional();
    }

    public Booking lock(UUID id) {
        return jdbc.sql("SELECT * FROM bookings WHERE id = :id FOR UPDATE").param("id", id).query(MAPPER).single();
    }

    public List<Line> lines(UUID bookingId) {
        return jdbc.sql("SELECT * FROM booking_addons WHERE booking_id = :b ORDER BY amount DESC")
                .param("b", bookingId)
                .query((rs, i) -> new Line(rs.getObject("addon_id", UUID.class), rs.getString("name"),
                        rs.getString("unit"), rs.getInt("unit_price"), rs.getInt("quantity"), rs.getInt("amount")))
                .list();
    }

    /** Bookings that were paid (confirmed or later cancelled). Unpaid drafts are left out. */
    public List<Booking> forGuest(UUID guestId) {
        return jdbc.sql("""
                SELECT * FROM bookings WHERE guest_id = :g
                    AND (status <> 'PENDING_PAYMENT' OR created_at > now() - INTERVAL '1 day')
                ORDER BY created_at DESC
                """)
                .param("g", guestId).query(MAPPER).list();
    }

    public List<Booking> forProperty(UUID propertyId) {
        return jdbc.sql("""
                SELECT * FROM bookings WHERE property_id = :p AND status <> 'PENDING_PAYMENT'
                ORDER BY start_date DESC
                """)
                .param("p", propertyId).query(MAPPER).list();
    }

    /** Confirmed stays that start on this day (for reminders). */
    public List<Booking> confirmedStartingOn(java.time.LocalDate day) {
        return jdbc.sql("SELECT * FROM bookings WHERE status = 'CONFIRMED' AND start_date = :d")
                .param("d", day).query(MAPPER).list();
    }

    public List<Booking> recent(int limit) {
        return jdbc.sql("SELECT * FROM bookings WHERE status <> 'PENDING_PAYMENT' ORDER BY created_at DESC LIMIT :n")
                .param("n", limit).query(MAPPER).list();
    }

    public void confirm(UUID id, int payout) {
        jdbc.sql("""
                UPDATE bookings SET status = 'CONFIRMED', confirmed_at = now(), payout_amount = :payout,
                    payout_status = 'PENDING'
                WHERE id = :id
                """)
                .param("id", id).param("payout", payout).update();
    }

    public void cancel(UUID id, String by, String reason, int refund, int payout, int commission) {
        jdbc.sql("""
                UPDATE bookings SET status = 'CANCELLED', cancelled_by = :by, cancel_reason = :reason,
                    cancelled_at = now(), refund_amount = :refund, payout_amount = :payout,
                    addon_commission = :commission,
                    payout_status = CASE WHEN :payout > 0 THEN 'PENDING' ELSE 'NONE' END
                WHERE id = :id
                """)
                .param("id", id).param("by", by).param("reason", reason).param("refund", refund)
                .param("payout", payout).param("commission", commission).update();
    }

    public int markPayoutPaid(UUID id) {
        return jdbc.sql("""
                UPDATE bookings SET payout_status = 'PAID', payout_paid_at = now()
                WHERE id = :id AND payout_status = 'PENDING'
                """)
                .param("id", id).update();
    }

    private static Booking map(ResultSet rs, int row) throws SQLException {
        return new Booking(
                rs.getObject("id", UUID.class),
                rs.getString("reference"),
                rs.getObject("property_id", UUID.class),
                rs.getObject("guest_id", UUID.class),
                rs.getString("guest_name"),
                rs.getString("guest_phone"),
                Slot.valueOf(rs.getString("slot_type")),
                rs.getObject("start_date", LocalDate.class),
                rs.getInt("nights"),
                rs.getInt("guests"),
                rs.getInt("rent"),
                rs.getInt("addons_total"),
                rs.getInt("fee"),
                rs.getInt("fee_gst"),
                rs.getInt("total"),
                rs.getInt("addon_commission"),
                Status.valueOf(rs.getString("status")),
                rs.getString("cancelled_by"),
                rs.getString("cancel_reason"),
                rs.getInt("refund_amount"),
                rs.getInt("payout_amount"),
                rs.getString("payout_status"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("confirmed_at", OffsetDateTime.class),
                rs.getObject("cancelled_at", OffsetDateTime.class),
                rs.getObject("payout_paid_at", OffsetDateTime.class));
    }
}
