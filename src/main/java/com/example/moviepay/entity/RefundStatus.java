package com.example.moviepay.entity;

public enum RefundStatus {
    PENDING,
    PROCESSED,
    /** Needs manual action / retry by ops. */
    FAILED
}
