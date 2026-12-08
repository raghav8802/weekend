package com.weekend.app.booking;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** A booking paid on the platform, with the protection guarantee. Money in whole rupees. */
public record Booking(
        UUID id,
        String reference,
        UUID propertyId,
        UUID guestId,
        String guestName,
        String guestPhone,
        Slot slotType,
        LocalDate startDate,
        int nights,
        int guests,
        int rent,
        int addonsTotal,
        int fee,
        int feeGst,
        int total,
        int addonCommission,
        Status status,
        String cancelledBy,
        String cancelReason,
        int refundAmount,
        int payoutAmount,
        String payoutStatus,
        OffsetDateTime createdAt,
        OffsetDateTime confirmedAt,
        OffsetDateTime cancelledAt,
        OffsetDateTime payoutPaidAt) {

    public enum Slot {
        DAY_USE, NIGHT
    }

    public enum Status {
        PENDING_PAYMENT, CONFIRMED, CANCELLED
    }

    /** The day after the stay: day-use and one night both end the next day. */
    public LocalDate endDate() {
        return startDate.plusDays(slotType == Slot.NIGHT ? nights : 1);
    }

    /** Rent per day or night. */
    public int units() {
        return slotType == Slot.NIGHT ? nights : 1;
    }
}
