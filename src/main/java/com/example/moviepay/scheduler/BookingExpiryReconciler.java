package com.example.moviepay.scheduler;

import com.example.moviepay.entity.Booking;
import com.example.moviepay.entity.BookingStatus;
import com.example.moviepay.repository.BookingRepository;
import com.example.moviepay.service.PaymentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Safety net. Finds bookings whose seat lock has run out and, for each one, asks Razorpay
 * "was this order paid?" before releasing seats. Each booking is handled in its own transaction,
 * so one failure (e.g. Razorpay timeout) does not block the others; it is simply retried next run.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingExpiryReconciler {

    private final BookingRepository bookingRepository;
    private final PaymentService paymentService;

    @Scheduled(fixedDelayString = "${booking.reconcile-interval-ms}")
    public void run() {
        for (Booking booking : bookingRepository.findByStatusAndExpiresAtBefore(BookingStatus.PENDING_PAYMENT, Instant.now())) {
            try {
                paymentService.reconcileAndExpire(booking.getId());
            } catch (Exception e) {
                log.error("Reconcile failed for booking {}, will retry next run", booking.getId(), e);
            }
        }
    }
}
