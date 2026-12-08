package com.weekend.app.property;

import com.weekend.app.common.ApiException;
import com.weekend.app.common.Phones;
import com.weekend.app.common.Tokens;
import com.weekend.app.config.AppProperties;
import com.weekend.app.lead.LeadService;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PropertyService {

    private final PropertyRepository properties;
    private final AppProperties props;

    public PropertyService(PropertyRepository properties, AppProperties props) {
        this.properties = properties;
        this.props = props;
    }

    public Property get(UUID id) {
        return properties.findById(id).orElseThrow(() -> ApiException.notFound("Farmhouse"));
    }

    /** New listings start PENDING: hidden until the team has visited and verified them. */
    @Transactional
    public Property create(PropertyForm form) {
        Property p = fromForm(UUID.randomUUID(), uniqueSlug(form.name(), form.area()), Tokens.hostToken(),
                PropertyStatus.PENDING, form);
        // The first farmhouses list free for a year; later ones need a paid plan to be shown.
        if (properties.countFounding() < props.pricing().foundingSlots()) {
            p = withPlan(p, Plan.FOUNDING, LocalDate.now(LeadService.INDIA).plusYears(1));
        }
        properties.insert(p);
        return get(p.id());
    }

    @Transactional
    public Property update(UUID id, PropertyForm form) {
        Property existing = get(id);
        properties.updateDetails(fromForm(id, existing.slug(), existing.hostToken(), existing.status(), form));
        // Plan, boost and demo flag are untouched by updateDetails.
        return get(id);
    }

    @Transactional
    public Property setStatus(UUID id, PropertyStatus status) {
        get(id);
        properties.updateStatus(id, status);
        return get(id);
    }

    /** Use when a host's page link was shared with the wrong person: the old link stops working. */
    @Transactional
    public Property rotateHostToken(UUID id) {
        get(id);
        properties.updateHostToken(id, Tokens.hostToken());
        return get(id);
    }

    /** Sets or extends a plan by hand, for example after a host pays offline. */
    @Transactional
    public Property setPlan(UUID id, Plan plan, LocalDate until) {
        get(id);
        properties.updatePlan(id, plan, until);
        return get(id);
    }

    static Property withPlan(Property p, Plan plan, LocalDate until) {
        return new Property(p.id(), p.slug(), p.name(), p.area(), p.address(), p.latitude(), p.longitude(),
                p.description(), p.houseRules(), p.maxGuests(), p.bedrooms(), p.hasPool(), p.amenities(),
                p.photoUrls(), p.dayUsePriceMin(), p.dayUsePriceMax(), p.nightPriceMin(), p.nightPriceMax(),
                p.baseGuests(), p.extraGuestPrice(), p.instantBook(), p.securityDeposit(),
                p.hostName(), p.hostPhone(), p.hostToken(), p.status(), p.verifiedAt(), p.createdAt(),
                p.updatedAt(), plan, until, p.boostedUntil(), p.demo(), p.ratingCount(), p.ratingSum());
    }

    String uniqueSlug(String name, String area) {
        String base = Tokens.slugify(name + " " + area);
        String slug = base;
        for (int i = 2; properties.slugExists(slug); i++) {
            slug = base + "-" + i;
        }
        return slug;
    }

    private static Property fromForm(UUID id, String slug, String token, PropertyStatus status, PropertyForm f) {
        String phone = Phones.normalizeIndianMobile(f.hostPhone())
                .orElseThrow(() -> ApiException.badRequest("Host phone must be a valid Indian mobile number"));
        return new Property(id, slug, f.name().trim(), f.area().trim(), f.address().trim(), f.latitude(),
                f.longitude(), nullToEmpty(f.description()), nullToEmpty(f.houseRules()), f.maxGuests(),
                f.bedrooms(), f.hasPool(), clean(f.amenities()), clean(f.photoUrls()), f.dayUsePriceMin(),
                f.dayUsePriceMax(), f.nightPriceMin(), f.nightPriceMax(), f.baseGuests(), f.extraGuestPrice(),
                f.instantBook() == null || f.instantBook(), f.securityDeposit(), f.hostName().trim(), phone, token,
                status, null, null, null, Plan.NONE, null, null, false, 0, 0);
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static List<String> clean(List<String> values) {
        return values == null ? List.of() : values.stream().map(String::trim).distinct().toList();
    }
}
