package com.weekend.app.host;

import com.weekend.app.availability.AvailabilityBlock;
import com.weekend.app.booking.Addon;
import com.weekend.app.booking.AddonRepository;
import com.weekend.app.booking.BookingService;
import com.weekend.app.booking.BookingService.BookingView;
import com.weekend.app.config.AppProperties;
import com.weekend.app.payment.Payment;
import com.weekend.app.payment.Payment.Purpose;
import com.weekend.app.payment.PaymentRepository;
import com.weekend.app.payment.PaymentService;
import com.weekend.app.property.Plan;
import com.weekend.app.availability.AvailabilityBlock.BlockSource;
import com.weekend.app.availability.AvailabilityRepository;
import com.weekend.app.common.ApiException;
import com.weekend.app.lead.Lead;
import com.weekend.app.lead.Lead.LeadStatus;
import com.weekend.app.lead.LeadRepository;
import com.weekend.app.lead.LeadService;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import com.weekend.app.property.PublicProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The host's own page. Hosts log in with the mobile number on their listing (see HostAccess).
 * Hosts see their leads, block dates and say which leads became bookings.
 */
@RestController
@RequestMapping("/api/host/{propertyId}")
public class HostController {

    private static final int MAX_BLOCK_DAYS = 120;

    private final PropertyRepository properties;
    private final LeadRepository leads;
    private final AvailabilityRepository availability;
    private final AddonRepository addons;
    private final BookingService bookings;
    private final PaymentService payments;
    private final PaymentRepository paymentRecords;
    private final AppProperties props;
    private final com.weekend.app.property.PriceService prices;

    private final com.weekend.app.review.ReviewService reviewService;
    private final HostAccess hostAccess;

    public HostController(PropertyRepository properties, LeadRepository leads, AvailabilityRepository availability,
                          AddonRepository addons, BookingService bookings, PaymentService payments,
                          PaymentRepository paymentRecords, AppProperties props,
                          com.weekend.app.property.PriceService prices,
                          com.weekend.app.review.ReviewService reviewService, HostAccess hostAccess) {
        this.hostAccess = hostAccess;
        this.prices = prices;
        this.reviewService = reviewService;
        this.properties = properties;
        this.leads = leads;
        this.availability = availability;
        this.addons = addons;
        this.bookings = bookings;
        this.payments = payments;
        this.paymentRecords = paymentRecords;
        this.props = props;
    }

    public record HostBlock(UUID id, LocalDate fromDate, LocalDate toDate, BlockSource source, String note) {
        static HostBlock from(AvailabilityBlock b) {
            return new HostBlock(b.id(), b.startDate(), b.lastDate(), b.source(), b.note());
        }
    }

    public record LeadSummary(int total, int booked, int lastThirtyDays) {
    }

    /** The listing plan and boost, with what renewing costs. */
    public record PlanView(Plan plan, LocalDate planUntil, boolean listed, OffsetDateTime boostedUntil,
                           int monthlyPrice, int yearlyPrice, int boostPerWeek, int addonCommissionPercent) {
    }

    public record Earnings(int bookings, int upcoming, int payoutPending, int paidOut) {
    }

    public record BillingLine(String reference, Purpose purpose, String detail, int amount, OffsetDateTime paidAt) {
    }

    public record HostView(PublicProperty property, String status, LeadSummary summary, List<Lead> leads,
                           List<HostBlock> blocks, PlanView plan, List<Addon> addons, List<BookingView> bookings,
                           Earnings earnings, List<BillingLine> billing,
                           List<com.weekend.app.review.ReviewService.ReviewView> reviews) {
    }

    public record AddonForm(@NotBlank @jakarta.validation.constraints.Size(max = 80) String name,
                            @jakarta.validation.constraints.Size(max = 300) String description,
                            @Min(1) @Max(1_000_000) int price, @NotNull Addon.Unit unit, Boolean active) {
    }

    public record PlanRequest(@NotNull Plan plan) {
        @AssertTrue(message = "Choose the monthly or yearly plan")
        public boolean isPaidPlan() {
            return plan == Plan.MONTHLY || plan == Plan.YEARLY;
        }
    }

    public record BoostRequest(@Min(1) @Max(4) int weeks) {
    }

    public record CancelRequest(@jakarta.validation.constraints.Size(max = 300) String reason) {
    }

    public record Checkout(String paymentReference, int amount, String description) {
    }

    /** fromDate and toDate are both included: 31 Dec to 1 Jan blocks two days. */
    public record BlockRequest(@NotNull LocalDate fromDate, @NotNull LocalDate toDate, @Size(max = 200) String note) {
        @AssertTrue(message = "The end date cannot be before the start date")
        public boolean isOrdered() {
            return fromDate == null || toDate == null || !toDate.isBefore(fromDate);
        }
    }

    public record Outcome(@NotNull LeadStatus status) {
        @AssertTrue(message = "Choose BOOKED or NOT_BOOKED")
        public boolean isFinal() {
            return status != LeadStatus.NEW;
        }
    }

    public record OutcomeResult(Lead lead, boolean datesBlocked, boolean datesAlreadyBlocked) {
    }

