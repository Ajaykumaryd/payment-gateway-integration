package com.example.moviepay.entity;

public enum RefundReason {
    /** User cancelled a confirmed booking. */
    USER_CANCELLED,
    /** Payment succeeded after the booking had already expired / been cancelled. */
    LATE_PAYMENT,
    /** Captured amount did not match the order amount. */
    AMOUNT_MISMATCH,
    /** A second successful payment arrived for an order that was already paid. */
    DUPLICATE_PAYMENT
}
