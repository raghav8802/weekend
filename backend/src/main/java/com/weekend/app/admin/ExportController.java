package com.weekend.app.admin;

import com.weekend.app.auth.GuestRepository;
import com.weekend.app.auth.GuestRepository.GuestSummary;
import com.weekend.app.booking.BookingService;
import com.weekend.app.booking.BookingService.BookingView;
import com.weekend.app.invoice.Csv;
import com.weekend.app.lead.Lead;
import com.weekend.app.lead.LeadRepository;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Spreadsheet (CSV) downloads of the team lists, with the same search as the screen. Up to 50,000 rows. */
@RestController
public class ExportController {

    private static final int MAX_ROWS = 50_000;

    private final BookingService bookings;
    private final GuestRepository guests;
    private final LeadRepository leads;
    private final PropertyRepository properties;

    public ExportController(BookingService bookings, GuestRepository guests, LeadRepository leads,
                            PropertyRepository properties) {
        this.bookings = bookings;
        this.guests = guests;
        this.leads = leads;
        this.properties = properties;
    }

    @GetMapping("/api/admin/bookings.csv")
    public ResponseEntity<String> bookings(@RequestParam(required = false) String q,
                                           @RequestParam(required = false) String status) {
        StringBuilder csv = new StringBuilder("Reference,Booked on,Status,Farmhouse,Guest,Phone,From,To,Nights,Guests,"
                + "Rent,Add-ons,Fee,GST on fee,Total,Paid so far,Payout,Payout status,Refunded,Deposit,Deposit status\n");
        OffsetDateTime before = null;
        int rows = 0;
        while (rows < MAX_ROWS) {
            List<BookingView> page = bookings.forTeam(q, status, before, AdminController.PAGE);
            for (BookingView b : page) {
                csv.append(String.join(",", b.reference(), b.createdAt().toLocalDate().toString(), b.status().name(),
                        Csv.cell(b.propertyName()), Csv.cell(b.guestName()), Csv.cell(b.guestPhone()),
                        b.startDate().toString(), b.endDate().toString(), num(b.nights()), num(b.guests()),
                        num(b.rent()), num(b.addonsTotal()), num(b.fee()), num(b.feeGst()), num(b.total()),
                        num(b.amountPaid()), num(b.payoutAmount()), Csv.cell(b.payoutStatus()),
                        num(b.refundAmount()), num(b.deposit()), Csv.cell(b.depositStatus()))).append('\n');
            }
            rows += page.size();
            if (page.size() < AdminController.PAGE) {
                break;
            }
            before = page.get(page.size() - 1).createdAt();
        }
        return csv("bookings", csv);
    }

    @GetMapping("/api/admin/guests.csv")
    public ResponseEntity<String> guests(@RequestParam(required = false) String q) {
        StringBuilder csv = new StringBuilder("Phone,Name,Joined,Contacts,Bookings,Extra contacts,Planner pass until\n");
        OffsetDateTime before = null;
        int rows = 0;
        while (rows < MAX_ROWS) {
            List<GuestSummary> page = guests.summaries(q, before, AdminController.PAGE);
            for (GuestSummary g : page) {
                csv.append(String.join(",", Csv.cell(g.phone()), Csv.cell(g.name()),
                        g.createdAt().toLocalDate().toString(), num(g.contacts()), num(g.bookings()),
                        num(g.contactCredits()),
                        g.unlimitedUntil() == null ? "" : g.unlimitedUntil().toLocalDate().toString())).append('\n');
            }
            rows += page.size();
            if (page.size() < AdminController.PAGE) {
                break;
            }
            before = page.get(page.size() - 1).createdAt();
        }
        return csv("guests", csv);
    }

    @GetMapping("/api/admin/leads.csv")
    public ResponseEntity<String> leads(@RequestParam(required = false) UUID propertyId,
                                        @RequestParam(required = false) String q) {
        Map<UUID, String> names = properties.findAll().stream()
                .collect(Collectors.toMap(Property::id, Property::name, (a, b) -> a));
        StringBuilder csv = new StringBuilder("Reference,Date,Farmhouse,Guest,For,Nights,Guests,Type,Channel,Outcome\n");
        OffsetDateTime before = null;
        int rows = 0;
        while (rows < MAX_ROWS) {
            List<Lead> page = leads.forTeam(propertyId, q, before, AdminController.PAGE);
            for (Lead l : page) {
                csv.append(String.join(",", l.reference(), l.createdAt().toLocalDate().toString(),
                        Csv.cell(names.getOrDefault(l.propertyId(), "")), Csv.cell(l.guestName()),
                        l.eventDate().toString(), num(l.nights()), num(l.guests()), l.slotType().name(),
                        l.channel().name(), l.status().name())).append('\n');
            }
            rows += page.size();
            if (page.size() < AdminController.PAGE) {
                break;
            }
            before = page.get(page.size() - 1).createdAt();
        }
        return csv("leads", csv);
    }

    private static String num(Integer n) {
        return n == null ? "" : n.toString();
    }

    private static ResponseEntity<String> csv(String name, StringBuilder body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(name + "-" + java.time.LocalDate.now(com.weekend.app.lead.LeadService.INDIA) + ".csv")
                        .build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body.toString());
    }
}
