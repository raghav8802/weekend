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
