package com.example.moviepay.entity;

public enum PaymentStatus {
    /** Razorpay order created, checkout not completed yet. */
    CREATED,
    /** Last attempt failed. NOT terminal: the user can retry on the same order until the booking expires. */
    FAILED,
    /** Money received (auto-capture is on, so authorized == captured for us). */
    CAPTURED,
    /** Refund requested from Razorpay, waiting for refund.processed webhook. */
    REFUND_INITIATED,
    /** Refund completed. */
    REFUNDED,
    /** Booking expired without any successful payment. */
    EXPIRED
}
