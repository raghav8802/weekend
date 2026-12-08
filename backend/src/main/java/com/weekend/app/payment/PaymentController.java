package com.weekend.app.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.weekend.app.common.ApiException;
import com.weekend.app.payment.PaymentService.GatewayOrder;
import com.weekend.app.payment.PaymentService.PaymentView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PaymentController {

    private static final Logger log = LoggerFactory.getLogger(PaymentController.class);

    private final PaymentService service;
    private final RazorpayClient razorpay;
    private final RefundWorker refunds;
    private final ObjectMapper json;

    public PaymentController(PaymentService service, RazorpayClient razorpay, RefundWorker refunds,
                             ObjectMapper json) {
        this.service = service;
        this.razorpay = razorpay;
        this.refunds = refunds;
        this.json = json;
    }

    public record DemoResult(boolean success) {
    }

    public record CheckoutResult(@NotBlank String orderId, @NotBlank String paymentId, @NotBlank String signature) {
    }

    @GetMapping("/api/payments/{reference}")
    public PaymentView get(@PathVariable String reference) {
        return service.view(reference);
    }

    /** The test checkout's "Pay" and "Simulate failure" buttons. */
    @PostMapping("/api/payments/{reference}/demo-complete")
    public PaymentView demoComplete(@PathVariable String reference, @RequestBody DemoResult result) {
        return service.demoComplete(reference, result.success());
    }

    @PostMapping("/api/payments/{reference}/order")
    public GatewayOrder order(@PathVariable String reference) {
        return service.gatewayOrder(reference);
    }

    @PostMapping("/api/payments/{reference}/confirm")
    public PaymentView confirm(@PathVariable String reference, @Valid @RequestBody CheckoutResult r) {
        return service.confirmCheckout(reference, r.orderId(), r.paymentId(), r.signature());
    }

    /**
     * Razorpay webhook (set up in the Razorpay dashboard with events payment.captured, order.paid,
     * refund.processed, refund.failed). It credits payments even if the guest closed the page.
     */
    @PostMapping("/api/payments/razorpay/webhook")
    public void webhook(@RequestBody String body,
                        @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature)
            throws Exception {
        if (!razorpay.webhookSignatureValid(body, signature)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Bad signature");
        }
        JsonNode event = json.readTree(body);
        String type = event.path("event").asText();
        JsonNode payment = event.path("payload").path("payment").path("entity");
        JsonNode refund = event.path("payload").path("refund").path("entity");
        switch (type) {
            case "payment.captured", "order.paid" -> {
                String orderId = payment.path("order_id").asText(null);
                if (orderId != null) {
                    service.gatewayPaid(orderId, payment.path("id").asText());
                }
            }
            case "refund.processed" -> refunds.gatewayUpdate(refund.path("id").asText(), true);
            case "refund.failed" -> refunds.gatewayUpdate(refund.path("id").asText(), false);
            default -> log.debug("Ignored Razorpay event {}", type);
        }
    }
}
