package com.weekend.app.payment;

import java.util.Set;

/** Gives the buyer what they paid for, once a payment succeeds. One handler per kind of purchase. */
public interface PaymentHandler {

    Set<Payment.Purpose> purposes();

    void onPaid(Payment payment);

    /** Called when the payment failed or was abandoned. */
    default void onFailed(Payment payment) {
    }
}
