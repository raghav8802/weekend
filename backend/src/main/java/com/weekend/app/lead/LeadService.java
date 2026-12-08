package com.weekend.app.lead;

import com.weekend.app.auth.Guest;
import com.weekend.app.auth.GuestRepository;
import com.weekend.app.availability.AvailabilityRepository;
import com.weekend.app.common.ApiException;
import com.weekend.app.common.Tokens;
import com.weekend.app.config.AppProperties;
import com.weekend.app.lead.Lead.Channel;
import com.weekend.app.lead.Lead.LeadStatus;
import com.weekend.app.lead.Lead.SlotType;
import com.weekend.app.lead.LeadRepository.FreeUsage;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Contacting a host. Every logged-in guest gets 10 free contacts in any 30 days; contacting the same
 * farmhouse again within 30 days is free. After that a ₹99 pack gives 10 more, or a planner pass
 * gives unlimited contacts for 30 days.
 */
@Service
public class LeadService {

    public static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int MAX_DAYS_AHEAD = 365;

    private final PropertyRepository properties;
    private final LeadRepository leads;
    private final GuestRepository guests;
    private final AvailabilityRepository availability;
    private final LeadRateLimiter rateLimiter;
    private final AppProperties props;
    private final Clock clock;

    private final com.weekend.app.notify.Notifier notifier;

    public LeadService(PropertyRepository properties, LeadRepository leads, GuestRepository guests,
                       AvailabilityRepository availability, LeadRateLimiter rateLimiter, AppProperties props,
                       com.weekend.app.notify.Notifier notifier) {
        this.properties = properties;
        this.leads = leads;
        this.guests = guests;
        this.availability = availability;
        this.rateLimiter = rateLimiter;
        this.props = props;
        this.notifier = notifier;
        this.clock = Clock.system(INDIA);
    }

    /** contactUrl is null for sample listings: they never open a real chat. */
    public record LeadResponse(String reference, String contactUrl, String message, String hostPhone, boolean demo,
                               String charge, Allowance allowance) {
    }

    /** What the guest has left. nextFreeOn: when a free contact comes back, if all are used. */
    public record Allowance(int freeLimit, int freeUsed, int credits, OffsetDateTime passUntil,
                            OffsetDateTime nextFreeOn, int packSize, int packPrice, int passPrice) {
    }

    public Allowance allowance(UUID guestId) {
        Guest g = guests.findById(guestId).orElseThrow();
        FreeUsage usage = leads.freeUsage(guestId);
        int limit = props.pricing().freeContactsPerMonth();
        OffsetDateTime next = usage.used() >= limit && usage.oldest() != null ? usage.oldest().plusDays(30) : null;
        return new Allowance(limit, Math.min(usage.used(), limit), g.contactCredits(),
                g.hasPlannerPass() ? g.unlimitedUntil() : null, next, props.pricing().contactPackSize(),
                props.pricing().contactPackPrice(), props.pricing().plannerPassPrice());
    }

    /** Logs the enquiry, uses up a contact, then hands the guest a WhatsApp or call link to the host. */
    @Transactional
    public LeadResponse create(String slug, LeadRequest req, String clientKey, Guest who) {
        LocalDate today = LocalDate.now(clock);
        Property p = properties.findBySlug(slug)
                .filter(x -> x.isListed(today))
                .orElseThrow(() -> ApiException.notFound("Farmhouse"));

        if (req.eventDate().isBefore(today) || req.eventDate().isAfter(today.plusDays(MAX_DAYS_AHEAD))) {
            throw ApiException.badRequest("Choose a date between today and one year from now");
        }
        if (req.guests() > p.maxGuests()) {
            throw ApiException.badRequest("This farmhouse allows up to " + p.maxGuests() + " guests");
        }
        int nights = req.slotType() == SlotType.NIGHT ? req.nightsOrDefault() : 1;
        if (availability.overlaps(p.id(), req.eventDate(), req.eventDate().plusDays(nights))) {
            throw ApiException.conflict("The host has marked these dates as booked. Try another date.");
        }
        Guest guest = guests.lock(who.id());
        // Out of contacts is answered before the rate limit, so it doesn't use up a slot.
        // If the rate limit then refuses, the transaction rolls back any credit just used.
        String charge = charge(guest, p);
        if (!rateLimiter.tryAcquire(clientKey)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS,
                    "Too many enquiries from this connection. Please try again in an hour.");
        }

        Lead lead = new Lead(UUID.randomUUID(), p.id(), Tokens.leadReference(),
                req.guestName().trim(), req.eventDate(), nights, req.guests(), req.slotType(), req.channel(),
                LeadStatus.NEW, null);
        leads.insert(lead, guest.id(), charge);
        if (guest.name() == null || guest.name().isBlank()) {
            guests.updateName(guest.id(), lead.guestName());
        }

        if (!"REPEAT".equals(charge)) {
            String first = lead.guestName().split("\\s+")[0];
            notifier.send(com.weekend.app.notify.Message.NEW_ENQUIRY_HOST, p.hostPhone(), "enquiry:" + lead.reference(),
                    p.demo(), p.hostFirstName(), first,
                    lead.eventDate() == null ? "dates not fixed" : lead.eventDate().toString(),
                    String.valueOf(lead.guests()), lead.reference());
        }

        String message = ContactLinks.message(props.brandName(), p.hostFirstName(), p.name(), lead);
        String url = p.demo() ? null
                : req.channel() == Channel.WHATSAPP ? ContactLinks.whatsapp(p.hostPhone(), message)
                : ContactLinks.tel(p.hostPhone());
        return new LeadResponse(lead.reference(), url, message, p.demo() ? null : p.hostPhone(), p.demo(), charge,
                allowance(guest.id()));
    }

    private String charge(Guest guest, Property p) {
        if (leads.contactedRecently(guest.id(), p.id())) {
            return "REPEAT";
        }
        if (guest.hasPlannerPass()) {
            return "PASS";
        }
        if (leads.freeUsage(guest.id()).used() < props.pricing().freeContactsPerMonth()) {
            return "FREE";
        }
        if (guests.useCredit(guest.id())) {
            return "CREDIT";
        }
        throw new ApiException(HttpStatus.PAYMENT_REQUIRED, "You have used your "
                + props.pricing().freeContactsPerMonth() + " free contacts for this month. Get "
                + props.pricing().contactPackSize() + " more for ₹" + props.pricing().contactPackPrice() + ".");
    }
}
