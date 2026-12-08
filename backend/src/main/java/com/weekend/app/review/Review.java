package com.weekend.app.review;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public record Review(UUID bookingId, UUID propertyId, UUID guestId, String guestName, int rating, String body,
                     String hostReply, OffsetDateTime hostRepliedAt, boolean hidden, LocalDate stayedOn,
                     OffsetDateTime createdAt) {
}
