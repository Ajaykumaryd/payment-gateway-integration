package com.example.moviepay.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "payment")
public record PaymentProperties(String gatewayMode, String currency, Razorpay razorpay) {

    /**
     * keyId      - public, sent to the browser to open Razorpay Checkout.
     * keySecret  - private, used for API calls and to verify the checkout signature.
     * webhookSecret - private, set in Razorpay Dashboard > Webhooks, used to verify webhook signature.
     */
    public record Razorpay(String keyId, String keySecret, String webhookSecret) {
    }
}
