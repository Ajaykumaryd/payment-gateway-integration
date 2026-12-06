package com.example.moviepay.gateway;

import java.util.List;

/**
 * The only three server-to-Razorpay calls a booking system needs.
 * Implemented by {@link RazorpayGatewayClient} (real API) and {@link FakeGatewayClient} (local learning).
 */
public interface PaymentGatewayClient {

    /** Creates a Razorpay Order (amount is fixed on the server, the browser cannot change it). Returns order_xxx. */
    String createOrder(String receipt, long amountPaise, String currency);

    /** All payment attempts made against an order. Used by the reconciler when webhooks were missed. */
    List<GatewayPayment> fetchPayments(String orderId);

    /** Refunds a captured payment. Returns rfnd_xxx. Final result arrives via refund.processed / refund.failed webhook. */
    String createRefund(String paymentId, long amountPaise);

    /** status is Razorpay's: created | authorized | captured | failed | refunded */
    record GatewayPayment(String id, String status, long amountPaise) {
    }
}
