package com.example.moviepay.gateway;

import com.example.moviepay.config.PaymentProperties;
import com.razorpay.Order;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;
import org.json.JSONObject;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConditionalOnProperty(name = "payment.gateway-mode", havingValue = "razorpay")
public class RazorpayGatewayClient implements PaymentGatewayClient {

    private final RazorpayClient client;

    public RazorpayGatewayClient(PaymentProperties props) throws RazorpayException {
        this.client = new RazorpayClient(props.razorpay().keyId(), props.razorpay().keySecret());
    }

    @Override
    public String createOrder(String receipt, long amountPaise, String currency) {
        JSONObject request = new JSONObject();
        request.put("amount", amountPaise);
        request.put("currency", currency);
        request.put("receipt", receipt);
        // Auto-capture: money is captured as soon as the bank authorizes it.
        // Without it, an authorized payment must be captured by us, or Razorpay auto-refunds it later.
        request.put("payment_capture", 1);
        try {
            Order order = client.orders.create(request);
            return order.get("id");
        } catch (RazorpayException e) {
            throw new GatewayException("Razorpay order creation failed", e);
        }
    }

    @Override
    public List<GatewayPayment> fetchPayments(String orderId) {
        try {
            return client.orders.fetchPayments(orderId).stream()
                    .map(p -> new GatewayPayment(
                            p.get("id"),
                            p.get("status"),
                            ((Number) p.get("amount")).longValue()))
                    .toList();
        } catch (RazorpayException e) {
            throw new GatewayException("Razorpay fetch payments failed for " + orderId, e);
        }
    }

    @Override
    public String createRefund(String paymentId, long amountPaise) {
        JSONObject request = new JSONObject();
        request.put("amount", amountPaise);
        try {
            com.razorpay.Refund refund = client.payments.refund(paymentId, request);
            return refund.get("id");
        } catch (RazorpayException e) {
            throw new GatewayException("Razorpay refund failed for " + paymentId, e);
        }
    }
}
