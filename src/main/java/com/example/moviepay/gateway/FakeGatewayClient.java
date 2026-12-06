package com.example.moviepay.gateway;

import com.example.moviepay.exception.BusinessException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Pretends to be Razorpay's servers, in memory. Lets you run every scenario without an account.
 * The SimulatorController plays the role of "the user paying on the Razorpay popup".
 */
@Component
@ConditionalOnProperty(name = "payment.gateway-mode", havingValue = "fake", matchIfMissing = true)
public class FakeGatewayClient implements PaymentGatewayClient {

    private final Map<String, Long> orderAmounts = new ConcurrentHashMap<>();
    private final Map<String, List<GatewayPayment>> paymentsByOrder = new ConcurrentHashMap<>();

    @Override
    public String createOrder(String receipt, long amountPaise, String currency) {
        String orderId = "order_" + shortId();
        orderAmounts.put(orderId, amountPaise);
        paymentsByOrder.put(orderId, new CopyOnWriteArrayList<>());
        return orderId;
    }

    @Override
    public List<GatewayPayment> fetchPayments(String orderId) {
        return List.copyOf(paymentsByOrder.getOrDefault(orderId, List.of()));
    }

    @Override
    public String createRefund(String paymentId, long amountPaise) {
        return "rfnd_" + shortId();
    }

    /** Simulates the user finishing (or failing) a payment attempt on the checkout popup. */
    public GatewayPayment recordPayment(String orderId, boolean success, Long amountOverride) {
        Long orderAmount = orderAmounts.get(orderId);
        if (orderAmount == null) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "Unknown order " + orderId);
        }
        long amount = amountOverride != null ? amountOverride : orderAmount;
        GatewayPayment payment = new GatewayPayment("pay_" + shortId(), success ? "captured" : "failed", amount);
        paymentsByOrder.get(orderId).add(payment);
        return payment;
    }

    private static String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 14);
    }
}
