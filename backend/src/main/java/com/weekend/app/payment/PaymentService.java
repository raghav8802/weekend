package com.weekend.app.payment;

import com.weekend.app.common.ApiException;
import com.weekend.app.config.AppProperties;
import com.weekend.app.payment.Payment.Purpose;
import com.weekend.app.payment.Payment.Status;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates payments and completes them. In demo mode a test checkout on the website completes the
 * payment; with a real gateway (Razorpay) its webhook would call {@link #complete} instead.
 */
@Service
public class PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository payments;
    private final AppProperties props;
    private final RazorpayClient razorpay;
    private final com.weekend.app.invoice.InvoiceService invoices;
    private final Map<Purpose, PaymentHandler> handlers = new EnumMap<>(Purpose.class);

    public PaymentService(PaymentRepository payments, AppProperties props, List<PaymentHandler> handlers,
                          RazorpayClient razorpay, com.weekend.app.invoice.InvoiceService invoices) {
        this.invoices = invoices;
        this.payments = payments;
        this.props = props;
        this.razorpay = razorpay;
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
        if (!props.demo().payments() && !razorpay.enabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Online payments are not available right now. Please try again later.");
        }
        return payments.create(purpose, amount, gst, guestId, propertyId, bookingId, detail,
                props.demo().payments() ? "DEMO" : "RAZORPAY");
    }

    /** What the website needs to open Razorpay Checkout for this payment. */
    public record GatewayOrder(String keyId, String orderId, long amountPaise, String currency, String description) {
    }

    /** Creates the Razorpay order the first time it is asked for; later calls reuse it. */
    @Transactional
    public GatewayOrder gatewayOrder(String reference) {
        Payment p = payments.findByReference(reference).orElseThrow(() -> ApiException.notFound("Payment"));
        if (!"RAZORPAY".equals(p.provider())) {
            throw ApiException.badRequest("This is a test payment");
        }
        if (p.status() != Status.CREATED) {
            throw ApiException.badRequest("This payment is already " + p.status().name().toLowerCase());
        }
        String orderId = p.gatewayOrderId();
        if (orderId == null) {
            orderId = razorpay.createOrder(p.amount(), p.reference(),
                    Map.of("reference", p.reference(), "purpose", p.purpose().name()));
            payments.setOrderId(p.id(), orderId);
        }
        return new GatewayOrder(razorpay.keyId(), orderId, p.amount() * 100L, "INR", describe(p));
    }

    /** Razorpay Checkout's success callback, checked by its signature before anything is credited. */
    @Transactional
    public PaymentView confirmCheckout(String reference, String orderId, String paymentId, String signature) {
        Payment p = payments.findByReference(reference).orElseThrow(() -> ApiException.notFound("Payment"));
        if (p.gatewayOrderId() == null || !p.gatewayOrderId().equals(orderId)
                || !razorpay.checkoutSignatureValid(orderId, paymentId, signature)) {
            throw ApiException.badRequest("We could not verify this payment. If money was taken, it will be "
                    + "confirmed or refunded automatically within a few minutes.");
        }
        payments.setGatewayPaymentId(p.id(), paymentId);
        return complete(reference, true);
    }

    /** A verified Razorpay webhook said the order was paid. */
    @Transactional
    public void gatewayPaid(String orderId, String paymentId) {
        payments.findByOrderId(orderId).ifPresentOrElse(p -> {
            payments.setGatewayPaymentId(p.id(), paymentId);
            complete(p.reference(), true);
        }, () -> log.warn("Webhook for an unknown Razorpay order {}", orderId));
    }

    /** Unpaid for too long: the payment fails and its booking's dates are released. */
    @Transactional
    public void expire(String reference) {
        complete(reference, false);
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
        if (success && p.status() == Status.FAILED) {
            // Money arrived after we gave up on the payment (e.g. a late UPI approval): give it all back.
            log.warn("Late payment {} received after expiry: refunding in full", p.reference());
            payments.markPaid(p.id());
            payments.refund(p.id(), p.amount());
            return view(reference);
        }
        if (p.status() != Status.CREATED) {
            // Already handled: a double click or a repeated webhook changes nothing.
            return PaymentView.of(p, props.demo().payments(), describe(p));
        }
        PaymentHandler handler = handlers.get(p.purpose());
        if (success) {
            payments.markPaid(p.id());
            handler.onPaid(p);
            // A tax invoice for our charges, unless the handler refunded the payment straight away.
            payments.findByReference(reference).filter(x -> x.status() == Status.PAID).ifPresent(invoices::issue);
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

    /** Refunds an amount spread over a booking's payments (advance and balance), newest first. */
    public void refundBooking(UUID bookingId, int amount) {
        int left = amount;
        for (Payment p : payments.paidForBooking(bookingId)) {
            if (left <= 0) {
                break;
            }
            int part = Math.min(left, p.amount() - p.refunded());
            refund(p, part);
            left -= part;
        }
    }

    private static String describe(Payment p) {
        return switch (p.purpose()) {
            case BOOKING -> "ADVANCE".equals(p.detail()) ? "Booking advance"
                    : "BALANCE".equals(p.detail()) ? "Booking balance" : "Protected booking";
            case CONTACT_PACK -> "10 more host contacts";
            case PLANNER_PASS -> "Planner pass: unlimited contacts for 30 days";
            case SUBSCRIPTION -> "YEARLY".equals(p.detail()) ? "Yearly listing plan" : "Monthly listing plan";
            case BOOST -> "Boost for " + p.detail() + ("1".equals(p.detail()) ? " week" : " weeks");
        };
    }
}
