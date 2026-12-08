package com.weekend.app.booking;

import com.weekend.app.auth.Guest;
import com.weekend.app.availability.AvailabilityRepository;
import com.weekend.app.booking.Booking.Slot;
import com.weekend.app.booking.Booking.Status;
import com.weekend.app.booking.BookingRepository.Line;
import com.weekend.app.common.ApiException;
import com.weekend.app.common.Tokens;
import com.weekend.app.config.AppProperties;
import com.weekend.app.lead.LeadService;
import com.weekend.app.payment.Payment;
import com.weekend.app.payment.Payment.Purpose;
import com.weekend.app.payment.PaymentHandler;
import com.weekend.app.payment.PaymentRepository;
import com.weekend.app.payment.PaymentService;
import com.weekend.app.property.Property;
import com.weekend.app.property.PriceService;
import com.weekend.app.property.PropertyRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Protected bookings: the guest pays on the platform and gets a guarantee. The host's rent and add-ons go to the
 * host; we keep a protection fee (5%, minimum ₹299, plus GST) and a commission on add-ons.
 *
 * <p>Cancellation policy for the guest: 7 or more days before, the rent and add-ons are refunded; 3 to 6 days
 * before, half the rent and all add-ons; under 3 days, only the add-ons. If the host cancels, or the team upholds a
 * guarantee claim, the guest gets everything back, fee included.
 */
@Service
public class BookingService implements PaymentHandler {

    public static final int FULL_REFUND_DAYS = 7;
    public static final int HALF_REFUND_DAYS = 3;

    private final BookingRepository bookings;
    private final PriceService prices;
    private final AddonRepository addons;
    private final PropertyRepository properties;
    private final AvailabilityRepository availability;
    private final PaymentRepository paymentRecords;
    private final PaymentService payments;
    private final AppProperties props;
    private final BookingMessages messages;

    public BookingService(BookingRepository bookings, AddonRepository addons, PropertyRepository properties,
                          AvailabilityRepository availability, PaymentRepository paymentRecords,
                          @org.springframework.context.annotation.Lazy PaymentService payments, AppProperties props,
                          PriceService prices, BookingMessages messages) {
        this.prices = prices;
        this.bookings = bookings;
        this.addons = addons;
        this.properties = properties;
        this.availability = availability;
        this.paymentRecords = paymentRecords;
        this.payments = payments;
        this.props = props;
        this.messages = messages;
    }

    // ---------- Requests and responses ----------

    public record AddonChoice(@NotNull UUID addonId, @Min(1) @Max(2000) Integer quantity) {
    }

    public record QuoteRequest(@NotNull Slot slotType, @NotNull LocalDate startDate, @Min(1) @Max(30) Integer nights,
                               @Min(1) @Max(2000) int guests, @Size(max = 20) List<@Valid AddonChoice> addons) {
        int nightsOrOne() {
            return slotType == Slot.NIGHT && nights != null ? nights : 1;
        }
    }

    public record BookingRequest(@NotNull @Valid QuoteRequest stay, @NotBlank @Size(max = 100) String guestName) {
    }

    /**
     * rent = the day or night prices plus any extra-guest charge. All of it goes to the host.
     */
    public record Quote(List<PriceService.Unit> days, int units, int extraGuests, int extraGuestCharge, int rent,
                        List<Line> addons, int addonsTotal, int fee, int feeGst, int total,
                        LocalDate fullRefundUntil, LocalDate halfRefundUntil, boolean available) {
    }

    public record Started(String reference, String paymentReference, int amount) {
    }

    /** One booking as shown to the guest, the host or the team. Fields the reader may not see are left null. */
    public record BookingView(String reference, Status status, String propertySlug, String propertyName,
                              String propertyArea, String photoUrl, Slot slotType, LocalDate startDate,
                              LocalDate endDate, int nights, int guests, int rent, List<Line> addons, int addonsTotal,
                              Integer fee, Integer feeGst, Integer total, Integer addonCommission,
                              int payoutAmount, String payoutStatus, String guestName, String guestPhone,
                              String hostFirstName, String hostPhone, boolean demo, String cancelledBy,
                              String cancelReason, int refundAmount, Integer refundIfCancelledNow,
                              LocalDate fullRefundUntil, LocalDate halfRefundUntil, String pendingPayment,
                              OffsetDateTime createdAt) {
    }

    public enum Audience {
        GUEST, HOST, TEAM
    }

