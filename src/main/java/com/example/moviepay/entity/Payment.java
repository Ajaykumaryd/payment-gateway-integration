package com.example.moviepay.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.PreUpdate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * One Razorpay Order per booking. The user may make several payment attempts
 * against the same order (card declined -> retry with UPI); only one can succeed normally.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
public class Payment {

    @Id
    @GeneratedValue
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(unique = true)
    private Booking booking;

    /** order_xxx - created by our server before checkout opens. */
    @Column(unique = true, nullable = false)
    private String razorpayOrderId;

    /** pay_xxx - the successful (captured) payment. Null until money is received. */
    private String razorpayPaymentId;

    private long amountPaise;

    private String currency;

    @Enumerated(EnumType.STRING)
    private PaymentStatus status;

    private int failedAttempts;

    private String lastFailureReason;

    private Instant createdAt = Instant.now();

    private Instant updatedAt = Instant.now();

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }
}
