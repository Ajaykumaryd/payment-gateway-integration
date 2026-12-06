package com.example.moviepay.controller;

import com.example.moviepay.dto.BookingView;
import com.example.moviepay.dto.CheckoutResponse;
import com.example.moviepay.dto.CreateBookingRequest;
import com.example.moviepay.service.BookingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/bookings")
@RequiredArgsConstructor
public class BookingController {

    private final BookingService bookingService;

    /** Locks seats and creates the Razorpay order. Frontend uses the response to open Checkout. */
    @PostMapping
    public CheckoutResponse create(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                   @Valid @RequestBody CreateBookingRequest request) {
        return bookingService.createBooking(request, idempotencyKey);
    }

    @GetMapping("/{bookingId}")
    public BookingView get(@PathVariable Long bookingId) {
        return bookingService.get(bookingId);
    }

    @PostMapping("/{bookingId}/cancel")
    public BookingView cancel(@PathVariable Long bookingId) {
        return bookingService.cancel(bookingId);
    }
}
