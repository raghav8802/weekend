package com.weekend.app.booking;

import com.weekend.app.auth.AuthService;
import com.weekend.app.booking.BookingService.BookingRequest;
import com.weekend.app.booking.BookingService.BookingView;
import com.weekend.app.booking.BookingService.Quote;
import com.weekend.app.booking.BookingService.QuoteRequest;
import com.weekend.app.booking.BookingService.Started;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class BookingController {

    private final BookingService service;
    private final AuthService auth;

    public BookingController(BookingService service, AuthService auth) {
        this.service = service;
        this.auth = auth;
    }

    public record AddonView(String id, String name, String description, int price, Addon.Unit unit) {
        static AddonView of(Addon a) {
            return new AddonView(a.id().toString(), a.name(), a.description(), a.price(), a.unit());
        }
    }

    @GetMapping("/api/properties/{slug}/addons")
    public List<AddonView> addons(@PathVariable String slug) {
        return service.publicAddons(slug).stream().map(AddonView::of).toList();
    }

    /** Price breakdown before the guest commits. No login needed. */
    @PostMapping("/api/properties/{slug}/quote")
    public Quote quote(@PathVariable String slug, @Valid @RequestBody QuoteRequest req) {
        return service.quote(slug, req);
    }

    @PostMapping("/api/properties/{slug}/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public Started create(@PathVariable String slug, @Valid @RequestBody BookingRequest req, HttpServletRequest http) {
        return service.create(slug, req, auth.require(http));
    }

    @GetMapping("/api/bookings/{reference}")
    public BookingView get(@PathVariable String reference, HttpServletRequest http) {
        return service.guestView(reference, auth.require(http));
    }

    @PostMapping("/api/bookings/{reference}/pay")
    public Started pay(@PathVariable String reference, HttpServletRequest http) {
        return service.retryPayment(reference, auth.require(http));
    }

    @PostMapping("/api/bookings/{reference}/cancel")
    public BookingView cancel(@PathVariable String reference, HttpServletRequest http) {
        return service.cancelByGuest(reference, auth.require(http));
    }
}
