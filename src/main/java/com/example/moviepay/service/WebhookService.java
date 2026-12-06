package com.example.moviepay.service;

import com.example.moviepay.entity.WebhookEvent;
import com.example.moviepay.exception.BusinessException;
import com.example.moviepay.repository.WebhookEventRepository;
import com.example.moviepay.security.RazorpaySignatureVerifier;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;

@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookService {

    public enum Result { PROCESSED, DUPLICATE_IGNORED }

    private final RazorpaySignatureVerifier signatureVerifier;
    private final WebhookEventRepository webhookEventRepository;
    private final PaymentService paymentService;
    private final RefundService refundService;
    private final ObjectMapper objectMapper;

    /**
     * Path 2: Razorpay -> our server. Rules:
     *  - verify signature on the raw body, else 400
     *  - drop exact duplicates by event id (Razorpay delivers at-least-once)
     *  - business handlers are idempotent too, so even a re-sent event with a new id is safe
     *  - on any error throw -> 500 -> Razorpay retries; the whole transaction (incl. the event row) rolls back
     */
    @Transactional
    public Result handle(String rawBody, String signature, String eventId) {
        if (!signatureVerifier.isValidWebhookSignature(rawBody, signature)) {
            log.warn("Rejected webhook with invalid signature");
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Invalid webhook signature");
        }
        if (eventId == null || eventId.isBlank()) {
            eventId = "body-" + DigestUtils.md5DigestAsHex(rawBody.getBytes(StandardCharsets.UTF_8));
        }
        if (webhookEventRepository.existsByEventId(eventId)) {
            log.info("Duplicate webhook {} ignored", eventId);
            return Result.DUPLICATE_IGNORED;
        }

        JsonNode root = parse(rawBody);
        String event = root.path("event").asText();
        JsonNode payment = root.at("/payload/payment/entity");
        JsonNode refund = root.at("/payload/refund/entity");
        log.info("Webhook {} received: {}", eventId, event);

        switch (event) {
            // order.paid and payment.captured both fire for one payment; the second is a no-op.
            case "payment.captured", "order.paid" -> paymentService.onPaymentCaptured(
                    payment.path("order_id").asText(), payment.path("id").asText(), payment.path("amount").asLong());
            case "payment.failed" -> paymentService.onPaymentFailed(
                    payment.path("order_id").asText(), payment.path("id").asText(),
                    payment.path("error_description").asText("unknown"));
            case "refund.processed" -> refundService.onRefundProcessed(refund.path("id").asText());
            case "refund.failed" -> refundService.onRefundFailed(
                    refund.path("id").asText(), refund.path("error_description").asText("unknown"));
            default -> log.info("Event {} not used by this app - acknowledged", event);
        }

        webhookEventRepository.save(new WebhookEvent(eventId, event, rawBody));
        return Result.PROCESSED;
    }

    private JsonNode parse(String rawBody) {
        try {
            return objectMapper.readTree(rawBody);
        } catch (JsonProcessingException e) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Malformed webhook body");
        }
    }
}
