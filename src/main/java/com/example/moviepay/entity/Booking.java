package com.example.moviepay.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Booking {

    @Id
    @GeneratedValue
    private Long id;

    private String userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Show show;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "booking_seats")
    private List<ShowSeat> seats = new ArrayList<>();

    /** Always store money in the smallest unit (paise). Razorpay expects paise too. */
    private long amountPaise;

    @Enumerated(EnumType.STRING)
    private BookingStatus status;

    /** Seats are held until this time. After it, the reconciler expires the booking. */
    private Instant expiresAt;

    /** Client-generated key so a double-click / network retry does not create two bookings. */
    @Column(unique = true, nullable = false)
    private String idempotencyKey;

    private Instant createdAt = Instant.now();
}
