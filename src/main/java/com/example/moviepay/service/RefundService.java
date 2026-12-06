package com.example.moviepay.service;

import com.example.moviepay.entity.Payment;
import com.example.moviepay.entity.PaymentStatus;
import com.example.moviepay.entity.Refund;
import com.example.moviepay.entity.RefundReason;
import com.example.moviepay.entity.RefundStatus;
import com.example.moviepay.gateway.PaymentGatewayClient;
import com.example.moviepay.repository.RefundRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class RefundService {

    private final RefundRepository refundRepository;
    private final PaymentGatewayClient gateway;

    /** Always called while the Payment row is locked by the caller. */
    @Transactional
    public Refund initiate(Payment payment, String razorpayPaymentId, long amountPaise, RefundReason reason) {
        // Scenario: same refund triggered twice (retry, duplicate webhook) -> never refund one payment twice.
        var existing = refundRepository.findByRazorpayPaymentId(razorpayPaymentId);
        if (existing.isPresent()) {
            log.info("Refund for payment {} already exists - no-op", razorpayPaymentId);
            return existing.get();
        }

        String refundId = gateway.createRefund(razorpayPaymentId, amountPaise);

        Refund refund = new Refund();
        refund.setPayment(payment);
        refund.setRazorpayPaymentId(razorpayPaymentId);
        refund.setRazorpayRefundId(refundId);
        refund.setAmountPaise(amountPaise);
        refund.setReason(reason);
        refund.setStatus(RefundStatus.PENDING);
        refundRepository.save(refund);

        if (razorpayPaymentId.equals(payment.getRazorpayPaymentId())) {
            payment.setStatus(PaymentStatus.REFUND_INITIATED);
        }
        log.info("Refund {} initiated for payment {} ({}), reason {}", refundId, razorpayPaymentId, amountPaise, reason);
        return refund;
    }

    /** Webhook refund.processed: money is back in the customer's account. */
    @Transactional
    public void onRefundProcessed(String razorpayRefundId) {
        Refund refund = findOrFail(razorpayRefundId);
        if (refund.getStatus() == RefundStatus.PROCESSED) {
            return;
        }
        refund.setStatus(RefundStatus.PROCESSED);
        Payment payment = refund.getPayment();
        if (refund.getRazorpayPaymentId().equals(payment.getRazorpayPaymentId())) {
            payment.setStatus(PaymentStatus.REFUNDED);
        }
        log.info("Refund {} PROCESSED", razorpayRefundId);
    }

    /** Webhook refund.failed: rare (e.g. closed bank account). Flag for ops to retry / pay out manually. */
    @Transactional
    public void onRefundFailed(String razorpayRefundId, String reason) {
        Refund refund = findOrFail(razorpayRefundId);
        refund.setStatus(RefundStatus.FAILED);
        refund.setFailureReason(reason);
        log.error("Refund {} FAILED: {} - needs manual action", razorpayRefundId, reason);
    }

    /**
     * Throwing makes the webhook return 500, so Razorpay retries. Covers the tiny window where the
     * refund webhook arrives before our refund row is committed.
     */
    private Refund findOrFail(String razorpayRefundId) {
        return refundRepository.findByRazorpayRefundId(razorpayRefundId)
                .orElseThrow(() -> new IllegalStateException("Unknown refund " + razorpayRefundId));
    }
}
