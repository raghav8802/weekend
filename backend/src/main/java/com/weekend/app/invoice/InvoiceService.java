package com.weekend.app.invoice;

import com.weekend.app.auth.GuestRepository;
import com.weekend.app.booking.Booking;
import com.weekend.app.booking.BookingRepository;
import com.weekend.app.lead.LeadService;
import com.weekend.app.payment.Payment;
import com.weekend.app.property.PropertyRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Issues a tax invoice for each payment that includes our own charges, in the same transaction as the payment,
 * numbered in one unbroken series per financial year. The host's rent and add-ons are not our supply, so a
 * booking's invoice covers only the protection fee.
 */
@Service
public class InvoiceService {

    /** SAC codes. Confirm with your accountant before filing. */
    static final String SAC_PLATFORM = "998599";
    static final String SAC_ADVERTISING = "998365";

    private final JdbcClient jdbc;
    private final BookingRepository bookings;
    private final GuestRepository guests;
    private final PropertyRepository properties;
    private final String prefix;

    public InvoiceService(JdbcClient jdbc, BookingRepository bookings, GuestRepository guests,
                          PropertyRepository properties, @Value("${app.invoice-prefix:WKD}") String prefix) {
        this.jdbc = jdbc;
        this.bookings = bookings;
        this.guests = guests;
        this.properties = properties;
        this.prefix = prefix;
    }

    /** Called when a payment succeeds. Payments with no GST in them (a booking balance) get no invoice. */
    public Optional<Invoice> issue(Payment p) {
        if (p.gst() <= 0) {
            return Optional.empty();
        }
        int taxable;
        String description;
        String sac = SAC_PLATFORM;
        switch (p.purpose()) {
            case BOOKING -> {
                Booking b = bookings.findById(p.bookingId()).orElseThrow();
                taxable = b.fee();
                description = "Booking protection fee, booking " + b.reference();
            }
            case CONTACT_PACK -> {
                taxable = p.amount() - p.gst();
                description = "Pack of host contacts";
            }
            case PLANNER_PASS -> {
                taxable = p.amount() - p.gst();
                description = "Planner pass, 30 days";
            }
            case SUBSCRIPTION -> {
                taxable = p.amount() - p.gst();
                description = ("YEARLY".equals(p.detail()) ? "Yearly" : "Monthly") + " listing plan";
            }
            case BOOST -> {
                taxable = p.amount() - p.gst();
                description = "Featured listing boost, " + p.detail() + " week(s)";
                sac = SAC_ADVERTISING;
            }
            default -> throw new IllegalStateException();
        }
        String name;
        String phone;
        if (p.guestId() != null) {
            var g = guests.findById(p.guestId()).orElse(null);
            name = g == null || g.name() == null || g.name().isBlank() ? "Guest" : g.name();
            phone = g == null ? null : g.phone();
            if (p.purpose() == Payment.Purpose.BOOKING) {
                name = bookings.findById(p.bookingId()).map(Booking::guestName).orElse(name);
            }
        } else {
            var prop = properties.findById(p.propertyId()).orElseThrow();
            name = prop.hostName() + " (" + prop.name() + ")";
            phone = prop.hostPhone();
        }
        String number = nextNumber(LocalDate.now(LeadService.INDIA));
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO invoices (id, number, payment_id, guest_id, property_id, buyer_name, buyer_phone,
                    description, sac_code, taxable, gst, total)
                VALUES (:id, :number, :payment, :guest, :property, :name, :phone, :description, :sac, :taxable,
                    :gst, :total)
                ON CONFLICT (payment_id) DO NOTHING
                """)
                .param("id", id).param("number", number).param("payment", p.id()).param("guest", p.guestId())
                .param("property", p.propertyId()).param("name", clip(name, 150)).param("phone", phone)
                .param("description", clip(description, 200)).param("sac", sac).param("taxable", taxable)
                .param("gst", p.gst()).param("total", taxable + p.gst())
                .update();
        return forPayment(p.id());
    }

    /** e.g. WKD/26-27/000123. The counter row is locked until the transaction ends, so numbers never repeat. */
    String nextNumber(LocalDate day) {
        int start = day.getMonthValue() >= 4 ? day.getYear() : day.getYear() - 1;
        String fy = String.format("%02d-%02d", start % 100, (start + 1) % 100);
        int n = jdbc.sql("""
                INSERT INTO invoice_counters (financial_year, last_number) VALUES (:fy, 1)
                ON CONFLICT (financial_year) DO UPDATE SET last_number = invoice_counters.last_number + 1
                RETURNING last_number
                """).param("fy", fy).query(Integer.class).single();
        return prefix + "/" + fy + "/" + String.format("%06d", n);
    }

    public Optional<Invoice> forPayment(UUID paymentId) {
        return jdbc.sql("SELECT * FROM invoices WHERE payment_id = :p").param("p", paymentId)
                .query(InvoiceService::map).optional();
    }

    public Optional<Invoice> byId(UUID id) {
        return jdbc.sql("SELECT * FROM invoices WHERE id = :id").param("id", id).query(InvoiceService::map).optional();
    }

    public Optional<Invoice> byNumber(String number) {
        return jdbc.sql("SELECT * FROM invoices WHERE number = :n").param("n", number)
                .query(InvoiceService::map).optional();
    }

    public List<Invoice> forGuest(UUID guestId) {
        return jdbc.sql("SELECT * FROM invoices WHERE guest_id = :g ORDER BY issued_at DESC LIMIT 200")
                .param("g", guestId).query(InvoiceService::map).list();
    }

    /** Invoices billed to a host for their plans and boosts. */
    public List<Invoice> forHost(UUID propertyId) {
        return jdbc.sql("""
                SELECT * FROM invoices WHERE property_id = :p AND guest_id IS NULL ORDER BY issued_at DESC LIMIT 200
                """).param("p", propertyId).query(InvoiceService::map).list();
    }

    public List<Invoice> forMonth(YearMonth month) {
        OffsetDateTime from = month.atDay(1).atStartOfDay(LeadService.INDIA).toOffsetDateTime();
        OffsetDateTime to = month.plusMonths(1).atDay(1).atStartOfDay(LeadService.INDIA).toOffsetDateTime();
        return jdbc.sql("SELECT * FROM invoices WHERE issued_at >= :f AND issued_at < :t ORDER BY number")
                .param("f", from).param("t", to).query(InvoiceService::map).list();
    }

    private static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static Invoice map(ResultSet rs, int row) throws SQLException {
        return new Invoice(rs.getObject("id", UUID.class), rs.getString("number"),
                rs.getObject("payment_id", UUID.class), rs.getObject("guest_id", UUID.class),
                rs.getObject("property_id", UUID.class), rs.getString("buyer_name"), rs.getString("buyer_phone"),
                rs.getString("description"), rs.getString("sac_code"), rs.getInt("taxable"), rs.getInt("gst"),
                rs.getInt("total"), rs.getObject("issued_at", OffsetDateTime.class));
    }
}
