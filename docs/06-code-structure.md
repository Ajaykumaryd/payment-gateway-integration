# Code structure and entities

## Packages

```
src/main/java/com/example/moviepay
├── entity/        Show, ShowSeat, Booking, Payment, Refund, WebhookEvent + status enums
├── repository/    JPA repos (row locks live here)
├── gateway/       PaymentGatewayClient (interface), RazorpayGatewayClient (real), FakeGatewayClient (local)
├── security/      RazorpaySignatureVerifier (both HMAC checks)
├── service/       BookingService, PaymentService (core), RefundService, WebhookService, SeatService
├── scheduler/     BookingExpiryReconciler
├── controller/    Booking, Payment, Webhook, Show, Simulator (fake mode only)
└── config/        PaymentProperties, DataSeeder (1 show, 10 seats @ Rs 250)
src/main/resources/static/checkout.html   real Razorpay Checkout frontend example
src/test/.../PaymentScenariosTest.java     every scenario above, runnable
```

## Entities

| Entity | Why it exists |
|---|---|
| `ShowSeat` | The inventory. `status` + `bookingId` say who holds it. |
| `Booking` | The user's intent. Has `expiresAt` (seat hold) and `idempotencyKey`. |
| `Payment` | 1:1 with booking = 1 Razorpay Order. Stores `order_id`, the captured `payment_id`, failed attempts. Its row is **the lock**. |
| `Refund` | Every money-back, with a reason. Unique on `razorpayPaymentId`, so nothing is refunded twice. |
| `WebhookEvent` | Every processed webhook, unique on event id, used to drop duplicates. |

---

[Previous: Every scenario and where it is handled](05-scenarios.md) | [Back to README](../README.md) | [Next: Running and testing](07-running-and-testing.md)
