package com.weekend.app.auth;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A guest account, identified by a verified mobile number. */
public record Guest(UUID id, String phone, String name, int contactCredits, OffsetDateTime unlimitedUntil,
                    OffsetDateTime createdAt) {

    public boolean hasPlannerPass() {
        return unlimitedUntil != null && unlimitedUntil.isAfter(OffsetDateTime.now());
    }
}
