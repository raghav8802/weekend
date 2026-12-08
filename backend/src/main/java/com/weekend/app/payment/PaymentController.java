package com.weekend.app.payment;

import com.weekend.app.payment.PaymentService.PaymentView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/payments/{reference}")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    public record DemoResult(boolean success) {
    }

    @GetMapping
    public PaymentView get(@PathVariable String reference) {
        return service.view(reference);
    }

    /** The test checkout's "Pay" and "Simulate failure" buttons. */
    @PostMapping("/demo-complete")
    public PaymentView demoComplete(@PathVariable String reference, @RequestBody DemoResult result) {
        return service.demoComplete(reference, result.success());
    }
}
