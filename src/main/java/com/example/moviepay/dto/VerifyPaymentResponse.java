package com.example.moviepay.dto;

import com.example.moviepay.entity.BookingStatus;
import com.example.moviepay.entity.PaymentStatus;

public record VerifyPaymentResponse(Long bookingId, BookingStatus bookingStatus, PaymentStatus paymentStatus) {
}
