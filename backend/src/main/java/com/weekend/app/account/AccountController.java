package com.weekend.app.account;

import com.weekend.app.auth.AuthService;
import com.weekend.app.auth.AuthService.CodeSent;
import com.weekend.app.auth.Guest;
import com.weekend.app.auth.GuestRepository;
import com.weekend.app.booking.BookingService;
import com.weekend.app.booking.BookingService.BookingView;
import com.weekend.app.config.AppProperties;
import com.weekend.app.lead.LeadRepository;
import com.weekend.app.lead.LeadRepository.GuestContact;
import com.weekend.app.lead.LeadService;
import com.weekend.app.lead.LeadService.Allowance;
import com.weekend.app.payment.Payment;
import com.weekend.app.payment.Payment.Purpose;
import com.weekend.app.payment.PaymentService;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Login, and the logged-in guest's own account: contacts, bookings, purchases, farmhouses they host. */
@RestController
public class AccountController {

    private final AuthService auth;
    private final GuestRepository guests;
    private final LeadService leadService;
    private final LeadRepository leads;
    private final BookingService bookings;
    private final PaymentService payments;
    private final PropertyRepository properties;
    private final AppProperties props;

    public AccountController(AuthService auth, GuestRepository guests, LeadService leadService, LeadRepository leads,
                             BookingService bookings, PaymentService payments, PropertyRepository properties,
                             AppProperties props) {
        this.auth = auth;
        this.guests = guests;
        this.leadService = leadService;
        this.leads = leads;
        this.bookings = bookings;
        this.payments = payments;
        this.props = props;
        this.properties = properties;
    }

    public record PhoneRequest(@NotBlank String phone, String captchaToken) {
    }

    public record VerifyRequest(@NotBlank String phone, @NotBlank String code) {
    }

    public record NameRequest(@NotBlank @Size(max = 100) String name) {
    }

    public record Me(String phone, String name, Allowance contacts, int hosting) {
    }

    public record LoggedIn(String token, Me me) {
    }

    public record Purchase(String paymentReference, int amount, String description) {
    }

    /** A farmhouse this guest's number hosts, with the link to its host page. */
    public record Hosting(String name, String area, String slug, String hostToken, String status) {
    }

    @PostMapping("/api/auth/code")
    public CodeSent sendCode(@Valid @RequestBody PhoneRequest req, HttpServletRequest http) {
        return auth.sendCode(req.phone(), http.getRemoteAddr(), req.captchaToken());
    }

    @PostMapping("/api/auth/verify")
    public LoggedIn verify(@Valid @RequestBody VerifyRequest req, HttpServletRequest http) {
        var session = auth.verify(req.phone(), req.code(), http.getRemoteAddr());
        return new LoggedIn(session.token(), me(session.guest()));
    }

    @PostMapping("/api/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest http) {
        auth.logout(http);
    }

    @GetMapping("/api/me")
    public Me get(HttpServletRequest http) {
        return me(auth.require(http));
    }

    @PutMapping("/api/me")
    public Me rename(@Valid @RequestBody NameRequest req, HttpServletRequest http) {
        Guest g = auth.require(http);
        guests.updateName(g.id(), req.name().trim());
        return me(guests.findById(g.id()).orElseThrow());
    }

    @GetMapping("/api/me/contacts")
    public List<GuestContact> contacts(HttpServletRequest http) {
        return leads.forGuest(auth.require(http).id(), 200);
    }

    @GetMapping("/api/me/bookings")
    public List<BookingView> myBookings(HttpServletRequest http) {
        return bookings.forGuest(auth.require(http));
    }

    @PostMapping("/api/me/contact-pack")
    public Purchase buyPack(HttpServletRequest http) {
        int price = props.pricing().contactPackPrice();
        return purchase(auth.require(http), Purpose.CONTACT_PACK, price,
                props.pricing().contactPackSize() + " more host contacts");
    }

    @PostMapping("/api/me/planner-pass")
    public Purchase buyPass(HttpServletRequest http) {
        return purchase(auth.require(http), Purpose.PLANNER_PASS, props.pricing().plannerPassPrice(),
                "Planner pass: unlimited contacts for 30 days");
    }

    /**
     * Farmhouses whose host number is this guest's verified number. While login codes are shown on screen
     * (demo mode) anyone could log in as any number, so only sample listings are opened this way then.
     */
    @GetMapping("/api/me/hosting")
    public List<Hosting> hosting(HttpServletRequest http) {
        return hostedBy(auth.require(http)).stream()
                .map(p -> new Hosting(p.name(), p.area(), p.slug(), p.hostToken(), p.status().name()))
                .toList();
    }

    private List<Property> hostedBy(Guest g) {
        return properties.findByHostPhone(g.phone()).stream()
                .filter(p -> !props.demo().otpOnScreen() || p.demo())
                .toList();
    }

    private Purchase purchase(Guest g, Purpose purpose, int price, String description) {
        Payment p = payments.create(purpose, price, payments.gstInside(price), g.id(), null, null, null);
        return new Purchase(p.reference(), p.amount(), description);
    }

    private Me me(Guest g) {
        return new Me(g.phone(), g.name(), leadService.allowance(g.id()), hostedBy(g).size());
    }
}