    // ---------- Quote and create ----------

    public List<Addon> publicAddons(String slug) {
        return addons.forProperty(listed(slug).id(), true);
    }

    public Quote quote(String slug, QuoteRequest req) {
        Property p = listed(slug);
        return price(p, req);
    }

    @Transactional
    public Started create(String slug, BookingRequest req, Guest guest) {
        Property p = listed(slug);
        Quote q = price(p, req.stay());
        if (!q.available()) {
            throw ApiException.conflict("These dates are already booked. Try another date.");
        }
        Booking b = new Booking(UUID.randomUUID(), Tokens.bookingReference(), p.id(), guest.id(),
                req.guestName().trim(), guest.phone(), req.stay().slotType(), req.stay().startDate(),
                req.stay().nightsOrOne(), req.stay().guests(), q.rent(), q.addonsTotal(), q.fee(), q.feeGst(),
                q.total(), commission(q.addonsTotal()), Status.PENDING_PAYMENT, null, null, 0, 0, "NONE",
                null, null, null, null);
        bookings.insert(b, q.addons());
        Payment pay = payments.create(Purpose.BOOKING, b.total(), b.feeGst(), guest.id(), p.id(), b.id(), null);
        return new Started(b.reference(), pay.reference(), pay.amount());
    }

    /** A new payment attempt for a booking whose first payment failed. */
    @Transactional
    public Started retryPayment(String reference, Guest guest) {
        Booking b = ownBooking(reference, guest);
        if (b.status() != Status.PENDING_PAYMENT) {
            throw ApiException.badRequest("This booking is already " + b.status().name().toLowerCase());
        }
        if (availability.overlaps(b.propertyId(), b.startDate(), b.endDate())) {
            throw ApiException.conflict("Sorry, these dates were just booked by someone else.");
        }
        Payment pay = payments.create(Purpose.BOOKING, b.total(), b.feeGst(), guest.id(), b.propertyId(), b.id(),
                null);
        return new Started(b.reference(), pay.reference(), pay.amount());
    }

    // ---------- Payment results ----------

    @Override
    public Set<Purpose> purposes() {
        return Set.of(Purpose.BOOKING);
    }

    @Override
    public void onPaid(Payment payment) {
        Booking b = bookings.lock(payment.bookingId());
        if (b.status() != Status.PENDING_PAYMENT || availability.overlaps(b.propertyId(), b.startDate(), b.endDate())) {
            // Paid twice, or someone else got the dates first: give the money back.
            payments.refund(payment, payment.amount());
            if (b.status() == Status.PENDING_PAYMENT) {
                bookings.cancel(b.id(), "SYSTEM", "Dates were booked by someone else before payment finished",
                        payment.amount(), 0, 0);
            }
            return;
        }
        availability.insertForBooking(b.propertyId(), b.startDate(), b.endDate(), b.id(),
                "Protected booking " + b.reference());
        bookings.confirm(b.id(), b.rent() + b.addonsTotal() - b.addonCommission());
        messages.confirmed(bookings.findById(b.id()).orElseThrow(), properties.findById(b.propertyId()).orElseThrow());
    }

    @Override
    public void onFailed(Payment payment) {
        bookings.findById(payment.bookingId())
                .filter(b -> b.status() == Status.PENDING_PAYMENT)
                .ifPresent(b -> messages.paymentFailed(b, properties.findById(b.propertyId()).orElseThrow(),
                        payment.reference()));
    }

    // ---------- Cancellations ----------

    /** What the guest would get back if they cancelled today. */
    public int guestRefund(Booking b, LocalDate today) {
        long days = ChronoUnit.DAYS.between(today, b.startDate());
        if (days >= FULL_REFUND_DAYS) {
            return b.rent() + b.addonsTotal();
        }
        if (days >= HALF_REFUND_DAYS) {
            return b.rent() / 2 + b.addonsTotal();
        }
        return b.addonsTotal();
    }

    @Transactional
    public BookingView cancelByGuest(String reference, Guest guest) {
        Booking b = bookings.lock(ownBooking(reference, guest).id());
        LocalDate today = today();
        requireCancellable(b, today);
        int refund = guestRefund(b, today);
        int keptRent = b.rent() - (refund - b.addonsTotal());
        finishCancel(b, "GUEST", "Cancelled by the guest", refund, keptRent);
        return view(bookings.findById(b.id()).orElseThrow(), Audience.GUEST);
    }

