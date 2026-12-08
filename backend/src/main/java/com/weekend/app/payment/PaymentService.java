package com.weekend.app.payment;

import com.weekend.app.common.ApiException;
import com.weekend.app.config.AppProperties;
import com.weekend.app.payment.Payment.Purpose;
import com.weekend.app.payment.Payment.Status;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates payments and completes them. In demo mode a test checkout on the website completes the
 * payment; with a real gateway (Razorpay) its webhook would call {@link #complete} instead.
 */
@Service
public class PaymentService {

    private final PaymentRepository payments;
    private final AppProperties props;
    private final Map<Purpose, PaymentHandler> handlers = new EnumMap<>(Purpose.class);

    public PaymentService(PaymentRepository payments, AppProperties props, List<PaymentHandler> handlers) {
        this.payments = payments;
        this.props = props;
        handlers.forEach(h -> h.purposes().forEach(p -> this.handlers.put(p, h)));
    }

    public record PaymentView(String reference, Purpose purpose, int amount, int gst, Status status,
                              boolean demo, String description) {
        public static PaymentView of(Payment p, boolean demo, String description) {
            return new PaymentView(p.reference(), p.purpose(), p.amount(), p.gst(), p.status(), demo, description);
        }
    }

    /** GST included in a price that already contains it, e.g. ₹15 of ₹99 at 18%. */
    public int gstInside(int amount) {
        int gst = props.pricing().gstPercent();
        return amount - Math.round(amount * 100f / (100 + gst));
    }

    public Payment create(Purpose purpose, int amount, int gst, UUID guestId, UUID propertyId, UUID bookingId,
                          String detail) {
        return payments.create(purpose, amount, gst, guestId, propertyId, bookingId, detail,
                props.demo().payments() ? "DEMO" : "RAZORPAY");
    }

    public PaymentView view(String reference) {
        Payment p = payments.findByReference(reference).orElseThrow(() -> ApiException.notFound("Payment"));
        return PaymentView.of(p, props.demo().payments(), describe(p));
    }

    /** Test checkout only: pretend the gateway answered. */
    @Transactional
    public PaymentView demoComplete(String reference, boolean success) {
        if (!props.demo().payments()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Test payments are switched off");
        }
        return complete(reference, success);
    }

    @Transactional
    public PaymentView complete(String reference, boolean success) {
        Payment p = payments.findByReference(reference).orElseThrow(() -> ApiException.notFound("Payment"));
        if (p.status() != Status.CREATED) {
            // Already handled: a double click or a repeated webhook changes nothing.
            return PaymentView.of(p, props.demo().payments(), describe(p));
        }
        PaymentHandler handler = handlers.get(p.purpose());
        if (success) {
            payments.markPaid(p.id());
            handler.onPaid(p);
        } else {
            payments.markFailed(p.id());
            handler.onFailed(p);
        }
        return view(reference);
    }

    public void refund(Payment p, int amount) {
        if (amount > 0) {
            payments.refund(p.id(), amount);
        }
    }

    private static String describe(Payment p) {
        return switch (p.purpose()) {
            case BOOKING -> "Protected booking";
            case CONTACT_PACK -> "10 more host contacts";
            case PLANNER_PASS -> "Planner pass: unlimited contacts for 30 days";
            case SUBSCRIPTION -> "YEARLY".equals(p.detail()) ? "Yearly listing plan" : "Monthly listing plan";
            case BOOST -> "Boost for " + p.detail() + ("1".equals(p.detail()) ? " week" : " weeks");
        };
    }
}
