package com.weekend.app.booking;

import java.util.UUID;

/** An extra the guest can add to a protected booking: DJ, catering per plate, decoration... */
public record Addon(UUID id, UUID propertyId, String name, String description, int price, Unit unit, boolean active) {

    public enum Unit {
        /** One price for the booking. */
        FLAT,
        /** Price times the number of guests, e.g. catering per plate. */
        PER_GUEST
    }
}
