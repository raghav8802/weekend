package com.weekend.app.payment;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Payment(
        UUID id,
        String reference,
        Purpose purpose,
        int amount,
        int gst,
        Status status,
        int refunded,
        String provider,
        UUID guestId,
        UUID propertyId,
        UUID bookingId,
        String detail,
        OffsetDateTime createdAt,
        OffsetDateTime paidAt,
        String gatewayOrderId,
        String gatewayPaymentId) {

    public enum Purpose {
        BOOKING, CONTACT_PACK, PLANNER_PASS, SUBSCRIPTION, BOOST
    }

    public enum Status {
        CREATED, PAID, FAILED, REFUNDED, PARTLY_REFUNDED
    }
}
