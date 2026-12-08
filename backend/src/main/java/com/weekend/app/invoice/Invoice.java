package com.weekend.app.invoice;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A tax invoice for something we charged. Money in whole rupees; total = taxable + gst. */
public record Invoice(UUID id, String number, UUID paymentId, UUID guestId, UUID propertyId, String buyerName,
                      String buyerPhone, String description, String sacCode, int taxable, int gst, int total,
                      OffsetDateTime issuedAt) {
}
