package com.example.moviepay.repository;

import com.example.moviepay.entity.Payment;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

/**
 * The Payment row is the single mutex for a booking's money-related state changes.
 * Browser callback, webhook, reconciler and user-cancel all lock it first, so they can
 * never interleave (e.g. "cancel" and "payment captured" arriving at the same instant).
 */
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.razorpayOrderId = :orderId")
    Optional<Payment> lockByOrderId(String orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.booking.id = :bookingId")
    Optional<Payment> lockByBookingId(Long bookingId);

    Optional<Payment> findByBookingId(Long bookingId);
}
