package com.weekend.app.account;

import com.weekend.app.auth.AuthService;
import com.weekend.app.auth.SessionCookie;
import com.weekend.app.host.HostAccess;
import com.weekend.app.staff.StaffService;
import jakarta.servlet.http.HttpServletResponse;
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
    private final HostAccess hostAccess;
    private final StaffService staff;

    public AccountController(AuthService auth, GuestRepository guests, LeadService leadService, LeadRepository leads,
                             BookingService bookings, PaymentService payments, PropertyRepository properties,
                             AppProperties props, HostAccess hostAccess, StaffService staff) {
        this.hostAccess = hostAccess;
        this.staff = staff;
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

    public record Me(String phone, String name, Allowance contacts, int hosting, String teamRole) {
    }

    /** Staff: the team role, when this number is on the team (the site then shows the team pages link). */
    public record LoggedIn(Me me) {
    }

    public record Purchase(String paymentReference, int amount, String description) {
    }

    /** A farmhouse this guest's number hosts; its id opens the host page. */
    public record Hosting(java.util.UUID id, String name, String area, String slug, String status) {
    }

    @PostMapping("/api/auth/code")
    public CodeSent sendCode(@Valid @RequestBody PhoneRequest req, HttpServletRequest http) {
        return auth.sendCode(req.phone(), http.getRemoteAddr(), req.captchaToken());
    }

    @PostMapping("/api/auth/verify")
    public LoggedIn verify(@Valid @RequestBody VerifyRequest req, HttpServletRequest http,
                           HttpServletResponse response) {
        var session = auth.verify(req.phone(), req.code(), http.getRemoteAddr());
        SessionCookie.set(response, session.token(), SessionCookie.secure(http));
        return new LoggedIn(me(session.guest()));
    }

    @PostMapping("/api/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest http, HttpServletResponse response) {
        auth.logout(http);
        SessionCookie.clear(response, SessionCookie.secure(http));
    }

    /** Logs out every phone and computer this number is logged in on (for a lost phone or a shared computer). */
    @PostMapping("/api/auth/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logoutAll(HttpServletRequest http, HttpServletResponse response) {
        auth.logoutEverywhere(auth.require(http));
        SessionCookie.clear(response, SessionCookie.secure(http));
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

    /** Farmhouses whose host number is this guest's verified number (see HostAccess). */
    @GetMapping("/api/me/hosting")
    public List<Hosting> hosting(HttpServletRequest http) {
        return hostedBy(auth.require(http)).stream()
                .map(p -> new Hosting(p.id(), p.name(), p.area(), p.slug(), p.status().name()))
                .toList();
    }

    private List<Property> hostedBy(Guest g) {
        return properties.findByHostPhone(g.phone()).stream().filter(p -> hostAccess.isHost(g, p)).toList();
    }

    private Purchase purchase(Guest g, Purpose purpose, int price, String description) {
        Payment p = payments.create(purpose, price, payments.gstInside(price), g.id(), null, null, null);
        return new Purchase(p.reference(), p.amount(), description);
    }

    private Me me(Guest g) {
        return new Me(g.phone(), g.name(), leadService.allowance(g.id()), hostedBy(g).size(),
                staff.active(g.phone()).map(st -> st.role().name()).orElse(null));
    }
}
