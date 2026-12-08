package com.weekend.app.invoice;

import com.weekend.app.booking.Booking;
import com.weekend.app.booking.BookingMessages;
import com.weekend.app.booking.BookingRepository;
import com.weekend.app.lead.LeadService;
import com.weekend.app.payment.Payment;
import com.weekend.app.payment.PaymentRepository;
import com.weekend.app.property.Property;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** The PDFs people download: tax invoices, booking receipts and host monthly statements. */
@Service
public class Documents {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final Pdfs pdfs;
    private final InvoiceService invoices;
    private final BookingRepository bookings;
    private final PaymentRepository payments;
    private final JdbcClient jdbc;

    public Documents(Pdfs pdfs, InvoiceService invoices, BookingRepository bookings, PaymentRepository payments,
                     JdbcClient jdbc) {
        this.pdfs = pdfs;
        this.invoices = invoices;
        this.bookings = bookings;
        this.payments = payments;
        this.jdbc = jdbc;
    }

    public byte[] invoice(Invoice inv) {
        return pdfs.build("Tax invoice", doc -> {
            pdfs.facts(doc, List.of(
                    new String[] {"Invoice number", inv.number()},
                    new String[] {"Date", date(inv.issuedAt())},
                    new String[] {"Billed to", inv.buyerName() + (inv.buyerPhone() == null ? "" : ", +" + inv.buyerPhone())}));
            pdfs.table(doc, new float[] {4, 1.2f, 1.5f}, new String[] {"Description", "SAC", "Amount"},
                    List.of(new String[] {inv.description(), inv.sacCode(), Pdfs.inr(inv.taxable())},
                            new String[] {"GST @ 18%", "", Pdfs.inr(inv.gst())}),
                    new String[] {"Total", "", Pdfs.inr(inv.total())});
            pdfs.text(doc, "Amount paid in full online. This is a computer-generated invoice and needs no signature.",
                    Pdfs.SMALL);
        });
    }

    /** Everything about one booking: the bill, payments, refunds, and our tax invoice for the fee. */
    public byte[] bookingReceipt(Booking b, Property p) {
        List<Payment> paid = payments.paidForBooking(b.id());
        return pdfs.build("Booking receipt", doc -> {
            pdfs.facts(doc, List.of(
                    new String[] {"Booking", b.reference() + " (" + b.status().name().toLowerCase().replace('_', ' ') + ")"},
                    new String[] {"Farmhouse", p.name() + ", " + p.area()},
                    new String[] {"Stay", BookingMessages.dates(b) + ", " + b.guests() + " guests"},
                    new String[] {"Guest", b.guestName() + ", +" + b.guestPhone()},
                    new String[] {"Booked on", date(b.createdAt())}));
            pdfs.heading(doc, "Bill");
            List<String[]> rows = new ArrayList<>();
            rows.add(new String[] {"Rent (paid to the host)", Pdfs.inr(b.rent())});
            for (var l : bookings.lines(b.id())) {
                rows.add(new String[] {l.name() + (l.quantity() > 1 ? " x " + l.quantity() : "")
                        + " (paid to the host)", Pdfs.inr(l.amount())});
            }
            rows.add(new String[] {"Protection fee", Pdfs.inr(b.fee())});
            rows.add(new String[] {"GST on the fee @ 18%", Pdfs.inr(b.feeGst())});
            if (b.deposit() > 0) {
                rows.add(new String[] {"Security deposit (refundable)", Pdfs.inr(b.deposit())});
            }
            pdfs.table(doc, new float[] {4, 1.5f}, new String[] {"Item", "Amount"}, rows,
                    new String[] {"Total", Pdfs.inr(b.total())});

            pdfs.heading(doc, "Payments");
            List<String[]> payRows = new ArrayList<>();
            for (Payment pay : paid.reversed()) {
                payRows.add(new String[] {date(pay.paidAt()) + "  " + pay.reference()
                        + ("BALANCE".equals(pay.detail()) ? " (balance)" : "ADVANCE".equals(pay.detail()) ? " (advance)" : ""),
                        Pdfs.inr(pay.amount())});
            }
            if (payRows.isEmpty()) {
                payRows.add(new String[] {"Nothing paid yet", ""});
            }
            pdfs.table(doc, new float[] {4, 1.5f}, new String[] {"Paid", "Amount"}, payRows,
                    new String[] {"Total paid", Pdfs.inr(b.amountPaid())});
            if (b.balanceDue() > 0 && b.status() == Booking.Status.CONFIRMED) {
                pdfs.text(doc, "Balance of " + Pdfs.inr(b.balanceDue()) + " due by " + DATE.format(b.balanceDueOn()) + ".",
                        Pdfs.BOLD);
            }
            if (b.refundAmount() > 0 || "RETURNED".equals(b.depositStatus()) || "KEPT".equals(b.depositStatus())) {
                pdfs.heading(doc, "Refunds");
                List<String[]> refunds = new ArrayList<>();
                if (b.refundAmount() > 0) {
                    refunds.add(new String[] {"Cancellation" + (b.cancelReason() == null ? "" : ": " + b.cancelReason()),
                            Pdfs.inr(b.refundAmount())});
                }
                if ("RETURNED".equals(b.depositStatus()) || "KEPT".equals(b.depositStatus())) {
                    refunds.add(new String[] {"Security deposit returned", Pdfs.inr(b.deposit() - b.depositKept())});
                }
                pdfs.table(doc, new float[] {4, 1.5f}, new String[] {"Refund", "Amount"}, refunds, null);
            }
            for (Payment pay : paid) {
                invoices.forPayment(pay.id()).ifPresent(inv -> pdfs.text(doc, "Tax invoice " + inv.number()
                        + " covers the protection fee (" + Pdfs.inr(inv.taxable()) + " + GST " + Pdfs.inr(inv.gst())
                        + "). Rent and add-ons are paid to the host and are not part of our invoice.", Pdfs.SMALL));
            }
        });
    }