    @GetMapping
    public HostView view(@PathVariable UUID propertyId) {
        Property p = host(propertyId);
        List<Lead> all = leads.findByProperty(p.id(), 200);
        LocalDate today = LocalDate.now(LeadService.INDIA);
        int booked = (int) all.stream().filter(l -> l.status() == LeadStatus.BOOKED).count();
        int recent = (int) all.stream()
                .filter(l -> l.createdAt().atZoneSameInstant(LeadService.INDIA).toLocalDate()
                        .isAfter(today.minusDays(30)))
                .count();
        List<HostBlock> blocks = availability.findEndingAfter(p.id(), today).stream().map(HostBlock::from).toList();
        List<BookingView> hostBookings = bookings.forHost(p);
        int upcoming = (int) hostBookings.stream()
                .filter(b -> b.status() == com.weekend.app.booking.Booking.Status.CONFIRMED
                        && !b.startDate().isBefore(today))
                .count();
        int pending = hostBookings.stream().filter(b -> "PENDING".equals(b.payoutStatus()))
                .mapToInt(BookingView::payoutAmount).sum();
        int paid = hostBookings.stream().filter(b -> "PAID".equals(b.payoutStatus()))
                .mapToInt(BookingView::payoutAmount).sum();
        int confirmedOrDone = (int) hostBookings.stream()
                .filter(b -> b.status() == com.weekend.app.booking.Booking.Status.CONFIRMED).count();
        var pr = props.pricing();
        PlanView plan = new PlanView(p.plan(), p.planUntil(), p.isListed(today), p.isFeatured() ? p.boostedUntil() : null,
                pr.planMonthly(), pr.planYearly(), pr.boostPerWeek(), pr.addonCommissionPercent());
        List<BillingLine> billing = paymentRecords.forProperty(p.id(), List.of(Purpose.SUBSCRIPTION, Purpose.BOOST))
                .stream().map(x -> new BillingLine(x.reference(), x.purpose(), x.detail(), x.amount(), x.paidAt()))
                .toList();
        return new HostView(PublicProperty.from(p), p.status().name(), new LeadSummary(all.size(), booked, recent),
                all, blocks, plan, addons.forProperty(p.id(), false), hostBookings,
                new Earnings(confirmedOrDone, upcoming, pending, paid), billing, reviewService.forHost(p));
    }

    // ---------- Special-date prices ----------

    @GetMapping("/special-prices")
    public List<com.weekend.app.property.SpecialPrice> specialPrices(@PathVariable UUID propertyId) {
        return prices.upcomingSpecials(host(propertyId).id(), LocalDate.now(LeadService.INDIA));
    }

    @PutMapping("/special-prices")
    public List<com.weekend.app.property.SpecialPrice> saveSpecialPrice(
            @PathVariable UUID propertyId, @Valid @RequestBody com.weekend.app.property.PriceService.SpecialPriceForm form) {
        Property p = host(propertyId);
        LocalDate today = LocalDate.now(LeadService.INDIA);
        prices.saveSpecial(p, form, today);
        return prices.upcomingSpecials(p.id(), today);
    }

    @DeleteMapping("/special-prices/{day}")
    public List<com.weekend.app.property.SpecialPrice> deleteSpecialPrice(@PathVariable UUID propertyId,
                                                                          @PathVariable LocalDate day) {
        Property p = host(propertyId);
        prices.deleteSpecial(p.id(), day);
        return prices.upcomingSpecials(p.id(), LocalDate.now(LeadService.INDIA));
    }

    // ---------- Add-ons ----------

    @PostMapping("/addons")
    @ResponseStatus(HttpStatus.CREATED)
    public Addon addAddon(@PathVariable UUID propertyId, @Valid @RequestBody AddonForm form) {
        Property p = host(propertyId);
        if (addons.forProperty(p.id(), false).size() >= 20) {
            throw ApiException.badRequest("You can offer up to 20 add-ons");
        }
        return addons.insert(p.id(), form.name().trim(), blankToEmpty(form.description()), form.price(), form.unit());
    }

    @PutMapping("/addons/{addonId}")
    public Addon updateAddon(@PathVariable UUID propertyId, @PathVariable UUID addonId,
                             @Valid @RequestBody AddonForm form) {
        Property p = host(propertyId);
        if (addons.update(addonId, p.id(), form.name().trim(), blankToEmpty(form.description()), form.price(),
                form.unit(), form.active() == null || form.active()) == 0) {
            throw ApiException.notFound("Add-on");
        }
        return addons.find(addonId, p.id()).orElseThrow();
    }

    @DeleteMapping("/addons/{addonId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAddon(@PathVariable UUID propertyId, @PathVariable UUID addonId) {
        if (addons.delete(addonId, host(propertyId).id()) == 0) {
            throw ApiException.notFound("Add-on");
        }
    }

    // ---------- Plan and boost ----------

