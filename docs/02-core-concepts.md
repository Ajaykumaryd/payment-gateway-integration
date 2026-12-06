# Core concepts and golden rules

## The 30-second mental model

1. **Your server creates an Order** at Razorpay with the amount. The browser never decides the amount.
2. **The browser opens Razorpay Checkout** with that `order_id`. The user pays on Razorpay's page, not yours.
3. **Razorpay tells you the result in two independent ways:**
   - **Browser callback**: the browser gets `order_id`, `payment_id`, and `signature`, and POSTs them to you. This is fast but **unreliable**, because the user can close the tab.
   - **Webhook**: Razorpay's server POSTs to your server. This is **reliable**, but it can be late, duplicated, or out of order.
4. **You verify signatures** (HMAC-SHA256) on both, otherwise anyone could fake a success.
5. **You handle "money received" idempotently.** Whichever message arrives first confirms the booking, and the others become no-ops.
6. **A reconciler job** asks Razorpay "was this order paid?" before giving seats away. This is the safety net if both messages were lost.
7. **Anything you cannot honour** (paid too late, paid twice, wrong amount) is **refunded automatically**.

## Glossary

| Term | Meaning | In this project |
|---|---|---|
| **Order** (`order_xxx`) | Created by your server at Razorpay before payment. It fixes the amount and currency. One order can have several payment attempts. | `Payment.razorpayOrderId` |
| **Payment** (`pay_xxx`) | One attempt by the user to pay an order. It can be `failed`, `authorized` or `captured`. | `Payment.razorpayPaymentId` holds the successful one |
| **Authorized** | The bank has approved and blocked the money, but it has not moved yet. | Not used directly; auto-capture skips this step |
| **Captured** | The money is actually taken from the customer. If an authorized payment is not captured, Razorpay refunds it automatically after a while. | `payment_capture=1` in `RazorpayGatewayClient.createOrder` |
| **Checkout** | Razorpay's payment popup (`checkout.js`). The user enters card or UPI details there, never on your site. | `static/checkout.html` |
| **Key id / key secret** | The API credentials. The key id is public (browser); the secret stays on the server only. | `payment.razorpay.key-id`, `key-secret` |
| **Checkout signature** | `HMAC_SHA256(key_secret, order_id + "\|" + payment_id)`. It proves the browser's "payment succeeded" message is real. | `RazorpaySignatureVerifier.isValidCheckoutSignature` |
| **Webhook** | An HTTP POST from Razorpay's servers to yours when something happens (payment captured, refund processed, ...). | `WebhookController` |
| **Webhook signature** | `HMAC_SHA256(webhook_secret, raw_body)` in the `X-Razorpay-Signature` header. | `RazorpaySignatureVerifier.isValidWebhookSignature` |
| **Idempotency** | Doing the same operation twice has the same effect as doing it once. This is essential, because every message can be repeated. | `Idempotency-Key` header, `WebhookEvent.eventId`, state checks in `onPaymentCaptured` |
| **Reconciliation** | Comparing your DB with the gateway's records and fixing differences. | `BookingExpiryReconciler` |
| **Refund** (`rfnd_xxx`) | Sending captured money back. It is asynchronous: you request it, and a webhook tells you when it is done. | `RefundService` |
| **Settlement** | Razorpay transferring collected money (minus fees) to the merchant's bank account, usually a couple of working days later. | Outside this code; seen on the Razorpay dashboard |
| **Paise** | 1 rupee = 100 paise. All amounts are integers in paise, so there are no rounding errors. | `amountPaise` fields |

## Three paths, one handler

| Path | Trigger | Reliability | Code |
|---|---|---|---|
| Browser callback | user finishes checkout | Lost if the tab is closed | `PaymentController.verify` |
| Webhook | Razorpay server | At-least-once (may duplicate or be late) | `WebhookController` / `WebhookService` |
| Reconciler | seat lock expired | Polls the Razorpay API, always works | `BookingExpiryReconciler` |

All three call **`PaymentService.onPaymentCaptured()`**. It is safe for concurrent and repeated calls for two reasons:
- It **locks the `Payment` row** (`SELECT ... FOR UPDATE`), so a callback and a webhook arriving at the same moment run one after the other.
- It **checks current state first**. If this payment was already processed, it does nothing.

## Golden rules (the whole project in 8 lines)

1. **The amount is computed on the server** from DB prices. Never trust the client.
2. **Store money in paise** (`long`). No floating point.
3. **Verify every signature** with a constant-time compare. Webhook HMAC is computed on the **raw body**.
4. **Never confirm on the browser's word alone**. Confirm only after signature verification or a webhook.
5. **One idempotent "payment captured" handler**, protected by a DB row lock.
6. **A failed payment is not terminal.** The user can retry until the seat lock expires.
7. **Before releasing seats, ask the gateway** whether it was paid (reconciliation).
8. **If you can't deliver, refund automatically.** Never keep money for a ticket you didn't issue.

---

[Previous: What is Razorpay and why a payment gateway](01-razorpay-and-payment-gateways.md) | [Back to README](../README.md) | [Next: Step-by-step real-life payment flow](03-payment-flow-walkthrough.md)
