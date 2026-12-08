package com.weekend.app.payment;

import com.weekend.app.common.Tokens;
import com.weekend.app.payment.Payment.Purpose;
import com.weekend.app.payment.Payment.Status;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentRepository {

    private static final RowMapper<Payment> MAPPER = PaymentRepository::map;

    private final JdbcClient jdbc;

    public PaymentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Payment create(Purpose purpose, int amount, int gst, UUID guestId, UUID propertyId, UUID bookingId,
                          String detail, String provider) {
        return jdbc.sql("""
                INSERT INTO payments (id, reference, purpose, amount, gst, guest_id, property_id, booking_id, detail,
                    provider)
                VALUES (:id, :ref, :purpose, :amount, :gst, :guest, :property, :booking, :detail, :provider)
                RETURNING *
                """)
                .param("id", UUID.randomUUID())
                .param("ref", Tokens.paymentReference())
                .param("purpose", purpose.name())
                .param("amount", amount)
                .param("gst", gst)
                .param("guest", guestId)
                .param("property", propertyId)
                .param("booking", bookingId)
                .param("detail", detail)
                .param("provider", provider)
                .query(MAPPER).single();
    }

    public Optional<Payment> findByReference(String reference) {
        return jdbc.sql("SELECT * FROM payments WHERE reference = :ref FOR UPDATE")
                .param("ref", reference).query(MAPPER).optional();
    }

    public Optional<Payment> findByOrderId(String orderId) {
        return jdbc.sql("SELECT * FROM payments WHERE gateway_order_id = :o FOR UPDATE")
                .param("o", orderId).query(MAPPER).optional();
    }

    public void setOrderId(UUID id, String orderId) {
        jdbc.sql("UPDATE payments SET gateway_order_id = :o WHERE id = :id").param("o", orderId).param("id", id)
                .update();
    }

    public void setGatewayPaymentId(UUID id, String paymentId) {
        jdbc.sql("UPDATE payments SET gateway_payment_id = coalesce(gateway_payment_id, :g) WHERE id = :id")
                .param("g", paymentId).param("id", id).update();
    }

    /** Unpaid payments started before this moment, for expiry. */
    public List<Payment> unpaidBefore(OffsetDateTime before, int limit) {
        return jdbc.sql("SELECT * FROM payments WHERE status = 'CREATED' AND created_at < :t ORDER BY created_at LIMIT :n")
                .param("t", before).param("n", limit).query(MAPPER).list();
    }

    /** Every payment that took money for this booking (advance and balance), newest first. */
    public List<Payment> paidForBooking(UUID bookingId) {
        return jdbc.sql("""
                SELECT * FROM payments WHERE booking_id = :id AND status IN ('PAID', 'PARTLY_REFUNDED')
                ORDER BY paid_at DESC
                """)
                .param("id", bookingId).query(MAPPER).list();
    }

    public Optional<Payment> findPaidForBooking(UUID bookingId) {
        return jdbc.sql("""
                SELECT * FROM payments WHERE booking_id = :id AND status IN ('PAID', 'PARTLY_REFUNDED', 'REFUNDED')
                ORDER BY paid_at DESC LIMIT 1
                """)
                .param("id", bookingId).query(MAPPER).optional();
    }

    public void markPaid(UUID id) {
        jdbc.sql("UPDATE payments SET status = 'PAID', paid_at = now() WHERE id = :id").param("id", id).update();
    }

    public void markFailed(UUID id) {
        jdbc.sql("UPDATE payments SET status = 'FAILED' WHERE id = :id").param("id", id).update();
    }

    /** Records a refund of part or all of a paid amount and queues it for the gateway. */
    public void refund(UUID id, int amount) {
        jdbc.sql("""
                INSERT INTO refunds (id, payment_id, amount)
                SELECT :rid, id, least(:amount, amount - refunded) FROM payments WHERE id = :id AND amount > refunded
                """)
                .param("rid", UUID.randomUUID()).param("id", id).param("amount", amount).update();
        jdbc.sql("""
                UPDATE payments SET refunded = least(amount, refunded + :amount),
                    status = CASE WHEN refunded + :amount >= amount THEN 'REFUNDED' ELSE 'PARTLY_REFUNDED' END
                WHERE id = :id
                """)
                .param("amount", amount).param("id", id).update();
    }

    public List<Payment> recent(int limit) {
        return jdbc.sql("SELECT * FROM payments WHERE status <> 'CREATED' ORDER BY created_at DESC LIMIT :limit")
                .param("limit", limit).query(MAPPER).list();
    }

    public List<Payment> forProperty(UUID propertyId, List<Purpose> purposes) {
        return jdbc.sql("""
                SELECT * FROM payments WHERE property_id = :id AND purpose IN (:purposes) AND status = 'PAID'
                ORDER BY paid_at DESC
                """)
                .param("id", propertyId).param("purposes", purposes.stream().map(Enum::name).toList())
                .query(MAPPER).list();
    }

    private static Payment map(ResultSet rs, int row) throws SQLException {
        return new Payment(
                rs.getObject("id", UUID.class),
                rs.getString("reference"),
                Purpose.valueOf(rs.getString("purpose")),
                rs.getInt("amount"),
                rs.getInt("gst"),
                Status.valueOf(rs.getString("status")),
                rs.getInt("refunded"),
                rs.getString("provider"),
                rs.getObject("guest_id", UUID.class),
                rs.getObject("property_id", UUID.class),
                rs.getObject("booking_id", UUID.class),
                rs.getString("detail"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("paid_at", OffsetDateTime.class),
                rs.getString("gateway_order_id"),
                rs.getString("gateway_payment_id"));
    }
}