    /** The host can't honour the booking: the guest gets everything back. */
    @Transactional
    public BookingView cancelByHost(String reference, Property host, String reason) {
        Booking b = bookings.findByReference(reference).filter(x -> x.propertyId().equals(host.id()))
                .orElseThrow(() -> ApiException.notFound("Booking"));
        b = bookings.lock(b.id());
        requireCancellable(b, today());
        finishCancel(b, "HOST", reason == null || reason.isBlank() ? "Cancelled by the host" : reason.trim(),
                b.total(), 0);
        return view(bookings.findById(b.id()).orElseThrow(), Audience.HOST);
    }

    /** Guarantee claim upheld by the team (farmhouse not as listed, host no-show...): full refund, any time. */
    @Transactional
    public BookingView refundInFull(String reference, String reason) {
        Booking b = bookings.lock(byReference(reference).id());
        if (b.status() == Status.CANCELLED || b.status() == Status.PENDING_PAYMENT) {
            throw ApiException.badRequest("Only confirmed bookings can be refunded");
        }
        if ("PAID".equals(b.payoutStatus())) {
            throw ApiException.badRequest("The host was already paid. Recover the payout before refunding.");
        }
        finishCancel(b, "TEAM", reason == null || reason.isBlank() ? "Guarantee claim upheld" : reason.trim(),
                b.total(), 0);
        return view(bookings.findById(b.id()).orElseThrow(), Audience.TEAM);
    }

    @Transactional
    public BookingView markPayoutPaid(String reference) {
        Booking b = byReference(reference);
        if (!b.endDate().isBefore(today().plusDays(1)) && b.status() == Status.CONFIRMED) {
            throw ApiException.badRequest("Pay the host after the stay is over");
        }
        if (bookings.markPayoutPaid(b.id()) == 0) {
            throw ApiException.badRequest("No payout is due for this booking");
        }
        Booking paid = bookings.findById(b.id()).orElseThrow();
        messages.payoutSent(paid, properties.findById(b.propertyId()).orElseThrow());
        return view(paid, Audience.TEAM);
    }

    private void requireCancellable(Booking b, LocalDate today) {
        if (b.status() != Status.CONFIRMED) {
            throw ApiException.badRequest("Only confirmed bookings can be cancelled");
        }
        if (!today.isBefore(b.startDate())) {
            throw ApiException.badRequest("The stay has started. Contact us if something went wrong.");
        }
    }

    /** Add-ons are always refunded on cancellation, so no add-on commission is kept. */
    private void finishCancel(Booking b, String by, String reason, int refund, int hostKeeps) {
        bookings.cancel(b.id(), by, reason, refund, hostKeeps, 0);
        availability.deleteForBooking(b.id());
        paymentRecords.findPaidForBooking(b.id()).ifPresent(p -> payments.refund(p, refund));
        messages.cancelled(b, properties.findById(b.propertyId()).orElseThrow(), reason, refund);
    }

    // ---------- Reading ----------

    public BookingView guestView(String reference, Guest guest) {
        return view(ownBooking(reference, guest), Audience.GUEST);
    }

    public List<BookingView> forGuest(Guest guest) {
        return bookings.forGuest(guest.id()).stream().map(b -> view(b, Audience.GUEST)).toList();
    }

    public List<BookingView> forHost(Property p) {
        return bookings.forProperty(p.id()).stream().map(b -> view(b, Audience.HOST)).toList();
    }

    public List<BookingView> forTeam(int limit) {
        return bookings.recent(limit).stream().map(b -> view(b, Audience.TEAM)).toList();
    }

