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
                    start_date, nights, guests, rent, addons_total, fee, fee_gst, total, addon_commission, status,
                    request_expires_at, guest_note, deposit, pay_plan, advance_amount, balance_due_on)
                VALUES (:id, :ref, :property, :guest, :guestName, :guestPhone, :slot, :start, :nights, :guests,
                    :rent, :addonsTotal, :fee, :feeGst, :total, :commission, :status,
                    :requestExpires, :note, :deposit, :plan, :advance, :balanceDue)
                """)
                .param("id", b.id()).param("ref", b.reference()).param("property", b.propertyId())
                .param("guest", b.guestId()).param("guestName", b.guestName()).param("guestPhone", b.guestPhone())
                .param("slot", b.slotType().name()).param("start", b.startDate()).param("nights", b.nights())
                .param("guests", b.guests()).param("rent", b.rent()).param("addonsTotal", b.addonsTotal())
                .param("fee", b.fee()).param("feeGst", b.feeGst()).param("total", b.total())
                .param("commission", b.addonCommission()).param("status", b.status().name())
                .param("requestExpires", b.requestExpiresAt()).param("note", b.guestNote())
                .param("deposit", b.deposit()).param("plan", b.payPlan()).param("advance", b.advanceAmount())
                .param("balanceDue", b.balanceDueOn())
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
                SELECT * FROM bookings WHERE property_id = :p AND (status <> 'PENDING_PAYMENT' OR approved_at IS NOT NULL)
                ORDER BY start_date DESC
                """)
                .param("p", propertyId).query(MAPPER).list();
    }

    /** Confirmed stays that start on this day (for reminders). */
    public List<Booking> confirmedStartingOn(java.time.LocalDate day) {
        return jdbc.sql("SELECT * FROM bookings WHERE status = 'CONFIRMED' AND start_date = :d")
                .param("d", day).query(MAPPER).list();
    }

    /**
     * The team's booking list, newest first. q matches the reference, guest name or number, or farmhouse name;
     * before is the createdAt of the last row already shown ("load more").
     */
    public List<Booking> forTeam(String q, String status, OffsetDateTime before, int limit) {
        return jdbc.sql("""
                SELECT b.* FROM bookings b JOIN properties p ON p.id = b.property_id
                WHERE b.status <> 'PENDING_PAYMENT'
                  AND (CAST(:status AS text) IS NULL OR b.status = :status)
                  AND (CAST(:before AS timestamptz) IS NULL OR b.created_at < :before)
                  AND (CAST(:q AS text) IS NULL OR b.reference ILIKE :q OR b.guest_name ILIKE :q
                       OR b.guest_phone LIKE :q OR p.name ILIKE :q)
                ORDER BY b.created_at DESC LIMIT :n
                """)
                .param("status", status == null || status.isBlank() ? null : status)
                .param("before", before)
                .param("q", like(q))
                .param("n", limit).query(MAPPER).list();
    }

    static String like(String q) {
        return q == null || q.isBlank() ? null : "%" + q.trim().replace("%", "").replace("_", "") + "%";
    }

    /** First payment arrived (in full, or the advance). */
    public void confirm(UUID id, int payout, int paid) {
        jdbc.sql("""
                UPDATE bookings SET status = 'CONFIRMED', confirmed_at = now(), payout_amount = :payout,
                    payout_status = 'PENDING', amount_paid = amount_paid + :paid,
                    deposit_status = CASE WHEN deposit > 0 AND pay_plan = 'FULL' THEN 'HELD' ELSE deposit_status END
                WHERE id = :id
                """)
                .param("id", id).param("payout", payout).param("paid", paid).update();
    }

    public void setPayPlanFull(UUID id) {
        jdbc.sql("UPDATE bookings SET pay_plan = 'FULL', advance_amount = 0, balance_due_on = NULL WHERE id = :id")
                .param("id", id).update();
    }

    public void balancePaid(UUID id, int paid) {
        jdbc.sql("""
                UPDATE bookings SET balance_paid_at = now(), amount_paid = amount_paid + :paid,
                    deposit_status = CASE WHEN deposit > 0 THEN 'HELD' ELSE deposit_status END
                WHERE id = :id
                """)
                .param("id", id).param("paid", paid).update();
    }

    public void setStatus(UUID id, Status status, String reason) {
        jdbc.sql("""
                UPDATE bookings SET status = :s, request_expires_at = NULL,
                    approved_at = CASE WHEN :s = 'PENDING_PAYMENT' THEN now() ELSE approved_at END,
                    cancel_reason = coalesce(:reason, cancel_reason),
                    cancelled_at = CASE WHEN :s = 'DECLINED' THEN now() ELSE cancelled_at END
                WHERE id = :id
                """)
                .param("id", id).param("s", status.name()).param("reason", reason).update();
    }

    public void depositUpdate(UUID id, String status, int kept, String claim, int payoutChange) {
        jdbc.sql("""
                UPDATE bookings SET deposit_status = :s, deposit_kept = :kept,
                    deposit_claim = coalesce(:claim, deposit_claim), payout_amount = payout_amount + :change,
                    payout_status = CASE WHEN payout_amount + :change > 0 AND payout_status = 'NONE' THEN 'PENDING'
                                         ELSE payout_status END
                WHERE id = :id
                """)
                .param("id", id).param("s", status).param("kept", kept).param("claim", claim)
                .param("change", payoutChange).update();
    }

    /** Requests the host hasn't answered in time. */
    public List<Booking> expiredRequests(OffsetDateTime now) {
        return jdbc.sql("SELECT * FROM bookings WHERE status = 'REQUESTED' AND request_expires_at < :now")
                .param("now", now).query(MAPPER).list();
    }

    /** Requests the host accepted but the guest never paid for. */
    public List<Booking> approvedUnpaidBefore(OffsetDateTime before) {
        return jdbc.sql("SELECT * FROM bookings WHERE status = 'PENDING_PAYMENT' AND approved_at < :t")
                .param("t", before).query(MAPPER).list();
    }

    /** Part-paid bookings whose balance is due on or before this day and not yet paid. */
    public List<Booking> balanceDueBy(LocalDate day) {
        return jdbc.sql("""
                SELECT * FROM bookings WHERE status = 'CONFIRMED' AND pay_plan = 'PART'
                    AND balance_paid_at IS NULL AND balance_due_on <= :d
                """).param("d", day).query(MAPPER).list();
    }

    /** Deposits still held for stays that ended before this day. */
    public List<Booking> depositsHeldEndedBefore(LocalDate day) {
        return jdbc.sql("""
                SELECT * FROM bookings WHERE status = 'CONFIRMED' AND deposit_status = 'HELD'
                    AND start_date + (CASE WHEN slot_type = 'NIGHT' THEN nights ELSE 1 END) < :d
                """).param("d", day).query(MAPPER).list();
    }

    /** Confirmed stays that ended on this day (for review requests). */
    public List<Booking> endedOn(LocalDate day) {
        return jdbc.sql("""
                SELECT * FROM bookings WHERE status = 'CONFIRMED'
                    AND start_date + (CASE WHEN slot_type = 'NIGHT' THEN nights ELSE 1 END) = :d
                """).param("d", day).query(MAPPER).list();
    }

    public void cancel(UUID id, String by, String reason, int refund, int payout, int commission) {
        jdbc.sql("""
                UPDATE bookings SET status = 'CANCELLED', cancelled_by = :by, cancel_reason = :reason,
                    cancelled_at = now(), refund_amount = :refund, payout_amount = :payout,
                    addon_commission = :commission, request_expires_at = NULL,
                    deposit_status = CASE WHEN deposit_status IN ('HELD', 'CLAIMED') THEN 'RETURNED'
                                          ELSE deposit_status END,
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
                rs.getObject("payout_paid_at", OffsetDateTime.class),
                rs.getObject("request_expires_at", OffsetDateTime.class),
                rs.getString("guest_note"),
                rs.getInt("deposit"),
                rs.getString("deposit_status"),
                rs.getInt("deposit_kept"),
                rs.getString("deposit_claim"),
                rs.getString("pay_plan"),
                rs.getInt("advance_amount"),
                rs.getObject("balance_due_on", LocalDate.class),
                rs.getObject("balance_paid_at", OffsetDateTime.class),
                rs.getInt("amount_paid"));
    }
}
