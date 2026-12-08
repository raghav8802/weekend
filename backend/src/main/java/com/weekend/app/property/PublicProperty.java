package com.weekend.app.property;

import java.util.List;

/** What guests see. Deliberately has no host phone, token, exact address or coordinates. */
public record PublicProperty(
        String slug,
        String name,
        String area,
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
        String hostFirstName,
        boolean verified,
        boolean featured,
        boolean demo,
        Double rating,
        int reviewCount) {

    public static PublicProperty from(Property p) {
        return new PublicProperty(p.slug(), p.name(), p.area(), p.description(), p.houseRules(),
                p.maxGuests(), p.bedrooms(), p.hasPool(), p.amenities(), p.photoUrls(),
                p.dayUsePriceMin(), p.dayUsePriceMax(), p.nightPriceMin(), p.nightPriceMax(),
                p.baseGuests(), p.extraGuestPrice(), p.instantBook(), p.securityDeposit(),
                p.hostFirstName(), p.verifiedAt() != null, p.isFeatured(), p.demo(), p.rating(), p.ratingCount());
    }
}
