package com.weekend.app.property;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** A farmhouse listing as stored. Contains host contact details: never return it from public endpoints. */
public record Property(
        UUID id,
        String slug,
        String name,
        String area,
        String address,
        Double latitude,
        Double longitude,
        String description,
        String houseRules,
        int maxGuests,
        int bedrooms,
        boolean hasPool,
        List<String> amenities,
        List<String> photoUrls,
        Integer dayUsePriceMin,
        Integer dayUsePriceMax,
        Integer nightPriceMin,
        Integer nightPriceMax,
        Integer baseGuests,
        Integer extraGuestPrice,
        boolean instantBook,
        Integer securityDeposit,
        String hostName,
        String hostPhone,
        /** No longer used: hosts log in with their mobile number. Always null. */
        @com.fasterxml.jackson.annotation.JsonIgnore String hostToken,
        PropertyStatus status,
        OffsetDateTime verifiedAt,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        Plan plan,
        LocalDate planUntil,
        OffsetDateTime boostedUntil,
        boolean demo,
        int ratingCount,
        int ratingSum) {

    /** Guests see a farmhouse only when the team has verified it and its plan is active. */
    public boolean isListed(LocalDate today) {
        return status == PropertyStatus.LIVE && planUntil != null && !planUntil.isBefore(today);
    }

    public boolean isFeatured() {
        return boostedUntil != null && boostedUntil.isAfter(OffsetDateTime.now());
    }

    /** Weekend: Saturday or Sunday for day-use, Friday or Saturday for a night. */
    public static boolean isWeekend(java.time.LocalDate day, boolean night) {
        java.time.DayOfWeek d = day.getDayOfWeek();
        return night ? d == java.time.DayOfWeek.FRIDAY || d == java.time.DayOfWeek.SATURDAY
                : d == java.time.DayOfWeek.SATURDAY || d == java.time.DayOfWeek.SUNDAY;
    }

    /** Average stars to one decimal, or null before the first review. */
    public Double rating() {
        return ratingCount == 0 ? null : Math.round(ratingSum * 10.0 / ratingCount) / 10.0;
    }

    public String hostFirstName() {
        return hostName.trim().split("\\s+")[0];
    }
}
