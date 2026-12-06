package com.example.moviepay.entity;

public enum BookingStatus {
    /** Seats locked, Razorpay order created, waiting for money. */
    PENDING_PAYMENT,
    /** Payment captured, seats BOOKED. Ticket can be issued. */
    CONFIRMED,
    /** Seat lock ran out and no successful payment was found. Seats released. */
    EXPIRED,
    /** Cancelled by user (refund issued if it was paid). Seats released. */
    CANCELLED,
    /** Money arrived but was rejected (e.g. wrong amount) and refunded. Seats released. */
    FAILED
}