    public record StatementLine(Booking booking, LocalDate endDate) {
    }

    /** One month for a host: stays that ended, payouts sent, and what we billed them. */
    public byte[] hostStatement(Property p, YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        OffsetDateTime fromTs = from.atStartOfDay(LeadService.INDIA).toOffsetDateTime();
        OffsetDateTime toTs = month.plusMonths(1).atDay(1).atStartOfDay(LeadService.INDIA).toOffsetDateTime();
        List<Booking> stays = bookings.forProperty(p.id()).stream()
                .filter(b -> (b.status() == Booking.Status.CONFIRMED && !b.endDate().isBefore(from)
                        && !b.endDate().isAfter(to))
                        || (b.status() == Booking.Status.CANCELLED && b.payoutAmount() > 0 && b.cancelledAt() != null
                        && !b.cancelledAt().isBefore(fromTs) && b.cancelledAt().isBefore(toTs)))
                .sorted((x, y) -> x.startDate().compareTo(y.startDate()))
                .toList();
        int paidOut = jdbc.sql("""
                SELECT coalesce(sum(payout_amount), 0) FROM bookings
                WHERE property_id = :p AND payout_status = 'PAID' AND payout_paid_at >= :f AND payout_paid_at < :t
                """).param("p", p.id()).param("f", fromTs).param("t", toTs).query(Integer.class).single();
        List<Invoice> billed = invoices.forHost(p.id()).stream()
                .filter(i -> !i.issuedAt().isBefore(fromTs) && i.issuedAt().isBefore(toTs)).toList();

        return pdfs.build("Monthly statement", doc -> {
            pdfs.facts(doc, List.of(
                    new String[] {"Farmhouse", p.name() + ", " + p.area()},
                    new String[] {"Host", p.hostName() + ", +" + p.hostPhone()},
                    new String[] {"Month", MONTH.format(month) + " (" + DATE.format(from) + " to " + DATE.format(to) + ")"}));
            pdfs.heading(doc, "Bookings");
            List<String[]> rows = new ArrayList<>();
            int stayTotal = 0;
            int cut = 0;
            int kept = 0;
            int payout = 0;
            for (Booking b : stays) {
                boolean cancelled = b.status() == Booking.Status.CANCELLED;
                int stay = cancelled ? b.payoutAmount() : b.stayAmount();
                rows.add(new String[] {b.reference() + "  " + BookingMessages.dates(b) + (cancelled ? "  cancelled" : ""),
                        Pdfs.inr(stay), b.addonCommission() > 0 ? "-" + Pdfs.inr(b.addonCommission()) : "",
                        b.depositKept() > 0 && "KEPT".equals(b.depositStatus()) ? Pdfs.inr(b.depositKept()) : "",
                        Pdfs.inr(b.payoutAmount()), b.payoutStatus().toLowerCase()});
                stayTotal += stay;
                cut += b.addonCommission();
                kept += "KEPT".equals(b.depositStatus()) ? b.depositKept() : 0;
                payout += b.payoutAmount();
            }
            if (rows.isEmpty()) {
                rows.add(new String[] {"No stays ended this month", "", "", "", "", ""});
            }
            pdfs.table(doc, new float[] {4, 1.4f, 1.3f, 1.3f, 1.4f, 1},
                    new String[] {"Booking", "Rent + add-ons", "Add-on fee", "Deposit kept", "Your payout", "Payout"},
                    rows, new String[] {"Total", Pdfs.inr(stayTotal), cut > 0 ? "-" + Pdfs.inr(cut) : "",
                            kept > 0 ? Pdfs.inr(kept) : "", Pdfs.inr(payout), ""});
            pdfs.text(doc, "Paid out to you during " + MONTH.format(month) + ": " + Pdfs.inr(paidOut), Pdfs.BOLD);

            pdfs.heading(doc, "Our invoices to you");
            List<String[]> inv = new ArrayList<>();
            for (Invoice i : billed) {
                inv.add(new String[] {i.number() + "  " + date(i.issuedAt()) + "  " + i.description(), Pdfs.inr(i.taxable()),
                        Pdfs.inr(i.gst()), Pdfs.inr(i.total())});
            }
            if (inv.isEmpty()) {
                inv.add(new String[] {"None this month", "", "", ""});
            }
            pdfs.table(doc, new float[] {4, 1.3f, 1.2f, 1.3f}, new String[] {"Invoice", "Amount", "GST", "Total"},
                    inv, null);
            pdfs.text(doc, "Rent and add-ons are your income from guests; we collect them for you and pass them on. "
                    + "Our charges are the add-on fee above and the invoices listed. Keep this statement for your "
                    + "accounts.", Pdfs.SMALL);
        });
    }

    private static String date(OffsetDateTime t) {
        return t == null ? "-" : DATE.format(t.atZoneSameInstant(LeadService.INDIA));
    }
}
