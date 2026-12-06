package com.example.moviepay.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Refund {

    @Id
    @GeneratedValue
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Payment payment;

    /**
     * The pay_xxx being refunded. Usually equals payment.razorpayPaymentId,
     * but differs for a DUPLICATE_PAYMENT (a second successful payment on the same order).
     * Unique: one payment is never refunded twice.
     */
    @Column(unique = true, nullable = false)
    private String razorpayPaymentId;

    /** rfnd_xxx */
    @Column(unique = true)
    private String razorpayRefundId;

    private long amountPaise;

    @Enumerated(EnumType.STRING)
    private RefundStatus status;

    @Enumerated(EnumType.STRING)
    private RefundReason reason;

    private String failureReason;

    private Instant createdAt = Instant.now();
}
