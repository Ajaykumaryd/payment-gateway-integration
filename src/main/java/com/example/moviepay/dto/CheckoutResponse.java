package com.example.moviepay.dto;

import java.time.Instant;

/** Everything the frontend needs to open Razorpay Checkout. Note: no secret is ever sent. */
public record CheckoutResponse(
        Long bookingId,
        String razorpayOrderId,
        String razorpayKeyId,
        long amountPaise,
        String currency,
        Instant seatsHeldUntil) {
}
