package com.example.moviepay.controller;

import com.example.moviepay.service.WebhookService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Register this URL in Razorpay Dashboard > Settings > Webhooks with events:
 * payment.captured, payment.failed, order.paid, refund.processed, refund.failed.
 * Body is taken as a raw String because the signature is computed over the exact bytes sent.
 */
@RestController
@RequiredArgsConstructor
public class WebhookController {

    private final WebhookService webhookService;

    @PostMapping("/api/webhooks/razorpay")
    public Map<String, String> receive(@RequestBody String rawBody,
                                       @RequestHeader("X-Razorpay-Signature") String signature,
                                       @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId) {
        return Map.of("result", webhookService.handle(rawBody, signature, eventId).name());
    }
}