    @PostMapping("/plan")
    public Checkout buyPlan(@PathVariable UUID propertyId, @Valid @RequestBody PlanRequest req) {
        Property p = host(propertyId);
        int price = req.plan() == Plan.YEARLY ? props.pricing().planYearly() : props.pricing().planMonthly();
        Payment pay = payments.create(Purpose.SUBSCRIPTION, price, payments.gstInside(price), null, p.id(), null,
                req.plan().name());
        return new Checkout(pay.reference(), pay.amount(),
                (req.plan() == Plan.YEARLY ? "Yearly" : "Monthly") + " listing plan for " + p.name());
    }

    @PostMapping("/boost")
    public Checkout buyBoost(@PathVariable UUID propertyId, @Valid @RequestBody BoostRequest req) {
        Property p = host(propertyId);
        if (!p.isListed(LocalDate.now(LeadService.INDIA))) {
            throw ApiException.badRequest("Your farmhouse must be live with an active plan before you boost it");
        }
        int price = props.pricing().boostPerWeek() * req.weeks();
        Payment pay = payments.create(Purpose.BOOST, price, payments.gstInside(price), null, p.id(), null,
                String.valueOf(req.weeks()));
        return new Checkout(pay.reference(), pay.amount(),
                "Boost " + p.name() + " for " + req.weeks() + (req.weeks() == 1 ? " week" : " weeks"));
    }

    // ---------- Protected bookings ----------

    @PostMapping("/reviews/{reference}/reply")
    public void replyToReview(@PathVariable UUID propertyId, @PathVariable String reference,
                              @Valid @RequestBody com.weekend.app.review.ReviewService.ReplyForm form) {
        reviewService.reply(host(propertyId), reference, form.reply());
    }

    @PostMapping("/bookings/{reference}/accept")
    public BookingView acceptRequest(@PathVariable UUID propertyId, @PathVariable String reference) {
        return bookings.accept(reference, host(propertyId));
    }

    @PostMapping("/bookings/{reference}/decline")
    public BookingView declineRequest(@PathVariable UUID propertyId, @PathVariable String reference,
                                      @Valid @RequestBody(required = false) CancelRequest req) {
        return bookings.decline(reference, host(propertyId), req == null ? null : req.reason());
    }

    @PostMapping("/bookings/{reference}/deposit-claim")
    public BookingView claimDeposit(@PathVariable UUID propertyId, @PathVariable String reference,
                                    @Valid @RequestBody com.weekend.app.booking.BookingService.DepositClaim claim) {
        return bookings.claimDeposit(reference, host(propertyId), claim);
    }

    @PostMapping("/bookings/{reference}/cancel")
    public BookingView cancelBooking(@PathVariable UUID propertyId, @PathVariable String reference,
                                     @Valid @RequestBody(required = false) CancelRequest req) {
        return bookings.cancelByHost(reference, host(propertyId), req == null ? null : req.reason());
    }

    @PostMapping("/blocks")
    @ResponseStatus(HttpStatus.CREATED)
    public HostBlock block(@PathVariable UUID propertyId, @Valid @RequestBody BlockRequest req) {
        Property p = host(propertyId);
        if (ChronoUnit.DAYS.between(req.fromDate(), req.toDate()) >= MAX_BLOCK_DAYS) {
            throw ApiException.badRequest("Block at most " + MAX_BLOCK_DAYS + " days at a time");
        }
        if (req.toDate().isBefore(LocalDate.now(LeadService.INDIA))) {
            throw ApiException.badRequest("These dates are in the past");
        }
        return HostBlock.from(availability.insert(p.id(), req.fromDate(), req.toDate().plusDays(1),
                BlockSource.HOST_BLOCKED, null, blankToNull(req.note())));
    }

    @DeleteMapping("/blocks/{blockId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unblock(@PathVariable UUID propertyId, @PathVariable UUID blockId) {
        if (availability.delete(blockId, host(propertyId).id()) == 0) {
            throw ApiException.notFound("Blocked dates");
        }
    }

    /** "Did this enquiry become a booking?" A booking also blocks the dates so no one else asks for them. */
    @PostMapping("/leads/{leadId}/outcome")
    @Transactional
    public OutcomeResult outcome(@PathVariable UUID propertyId, @PathVariable UUID leadId,
                                 @Valid @RequestBody Outcome outcome) {
        Property p = host(propertyId);
        Lead lead = leads.findForProperty(leadId, p.id()).orElseThrow(() -> ApiException.notFound("Enquiry"));
        leads.updateStatus(lead.id(), outcome.status());

        boolean blocked = false;
        boolean alreadyBlocked = false;
        if (outcome.status() == LeadStatus.BOOKED && lead.status() != LeadStatus.BOOKED) {
            LocalDate end = lead.eventDate().plusDays(lead.nights());
            if (availability.overlaps(p.id(), lead.eventDate(), end)) {
                alreadyBlocked = true;
            } else {
                availability.insert(p.id(), lead.eventDate(), end, BlockSource.DIRECT_CONFIRMED, lead.id(),
                        "Booked via enquiry " + lead.reference());
                blocked = true;
            }
        }
        Lead updated = leads.findForProperty(leadId, p.id()).orElseThrow();
        return new OutcomeResult(updated, blocked, alreadyBlocked);
    }

    private Property host(UUID propertyId) {
        return hostAccess.property(propertyId);
    }

    private static String blankToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
