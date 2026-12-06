package com.example.moviepay.dto;

import com.example.moviepay.entity.BookingStatus;
import com.example.moviepay.entity.PaymentStatus;

import java.time.Instant;
import java.util.List;

public record BookingView(
        Long bookingId,
        BookingStatus bookingStatus,
        List<String> seats,
        long amountPaise,
        Instant seatsHeldUntil,
        String razorpayOrderId,
        String razorpayPaymentId,
        PaymentStatus paymentStatus,
        int failedPaymentAttempts,
        String lastFailureReason,
        List<RefundView> refunds) {

    public record RefundView(String razorpayRefundId, String razorpayPaymentId, long amountPaise,
                             String status, String reason) {
    }
}
