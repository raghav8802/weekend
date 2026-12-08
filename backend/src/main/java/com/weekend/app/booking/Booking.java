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
        OffsetDateTime payoutPaidAt,
        OffsetDateTime requestExpiresAt,
        String guestNote,
        int deposit,
        String depositStatus,
        int depositKept,
        String depositClaim,
        String payPlan,
        int advanceAmount,
        LocalDate balanceDueOn,
        OffsetDateTime balancePaidAt,
        int amountPaid) {

    public enum Slot {
        DAY_USE, NIGHT
    }

    public enum Status {
        /** Waiting for the host to accept (request-to-book listings). */
        REQUESTED,
        /** The host said no, or didn't answer in time. */
        DECLINED,
        PENDING_PAYMENT, CONFIRMED, CANCELLED
    }

    /** Rent and add-ons: the money for the stay itself. */
    public int stayAmount() {
        return rent + addonsTotal;
    }

    public boolean partPayment() {
        return "PART".equals(payPlan);
    }

    /** What the guest still owes before the stay (part payment only). */
    public int balanceDue() {
        return partPayment() && balancePaidAt == null ? total - advanceAmount : 0;
    }

    /** Deposit money we are holding right now. */
    public int depositHeld() {
        return "HELD".equals(depositStatus) || "CLAIMED".equals(depositStatus) ? deposit : 0;
    }

    /** The deposit was paid (whatever happened to it since). */
    public int depositPaid() {
        return "NONE".equals(depositStatus) ? 0 : deposit;
    }

    /** Of what the guest paid, the part that was for the stay (not the fee, not the deposit). */
    public int stayPaid() {
        return Math.max(0, amountPaid - fee - feeGst - depositPaid());
    }

    /** Everything we still hold for this booking: all paid, less any deposit already returned or passed on. */
    public int refundable() {
        return amountPaid - depositPaid() + depositHeld();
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
