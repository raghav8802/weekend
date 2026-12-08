package com.weekend.app.booking;

import com.weekend.app.notify.Message;
import com.weekend.app.notify.Notifier;
import com.weekend.app.property.Property;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.springframework.stereotype.Component;

/** Builds the WhatsApp/SMS messages for each step of a booking. */
@Component
public class BookingMessages {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

    private final Notifier notifier;

    public BookingMessages(Notifier notifier) {
        this.notifier = notifier;
    }

    public void confirmed(Booking b, Property p) {
        String key = "booking-confirmed:" + b.reference();
        notifier.send(Message.BOOKING_CONFIRMED_GUEST, b.guestPhone(), key + ":guest", false,
                first(b.guestName()), p.name(), dates(b), b.reference(), inr(b.total()),
                notifier.link("/bookings/" + b.reference()));
        notifier.send(Message.BOOKING_CONFIRMED_HOST, p.hostPhone(), key + ":host", p.demo(),
                p.hostFirstName(), p.name(), dates(b), b.guestName(), String.valueOf(b.guests()),
                inr(b.payoutAmount()), notifier.link("/host"));
        notifier.team(Message.BOOKING_TEAM_ALERT, key + ":team", b.reference(), p.name(), dates(b), inr(b.total()));
    }

    public void paymentFailed(Booking b, Property p, String paymentReference) {
        notifier.send(Message.PAYMENT_FAILED_GUEST, b.guestPhone(), "payment-failed:" + paymentReference, false,
                first(b.guestName()), p.name(), notifier.link("/bookings/" + b.reference()));
    }

    public void cancelled(Booking b, Property p, String reason, int refund) {
        String key = "booking-cancelled:" + b.reference();
        notifier.send(Message.BOOKING_CANCELLED_GUEST, b.guestPhone(), key + ":guest", false,
                first(b.guestName()), b.reference(), p.name(), inr(refund), reason);
        notifier.send(Message.BOOKING_CANCELLED_HOST, p.hostPhone(), key + ":host", p.demo(),
                p.hostFirstName(), b.reference(), p.name(), dates(b), reason);
        notifier.team(Message.BOOKING_TEAM_ALERT, key + ":team", b.reference() + " cancelled", p.name(), dates(b),
                "refund " + inr(refund));
    }

    public void payoutSent(Booking b, Property p) {
        notifier.send(Message.PAYOUT_SENT_HOST, p.hostPhone(), "payout:" + b.reference(), p.demo(),
                p.hostFirstName(), inr(b.payoutAmount()), b.reference());
    }

    public void reminders(Booking b, Property p) {
        String key = "reminder:" + b.reference();
        notifier.send(Message.STAY_REMINDER_GUEST, b.guestPhone(), key + ":guest", false,
                first(b.guestName()), p.name(), DAY.format(b.startDate()), p.hostFirstName(),
                p.demo() ? "-" : "+" + p.hostPhone(), notifier.link("/bookings/" + b.reference()));
        notifier.send(Message.STAY_REMINDER_HOST, p.hostPhone(), key + ":host", p.demo(),
                p.hostFirstName(), p.name(), DAY.format(b.startDate()), b.guestName(), "+" + b.guestPhone(),
                String.valueOf(b.guests()));
    }

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);

    private static String when(java.time.OffsetDateTime t) {
        return WHEN.format(t.atZoneSameInstant(com.weekend.app.lead.LeadService.INDIA));
    }

    public void requested(Booking b, Property p) {
        String key = "booking-request:" + b.reference();
        notifier.send(Message.BOOKING_REQUEST_HOST, p.hostPhone(), key + ":host", p.demo(),
                p.hostFirstName(), p.name(), dates(b), String.valueOf(b.guests()),
                inr(b.stayAmount() - b.addonCommission()), when(b.requestExpiresAt()), notifier.link("/host"));
        notifier.send(Message.BOOKING_REQUESTED_GUEST, b.guestPhone(), key + ":guest", false,
                first(b.guestName()), p.name(), dates(b), when(b.requestExpiresAt()));
    }

    public void approved(Booking b, Property p, java.time.OffsetDateTime payBy, int amount) {
        notifier.send(Message.BOOKING_APPROVED_GUEST, b.guestPhone(), "booking-approved:" + b.reference(), false,
                first(b.guestName()), p.name(), dates(b), inr(amount), when(payBy),
                notifier.link("/bookings/" + b.reference()));
    }

    public void declined(Booking b, Property p, String reason) {
        notifier.send(Message.BOOKING_DECLINED_GUEST, b.guestPhone(), "booking-declined:" + b.reference(), false,
                first(b.guestName()), p.name(), dates(b), reason, notifier.link("/"));
    }

    public void balanceDue(Booking b, Property p, String when) {
        notifier.send(Message.BALANCE_DUE_GUEST, b.guestPhone(), "balance-due:" + b.reference() + ":" + when, false,
                first(b.guestName()), inr(b.balanceDue()), p.name(), DAY.format(b.balanceDueOn()),
                notifier.link("/bookings/" + b.reference()));
    }

    public void depositReturned(Booking b, int amount) {
        notifier.send(Message.DEPOSIT_RETURNED_GUEST, b.guestPhone(), "deposit-returned:" + b.reference(), false,
                first(b.guestName()), inr(amount), b.reference());
    }

    public void depositClaimed(Booking b, Property p, int amount, String reason) {
        notifier.team(Message.DEPOSIT_CLAIM_TEAM, "deposit-claim:" + b.reference(), p.hostFirstName(), b.reference(),
                p.name(), inr(amount), reason);
    }

    public void reviewRequest(Booking b, Property p) {
        notifier.send(Message.REVIEW_REQUEST_GUEST, b.guestPhone(), "review-request:" + b.reference(), false,
                first(b.guestName()), p.name(), notifier.link("/bookings/" + b.reference() + "#review"));
    }

    public static String dates(Booking b) {
        if (b.slotType() == Booking.Slot.DAY_USE) {
            return DAY.format(b.startDate()) + " (day-use)";
        }
        LocalDate out = b.endDate();
        return DAY.format(b.startDate()) + " to " + DAY.format(out) + " (" + b.nights()
                + (b.nights() == 1 ? " night)" : " nights)");
    }

    public static String inr(int amount) {
        return "Rs " + NumberFormat.getIntegerInstance(Locale.of("en", "IN")).format(amount);
    }

    static String first(String name) {
        return name == null || name.isBlank() ? "there" : name.trim().split("\\s+")[0];
    }
}
