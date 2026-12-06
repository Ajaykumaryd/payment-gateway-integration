package com.example.moviepay.security;

import com.example.moviepay.config.PaymentProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * The two signatures Razorpay uses. Both are HMAC-SHA256, hex encoded.
 *
 * 1. Checkout signature (browser -> our server after payment):
 *      HMAC(key_secret, order_id + "|" + payment_id)
 *    Proves the browser did not invent a payment id. Without this check anyone could POST
 *    a fake "payment succeeded" and get free tickets.
 *
 * 2. Webhook signature (Razorpay -> our server), header X-Razorpay-Signature:
 *      HMAC(webhook_secret, raw_request_body)
 *    Proves the webhook really came from Razorpay and the body was not modified.
 *    Must be computed on the RAW body string, not on re-serialized JSON.
 */
@Component
@RequiredArgsConstructor
public class RazorpaySignatureVerifier {

    private final PaymentProperties props;

    public boolean isValidCheckoutSignature(String orderId, String paymentId, String signature) {
        String expected = hmacSha256Hex(orderId + "|" + paymentId, props.razorpay().keySecret());
        return constantTimeEquals(expected, signature);
    }

    public boolean isValidWebhookSignature(String rawBody, String signature) {
        String expected = hmacSha256Hex(rawBody, props.razorpay().webhookSecret());
        return constantTimeEquals(expected, signature);
    }

    public static String hmacSha256Hex(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Unable to compute HMAC", e);
        }
    }

    /** Constant-time compare so attackers cannot guess the signature byte-by-byte via response timing. */
    private static boolean constantTimeEquals(String expected, String actual) {
        if (actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }
}