    public BookingView view(Booking b, Audience who) {
        Property p = properties.findById(b.propertyId()).orElseThrow();
        boolean confirmed = b.status() == Status.CONFIRMED;
        boolean upcoming = confirmed && today().isBefore(b.startDate());
        boolean guest = who == Audience.GUEST;
        boolean hostSide = who != Audience.GUEST;
        String pending = null;
        if (guest && b.status() == Status.PENDING_PAYMENT) {
            pending = "retry";
        }
        return new BookingView(
                b.reference(), b.status(), p.slug(), p.name(), p.area(),
                p.photoUrls().isEmpty() ? null : p.photoUrls().getFirst(),
                b.slotType(), b.startDate(), b.endDate(), b.nights(), b.guests(), b.rent(), bookings.lines(b.id()),
                b.addonsTotal(),
                hostSide && who == Audience.HOST ? null : b.fee(),
                hostSide && who == Audience.HOST ? null : b.feeGst(),
                hostSide && who == Audience.HOST ? null : b.total(),
                guest ? null : b.addonCommission(),
                guest ? 0 : b.payoutAmount(), guest ? null : b.payoutStatus(),
                b.guestName(),
                hostSide && b.status() != Status.PENDING_PAYMENT ? b.guestPhone() : null,
                p.hostFirstName(),
                guest && confirmed && !p.demo() ? p.hostPhone() : null,
                p.demo(), b.cancelledBy(), b.cancelReason(), b.refundAmount(),
                guest && upcoming ? guestRefund(b, today()) : null,
                b.startDate().minusDays(FULL_REFUND_DAYS), b.startDate().minusDays(HALF_REFUND_DAYS),
                pending, b.createdAt());
    }

    // ---------- Pricing ----------

    Quote price(Property p, QuoteRequest req) {
        LocalDate today = today();
        if (req.startDate().isBefore(today) || req.startDate().isAfter(today.plusDays(365))) {
            throw ApiException.badRequest("Choose a date between today and one year from now");
        }
        if (req.guests() > p.maxGuests()) {
            throw ApiException.badRequest("This farmhouse allows up to " + p.maxGuests() + " guests");
        }
        boolean night = req.slotType() == Slot.NIGHT;
        if ((night ? p.nightPriceMin() : p.dayUsePriceMin()) == null) {
            throw ApiException.badRequest(night
                    ? "This farmhouse does not take overnight bookings"
                    : "This farmhouse does not take day-use bookings");
        }
        int units = req.nightsOrOne();
        List<PriceService.Unit> days = prices.units(p, night, req.startDate(), units);
        if (days.isEmpty()) {
            throw ApiException.badRequest("This farmhouse can't be booked that way on those dates");
        }
        int extraGuestCharge = PriceService.extraGuestCharge(p, req.guests(), units);
        int extraGuests = extraGuestCharge == 0 ? 0 : req.guests() - p.baseGuests();
        int rent = days.stream().mapToInt(PriceService.Unit::price).sum() + extraGuestCharge;

        List<Line> lines = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        for (AddonChoice c : req.addons() == null ? List.<AddonChoice>of() : req.addons()) {
            if (!seen.add(c.addonId())) {
                continue;
            }
            Addon a = addons.find(c.addonId(), p.id()).filter(Addon::active)
                    .orElseThrow(() -> ApiException.badRequest("That add-on is no longer offered"));
            int qty = a.unit() == Addon.Unit.PER_GUEST
                    ? Math.min(c.quantity() == null ? req.guests() : c.quantity(), req.guests())
                    : 1;
            lines.add(new Line(a.id(), a.name(), a.unit().name(), a.price(), qty, a.price() * qty));
        }
        int addonsTotal = lines.stream().mapToInt(Line::amount).sum();
        AppProperties.Pricing pr = props.pricing();
        int fee = Math.max(pr.protectionFeeMin(), Math.round(rent * pr.protectionFeePercent() / 100f));
        int feeGst = Math.round(fee * pr.gstPercent() / 100f);
        LocalDate end = req.startDate().plusDays(units);
        boolean available = !availability.overlaps(p.id(), req.startDate(), end);
        return new Quote(days, units, extraGuests, extraGuestCharge, rent, lines, addonsTotal, fee, feeGst, rent + addonsTotal + fee + feeGst,
                req.startDate().minusDays(FULL_REFUND_DAYS), req.startDate().minusDays(HALF_REFUND_DAYS), available);
    }

    private int commission(int addonsTotal) {
        return Math.round(addonsTotal * props.pricing().addonCommissionPercent() / 100f);
    }

    private Property listed(String slug) {
        return properties.findBySlug(slug).filter(p -> p.isListed(today()))
                .orElseThrow(() -> ApiException.notFound("Farmhouse"));
    }

    private Booking byReference(String reference) {
        return bookings.findByReference(reference).orElseThrow(() -> ApiException.notFound("Booking"));
    }

    private Booking ownBooking(String reference, Guest guest) {
        Booking b = byReference(reference);
        if (!b.guestId().equals(guest.id())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Booking not found");
        }
        return b;
    }

    private static LocalDate today() {
        return LocalDate.now(LeadService.INDIA);
    }
}
