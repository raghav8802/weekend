package com.weekend.app.invoice;

import com.weekend.app.auth.AuthService;
import com.weekend.app.booking.BookingRepository;
import com.weekend.app.common.ApiException;
import com.weekend.app.lead.LeadService;
import com.weekend.app.property.Property;
import com.weekend.app.property.PropertyRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Downloads: receipts and invoices for guests, statements and invoices for hosts, the GST register for the team. */
@RestController
public class DocumentController {

    private final Documents documents;
    private final InvoiceService invoices;
    private final BookingRepository bookings;
    private final PropertyRepository properties;
    private final AuthService auth;
    private final com.weekend.app.host.HostAccess hostAccess;

    public DocumentController(Documents documents, InvoiceService invoices, BookingRepository bookings,
                              PropertyRepository properties, AuthService auth,
                              com.weekend.app.host.HostAccess hostAccess) {
        this.hostAccess = hostAccess;
        this.documents = documents;
        this.invoices = invoices;
        this.bookings = bookings;
        this.properties = properties;
        this.auth = auth;
    }

    public record InvoiceSummary(UUID id, String number, String description, int taxable, int gst, int total,
                                 java.time.OffsetDateTime issuedAt) {
        static InvoiceSummary of(Invoice i) {
            return new InvoiceSummary(i.id(), i.number(), i.description(), i.taxable(), i.gst(), i.total(),
                    i.issuedAt());
        }
    }

    // ---------- Guests ----------

    @GetMapping("/api/bookings/{reference}/receipt.pdf")
    public ResponseEntity<byte[]> receipt(@PathVariable String reference, HttpServletRequest http) {
        var guest = auth.require(http);
        var b = bookings.findByReference(reference).filter(x -> x.guestId().equals(guest.id()))
                .orElseThrow(() -> ApiException.notFound("Booking"));
        return pdf("receipt-" + b.reference(), documents.bookingReceipt(b, properties.findById(b.propertyId()).orElseThrow()));
    }

    @GetMapping("/api/me/invoices")
    public List<InvoiceSummary> myInvoices(HttpServletRequest http) {
        return invoices.forGuest(auth.require(http).id()).stream().map(InvoiceSummary::of).toList();
    }

    @GetMapping("/api/me/invoices/{id}.pdf")
    public ResponseEntity<byte[]> myInvoice(@PathVariable UUID id, HttpServletRequest http) {
        UUID guestId = auth.require(http).id();
        Invoice inv = invoices.byId(id).filter(i -> guestId.equals(i.guestId()))
                .orElseThrow(() -> ApiException.notFound("Invoice"));
        return pdf(fileName(inv), documents.invoice(inv));
    }

    // ---------- Hosts ----------

    @GetMapping("/api/host/{propertyId}/invoices")
    public List<InvoiceSummary> hostInvoices(@PathVariable UUID propertyId) {
        return invoices.forHost(host(propertyId).id()).stream().map(InvoiceSummary::of).toList();
    }

    @GetMapping("/api/host/{propertyId}/invoices/{id}.pdf")
    public ResponseEntity<byte[]> hostInvoice(@PathVariable UUID propertyId, @PathVariable UUID id) {
        Property p = host(propertyId);
        Invoice inv = invoices.byId(id).filter(i -> p.id().equals(i.propertyId()) && i.guestId() == null)
                .orElseThrow(() -> ApiException.notFound("Invoice"));
        return pdf(fileName(inv), documents.invoice(inv));
    }

    @GetMapping("/api/host/{propertyId}/statement.pdf")
    public ResponseEntity<byte[]> statement(@PathVariable UUID propertyId, @RequestParam String month) {
        Property p = host(propertyId);
        YearMonth m = month(month);
        return pdf("statement-" + p.slug() + "-" + m, documents.hostStatement(p, m));
    }

    // ---------- Team ----------

    @GetMapping("/api/admin/invoices")
    public List<Invoice> teamInvoices(@RequestParam String month) {
        return invoices.forMonth(month(month));
    }

    /** The month's invoices for the GST return (GSTR-1). */
    @GetMapping("/api/admin/invoices.csv")
    public ResponseEntity<String> teamInvoicesCsv(@RequestParam String month) {
        StringBuilder csv = new StringBuilder("Invoice number,Date,Buyer,Phone,Description,SAC,Taxable value,GST 18%,Total\n");
        for (Invoice i : invoices.forMonth(month(month))) {
            csv.append(String.join(",", i.number(),
                    i.issuedAt().atZoneSameInstant(LeadService.INDIA).toLocalDate().toString(),
                    Csv.cell(i.buyerName()), Csv.cell(i.buyerPhone()), Csv.cell(i.description()), i.sacCode(),
                    String.valueOf(i.taxable()), String.valueOf(i.gst()), String.valueOf(i.total()))).append('\n');
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("invoices-" + month + ".csv").build().toString())
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .body(csv.toString());
    }

    @GetMapping("/api/admin/invoices/{id}.pdf")
    public ResponseEntity<byte[]> teamInvoice(@PathVariable UUID id) {
        Invoice inv = invoices.byId(id).orElseThrow(() -> ApiException.notFound("Invoice"));
        return pdf(fileName(inv), documents.invoice(inv));
    }

    @GetMapping("/api/admin/bookings/{reference}/receipt.pdf")
    public ResponseEntity<byte[]> teamReceipt(@PathVariable String reference) {
        var b = bookings.findByReference(reference).orElseThrow(() -> ApiException.notFound("Booking"));
        return pdf("receipt-" + b.reference(), documents.bookingReceipt(b, properties.findById(b.propertyId()).orElseThrow()));
    }

    @GetMapping("/api/admin/properties/{id}/statement.pdf")
    public ResponseEntity<byte[]> teamStatement(@PathVariable UUID id, @RequestParam String month) {
        Property p = properties.findById(id).orElseThrow(() -> ApiException.notFound("Farmhouse"));
        YearMonth m = month(month);
        return pdf("statement-" + p.slug() + "-" + m, documents.hostStatement(p, m));
    }

    private Property host(UUID propertyId) {
        return hostAccess.property(propertyId);
    }

    private static YearMonth month(String s) {
        try {
            YearMonth m = YearMonth.parse(s);
            if (m.isAfter(YearMonth.from(LocalDate.now(LeadService.INDIA))) || m.getYear() < 2024) {
                throw ApiException.badRequest("Choose a month up to this one");
            }
            return m;
        } catch (DateTimeParseException e) {
            throw ApiException.badRequest("Month must look like 2026-11");
        }
    }

    private static String fileName(Invoice i) {
        return "invoice-" + i.number().replace('/', '-');
    }

    private static ResponseEntity<byte[]> pdf(String name, byte[] bytes) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(name + ".pdf").build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .contentType(MediaType.APPLICATION_PDF)
                .body(bytes);
    }
}
