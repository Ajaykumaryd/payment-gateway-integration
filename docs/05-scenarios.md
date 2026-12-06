# Every scenario and where it is handled

| # | Scenario | What happens | Where in code | Test |
|---|---|---|---|---|
| 1 | Happy path (callback + webhook) | Confirmed once; the second message is a no-op | `PaymentService.onPaymentCaptured` | `happyPath_...` |
| 2 | User closes browser after paying | Webhook confirms | `WebhookService.handle` | `userClosesBrowser_...` |
| 3 | Browser closed **and** webhook lost | Reconciler asks Razorpay at expiry and confirms | `PaymentService.reconcileAndExpire` | `browserClosedAndWebhookLost_...` |
| 4 | Forged browser callback | 400, nothing changes | `RazorpaySignatureVerifier.isValidCheckoutSignature` | `forgedCallbackSignature_...` |
| 5 | Forged webhook | 400 | `RazorpaySignatureVerifier.isValidWebhookSignature` | `forgedWebhookSignature_...` |
| 6 | Card declined, user retries | Booking stays `PENDING_PAYMENT`; retry on the same order succeeds | `PaymentService.onPaymentFailed` | `paymentFails_userRetries_...` |
| 7 | User never pays | Seats released at expiry, others can book | `reconcileAndExpire` | `neverPaid_...` |
| 8 | Payment succeeds **after** expiry | Not confirmed (seats may be sold), auto refund `LATE_PAYMENT` | `onPaymentCaptured` (last branch) | `paymentArrivesAfterExpiry_...` |
| 9 | Same webhook delivered twice | Dropped by `X-Razorpay-Event-Id` | `WebhookEvent` unique `eventId` | `sameWebhookDeliveredTwice_...` |
| 10 | User pays twice for one order | First payment kept, second refunded `DUPLICATE_PAYMENT` | `onPaymentCaptured` | `userPaysTwice...` |
| 11 | Captured amount differs from order | Booking `FAILED`, seats released, refund `AMOUNT_MISMATCH` | `onPaymentCaptured` | `wrongAmountCaptured_...` |
| 12 | Two users pick the same seat | Second gets 409 | `SeatService.lockAvailableSeats` (row lock) | `twoUsersSameSeat_...` |
| 13 | Double-click "Pay" / client retry | Same booking and order returned | `Idempotency-Key` header, `Booking.idempotencyKey` | `doubleClickSameIdempotencyKey_...` |
| 14 | User cancels a paid booking | Seats released, refund `USER_CANCELLED` | `BookingService.cancel` | `userCancelsConfirmed...` |
| 15 | Refund fails at bank | Refund `FAILED`, flagged for ops | `RefundService.onRefundFailed` | `refundFailsAtBank_...` |
| 16 | Razorpay down when creating the order | Transaction rolls back, seats not locked, 502 | `BookingService.createBooking` + `GlobalExceptionHandler` | – |
| 17 | Our server errors while processing a webhook | 500, so Razorpay retries; the event row rolls back too | `WebhookService` (@Transactional) | – |
| 18 | `payment.captured` **and** `order.paid` both arrive | Second is a no-op | `onPaymentCaptured` | – |
| 19 | Failed-attempt webhook arrives after success | Status is not downgraded | `onPaymentFailed` | – |
| 20 | Same refund triggered twice | One payment is never refunded twice | `RefundService.initiate` (+ unique column) | – |
| 21 | Cancel and payment arrive at the same instant | Serialized by the Payment row lock; the late one is refunded | `PaymentRepository.lockBy*` | – |

---

[Previous: High-level design diagrams](04-diagrams.md) | [Back to README](../README.md) | [Next: Code structure and entities](06-code-structure.md)
