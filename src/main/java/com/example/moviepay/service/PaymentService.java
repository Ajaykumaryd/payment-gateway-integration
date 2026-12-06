package com.example.moviepay.service;

import com.example.moviepay.dto.VerifyPaymentRequest;
import com.example.moviepay.dto.VerifyPaymentResponse;
import com.example.moviepay.entity.Booking;
import com.example.moviepay.entity.BookingStatus;
import com.example.moviepay.entity.Payment;
import com.example.moviepay.entity.PaymentStatus;
import com.example.moviepay.entity.RefundReason;
import com.example.moviepay.exception.BusinessException;
import com.example.moviepay.gateway.PaymentGatewayClient;
import com.example.moviepay.repository.PaymentRepository;
import com.example.moviepay.security.RazorpaySignatureVerifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Heart of the integration. A successful payment can reach us through THREE independent paths:
 *   1. Browser callback  (/api/payments/verify)  - fast, but unreliable (user may close the tab)
 *   2. Webhook           (/api/webhooks/razorpay) - reliable, may be late / duplicated / out of order
 *   3. Reconciler        (scheduled job)          - safety net if both of the above were lost
 * All three call {@link #onPaymentCaptured}, which is idempotent and locks the Payment row,
 * so whichever arrives first wins and the others become no-ops.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final SeatService seatService;
    private final RefundService refundService;
    private final RazorpaySignatureVerifier signatureVerifier;
    private final PaymentGatewayClient gateway;

    /** Path 1: browser posts what Razorpay Checkout returned. */
    @Transactional
    public VerifyPaymentResponse verifyCheckoutCallback(VerifyPaymentRequest request) {
        // Scenario: tampered / forged callback -> reject. Nothing changes in DB.
        if (!signatureVerifier.isValidCheckoutSignature(
                request.razorpayOrderId(), request.razorpayPaymentId(), request.razorpaySignature())) {
            log.warn("Invalid checkout signature for order {}", request.razorpayOrderId());
            throw new BusinessException(HttpStatus.BAD_REQUEST, "Invalid payment signature");
        }
        Payment payment = paymentRepository.lockByOrderId(request.razorpayOrderId())
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "Unknown order"));

        // The signature binds payment_id to OUR order, and Razorpay enforces the order amount,
        // so the amount paid is the order amount. (Webhooks carry the actual amount and re-check it.)
        onPaymentCaptured(request.razorpayOrderId(), request.razorpayPaymentId(), payment.getAmountPaise());
        return new VerifyPaymentResponse(payment.getBooking().getId(), payment.getBooking().getStatus(), payment.getStatus());
    }

    /** The single, idempotent "money received" handler used by callback, webhook and reconciler. */
    @Transactional
    public void onPaymentCaptured(String orderId, String paymentId, long amountPaid) {
        var locked = paymentRepository.lockByOrderId(orderId);
        if (locked.isEmpty()) {
            // e.g. webhook for an order created by another app on the same Razorpay account
            log.warn("Captured payment {} for unknown order {} - ignored", paymentId, orderId);
            return;
        }
        Payment payment = locked.get();
        Booking booking = payment.getBooking();

        if (payment.getRazorpayPaymentId() != null) {
            if (payment.getRazorpayPaymentId().equals(paymentId)) {
                // Scenario: callback + webhook, or payment.captured + order.paid, for the same payment.
                log.info("Payment {} already processed - no-op", paymentId);
                return;
            }
            // Scenario: user paid twice for one order (two tabs / two UPI apps). Keep the first, refund the second.
            log.warn("Duplicate payment {} on already-paid order {} - refunding", paymentId, orderId);
            refundService.initiate(payment, paymentId, amountPaid, RefundReason.DUPLICATE_PAYMENT);
            return;
        }

        payment.setRazorpayPaymentId(paymentId);
        payment.setStatus(PaymentStatus.CAPTURED);

        // Scenario: amount paid != amount expected -> never confirm, refund, free the seats.
        if (amountPaid != payment.getAmountPaise()) {
            log.error("Amount mismatch on order {}: expected {} got {}", orderId, payment.getAmountPaise(), amountPaid);
            if (booking.getStatus() == BookingStatus.PENDING_PAYMENT) {
                booking.setStatus(BookingStatus.FAILED);
                seatService.release(booking.getId());
            }
            refundService.initiate(payment, paymentId, amountPaid, RefundReason.AMOUNT_MISMATCH);
            return;
        }

        // Scenario: happy path. Seats are still held by this booking -> confirm.
        if (booking.getStatus() == BookingStatus.PENDING_PAYMENT) {
            booking.setStatus(BookingStatus.CONFIRMED);
            seatService.markBooked(booking.getId());
            log.info("Booking {} CONFIRMED with payment {}", booking.getId(), paymentId);
            return;
        }

        // Scenario: money arrived after the booking expired / was cancelled. Seats may already be
        // sold to someone else, so we cannot confirm -> refund automatically.
        log.warn("Late payment {} for booking {} in status {} - refunding", paymentId, booking.getId(), booking.getStatus());
        refundService.initiate(payment, paymentId, amountPaid, RefundReason.LATE_PAYMENT);
    }

    /**
     * Scenario: card declined / UPI timeout. NOT terminal - the user can retry on the same order
     * until the seat lock expires, so the booking stays PENDING_PAYMENT.
     */
    @Transactional
    public void onPaymentFailed(String orderId, String paymentId, String reason) {
        var locked = paymentRepository.lockByOrderId(orderId);
        if (locked.isEmpty()) {
            log.warn("Failed payment {} for unknown order {} - ignored", paymentId, orderId);
            return;
        }
        Payment payment = locked.get();
        payment.setFailedAttempts(payment.getFailedAttempts() + 1);
        payment.setLastFailureReason(reason);
        // Scenario: a failed attempt reported after a successful one (out-of-order webhooks) must not downgrade status.
        if (payment.getStatus() == PaymentStatus.CREATED || payment.getStatus() == PaymentStatus.FAILED) {
            payment.setStatus(PaymentStatus.FAILED);
        }
        log.info("Payment attempt {} failed for order {}: {}", paymentId, orderId, reason);
    }

    /**
     * Path 3: seat lock ran out. Before releasing seats, ASK Razorpay whether the user actually paid
     * (covers: browser closed + webhook lost / delayed). Only expire if no captured payment exists.
     */
    @Transactional
    public void reconcileAndExpire(Long bookingId) {
        Payment payment = paymentRepository.lockByBookingId(bookingId).orElseThrow();
        Booking booking = payment.getBooking();
        if (booking.getStatus() != BookingStatus.PENDING_PAYMENT) {
            return; // a webhook/callback got here first
        }

        gateway.fetchPayments(payment.getRazorpayOrderId()).stream()
                .filter(p -> "captured".equals(p.status()))
                .forEach(p -> onPaymentCaptured(payment.getRazorpayOrderId(), p.id(), p.amountPaise()));

        if (booking.getStatus() == BookingStatus.PENDING_PAYMENT) {
            booking.setStatus(BookingStatus.EXPIRED);
            seatService.release(bookingId);
            if (payment.getRazorpayPaymentId() == null) {
                payment.setStatus(PaymentStatus.EXPIRED);
            }
            log.info("Booking {} EXPIRED, seats released", bookingId);
        }
    }
}
