package com.weekend.app.staff;

import java.time.OffsetDateTime;

/** A team member. Owners listed in OWNER_PHONES count as active owners even without a row. */
public record Staff(String phone, String name, Role role, boolean active, OffsetDateTime createdAt,
                    String createdBy) {

    public enum Role {
        /** Everything, including the team list and the audit log. */
        OWNER,
        /** Day-to-day work: listings, bookings, refunds, payouts. */
        MANAGER,
        /** Looks at everything; answers host sign-ups and hides reviews. Can't move money or edit listings. */
        SUPPORT
    }
}
