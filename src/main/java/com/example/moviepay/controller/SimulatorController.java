package com.example.moviepay.controller;

import com.example.moviepay.config.PaymentProperties;
import com.example.moviepay.dto.VerifyPaymentRequest;
import com.example.moviepay.entity.Refund;
import com.example.moviepay.exception.BusinessException;
import com.example.moviepay.gateway.FakeGatewayClient;
import com.example.moviepay.gateway.PaymentGatewayClient.GatewayPayment;
import com.example.moviepay.repository.RefundRepository;
import com.example.moviepay.repository.WebhookEventRepository;
import com.example.moviepay.security.RazorpaySignatureVerifier;
import com.example.moviepay.service.PaymentService;
import com.example.moviepay.service.WebhookService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * LEARNING ONLY (fake mode). Plays the parts we do not control: the user on the Razorpay popup,
 * the browser callback, and Razorpay's webhook sender. Requests are signed with the same secrets,
 * so the real verification code runs exactly as in production.
 */
@RestController
@RequestMapping("/simulate")
@ConditionalOnProperty(name = "payment.gateway-mode", havingValue = "fake", matchIfMissing = true)
@RequiredArgsConstructor
public class SimulatorController {

    private final FakeGatewayClient fakeGateway;
    private final PaymentService paymentService;
    private final WebhookService webhookService;
    private final WebhookEventRepository webhookEventRepository;
    private final RefundRepository refundRepository;
    private final PaymentProperties props;
    private final ObjectMapper objectMapper;

    /**
     * outcome   success | failure
     * callback  false = user closed the browser before our page got the result
     * webhook   false = webhook lost/delayed (reconciler must catch it)
     * tamper    true  = attacker forges the callback signature
     * amountPaise  pay a different amount than the order (amount-mismatch scenario)
     */
    @PostMapping("/orders/{orderId}/pay")
    public Map<String, Object> pay(@PathVariable String orderId,
                                   @RequestParam(defaultValue = "success") String outcome,
                                   @RequestParam(defaultValue = "true") boolean callback,
                                   @RequestParam(defaultValue = "true") boolean webhook,
                                   @RequestParam(defaultValue = "false") boolean tamper,
                                   @RequestParam(required = false) Long amountPaise) {
        boolean success = "success".equalsIgnoreCase(outcome);
        GatewayPayment gp = fakeGateway.recordPayment(orderId, success, amountPaise);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("razorpayPaymentId", gp.id());
        result.put("gatewayStatus", gp.status());

        if (success && callback) {
            String signature = tamper
                    ? "forged-signature"
                    : RazorpaySignatureVerifier.hmacSha256Hex(orderId + "|" + gp.id(), props.razorpay().keySecret());
            result.put("browserCallback", attempt(() ->
                    paymentService.verifyCheckoutCallback(new VerifyPaymentRequest(orderId, gp.id(), signature))));
        }
        if (webhook) {
            Map<String, Object> entity = new LinkedHashMap<>();
            entity.put("id", gp.id());
            entity.put("order_id", orderId);
            entity.put("amount", gp.amountPaise());
            entity.put("status", gp.status());
            if (!success) {
                entity.put("error_description", "Payment declined by bank");
            }
            String event = success ? "payment.captured" : "payment.failed";
            result.put("webhook", sendWebhook(event, "payment", entity, newEventId()));
        }
        return result;
    }

    /** Razorpay retried a webhook it already delivered (same event id). */
    @PostMapping("/webhooks/{eventId}/resend")
    public Map<String, Object> resend(@PathVariable String eventId) {
        String body = webhookEventRepository.findByEventId(eventId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Unknown event " + eventId))
                .getPayload();
        return signAndDeliver(body, eventId);
    }

    /** Razorpay finished (or failed) a refund. outcome = processed | failed */
    @PostMapping("/refunds/{refundId}")
    public Map<String, Object> refund(@PathVariable String refundId,
                                      @RequestParam(defaultValue = "processed") String outcome) {
        Refund refund = refundRepository.findByRazorpayRefundId(refundId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Unknown refund " + refundId));
        Map<String, Object> entity = new LinkedHashMap<>();
        entity.put("id", refundId);
        entity.put("payment_id", refund.getRazorpayPaymentId());
        entity.put("amount", refund.getAmountPaise());
        entity.put("status", outcome);
        if ("failed".equals(outcome)) {
            entity.put("error_description", "Beneficiary bank account closed");
        }
        return sendWebhook("refund." + outcome, "refund", entity, newEventId());
    }

    private Map<String, Object> sendWebhook(String event, String entityName, Map<String, Object> entity, String eventId) {
        Map<String, Object> body = Map.of("event", event, "payload", Map.of(entityName, Map.of("entity", entity)));
        try {
            return signAndDeliver(objectMapper.writeValueAsString(body), eventId);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private Map<String, Object> signAndDeliver(String rawBody, String eventId) {
        String signature = RazorpaySignatureVerifier.hmacSha256Hex(rawBody, props.razorpay().webhookSecret());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("eventId", eventId);
        out.put("result", attempt(() -> webhookService.handle(rawBody, signature, eventId)));
        return out;
    }

    private static Object attempt(Supplier<Object> action) {
        try {
            return action.get();
        } catch (BusinessException e) {
            return "REJECTED (" + e.getStatus().value() + "): " + e.getMessage();
        }
    }

    private static String newEventId() {
        return "evt_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
    }
}
