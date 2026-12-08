package com.weekend.app.host;

import com.weekend.app.lead.LeadService;
import com.weekend.app.payment.Payment;
import com.weekend.app.payment.Payment.Purpose;
import com.weekend.app.payment.PaymentHandler;
import com.weekend.app.property.Plan;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Extends a listing plan or a boost once the host has paid. Time left on the old one is kept. */
@Component
public class HostBillingHandler implements PaymentHandler {

    private final PropertyRepository properties;

    public HostBillingHandler(PropertyRepository properties) {
        this.properties = properties;
    }

    @Override
    public Set<Purpose> purposes() {
        return Set.of(Purpose.SUBSCRIPTION, Purpose.BOOST);
    }

    @Override
    public void onPaid(Payment payment) {
        Property p = properties.findById(payment.propertyId()).orElseThrow();
        if (payment.purpose() == Purpose.SUBSCRIPTION) {
            Plan plan = Plan.valueOf(payment.detail());
            LocalDate today = LocalDate.now(LeadService.INDIA);
            LocalDate from = p.planUntil() != null && p.planUntil().isAfter(today) ? p.planUntil() : today;
            properties.updatePlan(p.id(), plan, plan == Plan.YEARLY ? from.plusYears(1) : from.plusMonths(1));
        } else {
            int weeks = Integer.parseInt(payment.detail());
            OffsetDateTime from = p.isFeatured() ? p.boostedUntil() : OffsetDateTime.now();
            properties.updateBoost(p.id(), from.plusWeeks(weeks));
        }
    }
}
