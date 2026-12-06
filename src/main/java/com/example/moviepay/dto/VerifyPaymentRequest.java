package com.example.moviepay.dto;

import jakarta.validation.constraints.NotBlank;

/** Exactly the three fields Razorpay Checkout's success handler gives the browser. */
public record VerifyPaymentRequest(
        @NotBlank String razorpayOrderId,
        @NotBlank String razorpayPaymentId,
        @NotBlank String razorpaySignature) {
}
