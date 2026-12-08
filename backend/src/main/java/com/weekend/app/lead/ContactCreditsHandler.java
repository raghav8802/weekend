package com.weekend.app.lead;

import com.weekend.app.auth.Guest;
import com.weekend.app.auth.GuestRepository;
import com.weekend.app.config.AppProperties;
import com.weekend.app.payment.Payment;
import com.weekend.app.payment.Payment.Purpose;
import com.weekend.app.payment.PaymentHandler;
import java.time.OffsetDateTime;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Adds contacts after a ₹99 pack, or unlimited contacts for 30 days after a planner pass. */
@Component
public class ContactCreditsHandler implements PaymentHandler {

    private final GuestRepository guests;
    private final AppProperties props;

    public ContactCreditsHandler(GuestRepository guests, AppProperties props) {
        this.guests = guests;
        this.props = props;
    }

    @Override
    public Set<Purpose> purposes() {
        return Set.of(Purpose.CONTACT_PACK, Purpose.PLANNER_PASS);
    }

    @Override
    public void onPaid(Payment payment) {
        if (payment.purpose() == Purpose.CONTACT_PACK) {
            guests.addCredits(payment.guestId(), props.pricing().contactPackSize());
            return;
        }
        Guest g = guests.lock(payment.guestId());
        OffsetDateTime from = g.hasPlannerPass() ? g.unlimitedUntil() : OffsetDateTime.now();
        guests.setUnlimitedUntil(g.id(), from.plusDays(30));
    }
}
