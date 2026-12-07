# Payment gateway interview questions (scenario based)

30 "what happens if..." questions that interviewers ask about payment integrations. They are general (any app, any gateway), not only about this project.

Each question has:
- **Short answer**: what to say first in the interview.
- **Example**: a concrete situation.
- **How to handle it**: the actual design.
- **In this project**: where it is implemented, if it is.

> **Master answer.** Most of these questions have the same core answer. Say it early, then go into detail:
> "The gateway is the source of truth for money. I never trust the browser. I verify signatures, process webhooks idempotently, keep a reconciliation job as a safety net, and refund automatically when I can't deliver."

## Contents

**A. Our system fails while money moves**
1. [Money is deducted (or auto-pay runs), but our service is down](#1-money-is-deducted-or-auto-pay-runs-but-our-service-is-down)
2. [User says "money deducted but booking failed"](#2-user-says-money-deducted-but-booking-failed)
3. [Our server crashes halfway through processing a successful payment](#3-our-server-crashes-halfway-through-processing-a-successful-payment)
4. [The webhook endpoint keeps failing for hours](#4-the-webhook-endpoint-keeps-failing-for-hours)
5. [Booking service is down but payment service is up (microservices)](#5-booking-service-is-down-but-payment-service-is-up-microservices)
6. [The database is down when the webhook arrives](#6-the-database-is-down-when-the-webhook-arrives)

**B. The gateway, the network or the bank fails**

7. [Payment gateway is down when the user clicks Pay](#7-payment-gateway-is-down-when-the-user-clicks-pay)
8. [Create-order API call times out: was the order created?](#8-create-order-api-call-times-out-was-the-order-created)
9. [Payment is stuck in "pending" (UPI pending, bank slow)](#9-payment-is-stuck-in-pending-upi-pending-bank-slow)
10. [Payment authorized but never captured](#10-payment-authorized-but-never-captured)
11. [User's internet drops right after paying](#11-users-internet-drops-right-after-paying)

**C. Duplicates and ordering**

12. [Same webhook delivered twice](#12-same-webhook-delivered-twice)
13. [Webhook arrives before the browser callback (out of order)](#13-webhook-arrives-before-the-browser-callback-out-of-order)
14. [User clicks Pay twice](#14-user-clicks-pay-twice)
15. [User pays twice for the same order (two tabs / two UPI apps)](#15-user-pays-twice-for-the-same-order-two-tabs--two-upi-apps)
16. [A "failed" event arrives after a "success" event](#16-a-failed-event-arrives-after-a-success-event)

**D. Inventory and timing**

17. [Two users try to book the same seat at the same moment](#17-two-users-try-to-book-the-same-seat-at-the-same-moment)
18. [Payment succeeds after the seat hold expired](#18-payment-succeeds-after-the-seat-hold-expired)
19. [Flash sale: 1 lakh users at 10:00 AM for a big movie release](#19-flash-sale-1-lakh-users-at-1000-am-for-a-big-movie-release)

**E. Security and fraud**

20. [User changes the amount in the browser](#20-user-changes-the-amount-in-the-browser)
21. [Someone sends a fake "payment success" to our API](#21-someone-sends-a-fake-payment-success-to-our-api)
22. [Someone sends a fake webhook](#22-someone-sends-a-fake-webhook)
23. [API key secret is leaked](#23-api-key-secret-is-leaked)

**F. Refunds, disputes and money matching**

24. [Refund API call times out: did the refund happen?](#24-refund-api-call-times-out-did-the-refund-happen)
25. [Refund fails at the bank](#25-refund-fails-at-the-bank)
26. [Partial refund with a cancellation fee](#26-partial-refund-with-a-cancellation-fee)
27. [Customer raises a chargeback / dispute](#27-customer-raises-a-chargeback--dispute)
28. [Our DB says 1,000 payments, the settlement report says 998](#28-our-db-says-1000-payments-the-settlement-report-says-998)

**G. Auto-pay and design**

29. [Auto-pay (subscription) charge fails or our service misses it](#29-auto-pay-subscription-charge-fails-or-our-service-misses-it)
30. [How do you support a second gateway or switch gateways?](#30-how-do-you-support-a-second-gateway-or-switch-gateways)

[Bonus: how do you test all of this without real money?](#bonus-how-do-you-test-all-of-this-without-real-money)

---

## A. Our system fails while money moves

### 1. Money is deducted (or auto-pay runs), but our service is down

**Short answer:** The money is safe at the gateway. When we come back up, we find out about it in two ways: the gateway **retries the webhook**, and our **reconciliation job** asks the gateway for the status. Then we either deliver the product or refund.

**Example:** Riya pays Rs 500 at 7:01. Our servers are down from 7:00 to 7:20 for a bad deployment. Her browser callback fails and the webhook fails.

**How to handle it:**
- **Before payment**, save the order in our DB (`PENDING`) with the gateway `order_id`. Then we always know what to check later.
- **Webhooks are retried** by the gateway for many hours (Razorpay retries for about 24 hours), so we process them when we're back.
- **A reconciliation job** runs every few minutes: "for all `PENDING` orders older than X, ask the gateway: paid?". If paid, confirm. If not, expire.
- **If we can't deliver any more** (seat sold, show started), **auto-refund**.
- **The user's screen** shows "Payment processing, we'll confirm in a few minutes", never "Failed".
- **For auto-pay (subscriptions):** the same idea. The gateway sends `subscription.charged` (or similar) and retries it. The reconciler fetches the subscription's invoices or payments and extends the plan.

**In this project:** `BookingExpiryReconciler`, `PaymentService.reconcileAndExpire`, `WebhookService` (returns 500 on error so the gateway retries).

---

### 2. User says "money deducted but booking failed"

**Short answer:** Usually one of three things: the payment is still pending, our system missed the success, or the money was only authorized (blocked) and will be released. We check the gateway first and never tell the user "failed" just because our DB says so.

**Example:** A support ticket says "Rs 500 debited, app shows failed".

**How to handle it:**
1. **Look up the order** by `order_id` or the user's booking, then check the **gateway status**, not just our DB.
2. **Captured at the gateway, but not confirmed by us:** the reconciler should fix it. If the seat is gone, refund.
3. **Authorized but not captured:** the bank released it, or will release it automatically.
4. **Failed at the gateway:** the bank may show a temporary debit that reverses in a few days. Tell the user that clearly.
- **Prevent it:** show a "processing" state, and have a status page the user can refresh (`GET /bookings/{id}`).

**In this project:** `GET /api/bookings/{id}` shows the booking status, payment status, failed attempts and refunds.

---

### 3. Our server crashes halfway through processing a successful payment

**Short answer:** Everything for one payment happens in **one DB transaction**. If we crash, it rolls back, the webhook gets no 200, the gateway retries, and our idempotent handler processes it cleanly.

**Example:** We set the booking to `CONFIRMED`, then crash before marking the seats `BOOKED`.

**How to handle it:**
- Booking status, seat status, payment status and the "webhook processed" record all go in **one transaction**. It's all or nothing.
- **Return 200 to the gateway only after commit.**
- **Make the handler idempotent**, so a retry after a partial failure is safe.
- For side effects outside the DB (email, SMS), use an **outbox table**: write "send ticket email" in the same transaction, and a separate worker sends it.

**In this project:** `WebhookService.handle` is `@Transactional`. The `WebhookEvent` row is saved in the same transaction, so it rolls back too.

---

### 4. The webhook endpoint keeps failing for hours

**Short answer:** Webhooks are not guaranteed forever. Gateways stop retrying after some time and may even disable the endpoint after repeated failures. So **reconciliation is mandatory**, along with **alerts** on webhook failures.

**Example:** A bad deployment returns 500 for every webhook for 30 hours.

**How to handle it:**
- **Reconciliation job:** pull payment status from the gateway API for all pending orders.
- **Alerting:** alert on webhook error rate and on "pending orders older than 15 minutes".
- **Recovery:** after the fix, re-enable the webhook in the dashboard, and run the reconciler over the affected time window.
- **Keep the webhook handler thin:** verify, store, return 200, then process asynchronously. Then a bug in processing doesn't break delivery.

---

### 5. Booking service is down but payment service is up (microservices)

**Short answer:** The payment service records the success and publishes an event (`PaymentCaptured`) to a **queue** (Kafka, RabbitMQ or SQS). The booking service consumes it when it comes back. Consumers must be idempotent.

**Example:** The payment service gets the webhook while the booking service is restarting.

**How to handle it:**
- **Payment service:** in one transaction, save the payment and write the event to an **outbox table**. A relay then publishes it to the queue. That way the event is never lost, even if the queue is down.
- **Booking service:** consumes `PaymentCaptured` and confirms the booking. It handles the same event twice safely, using the event id or by checking current state.
- **If the booking can't be confirmed** (seat gone), publish `BookingFailed`. The payment service refunds. This is a **saga** with a compensating action.

---

### 6. The database is down when the webhook arrives

**Short answer:** We can't save, so we return 5xx and the gateway retries later. We never return 200 for something we didn't store.

**How to handle it:**
- Return 500 or 503, and the gateway retries.
- For extra safety, put the raw webhook in a durable queue first, then process it from there once the DB is back.
- The reconciler covers anything that is still missed.

---

## B. The gateway, the network or the bank fails

### 7. Payment gateway is down when the user clicks Pay

**Short answer:** Don't lock inventory forever and don't leave half-created data. Roll back and show "try again". Bigger apps fail over to a second gateway.

**Example:** Razorpay's create-order API returns 503 at peak time.

**How to handle it:**
- Create the order **inside the same transaction** as the seat hold, or release the seats if creation fails.
- Use **timeouts plus a circuit breaker** (for example Resilience4j), so threads don't hang and pile up.
- **Retry a limited number of times**, with backoff.
- **Multiple gateways:** route to the backup gateway when the primary's error rate is high.

**In this project:** `BookingService.createBooking` is one transaction. If the gateway fails, the seats stay `AVAILABLE` and the user gets 502 (`GlobalExceptionHandler`).

---

### 8. Create-order API call times out: was the order created?

**Short answer:** We don't know, and that's fine. An order without a payment costs nothing. Either retry with the same `receipt` (our booking id) and match by it, or create a new order. Only the order the user actually pays against matters.

**How to handle it:**
- Pass our booking id as `receipt` (or an idempotency key, if the gateway supports one).
- On retry, you can search orders by `receipt` before creating a new one.
- Unpaid orders simply never get paid. No cleanup is needed.

---

### 9. Payment is stuck in "pending" (UPI pending, bank slow)

**Short answer:** Pending is not failure. Keep the booking pending, tell the user, and wait for the final webhook or a status check. If it finally succeeds after we released the seat, refund.

**Example:** UPI shows "Payment pending" for 3 minutes because the bank server is slow.

**How to handle it:**
- Booking stays `PENDING_PAYMENT`, and the UI shows "Waiting for bank confirmation".
- Wait for the webhook (`payment.captured` / `payment.failed`), with the reconciler as backup.
- **Hold time vs. pending time:** if it succeeds after the hold expired, refund it (see question 18).

---

### 10. Payment authorized but never captured

**Short answer:** Authorized means the bank has *blocked* the money, but it hasn't moved. If we don't capture it, the gateway refunds or releases it automatically after a few days. For instant-delivery products, use **auto-capture**.

**Example:** A hotel authorizes Rs 5,000 at check-in and captures the real bill at check-out. A movie ticket should be captured immediately.

**How to handle it:**
- Movie tickets: `payment_capture = 1` (auto-capture) when creating the order.
- Manual capture (hotels, cabs): capture within the allowed window, or the money is auto-released.

**In this project:** `RazorpayGatewayClient.createOrder` sets `payment_capture = 1`.

---

### 11. User's internet drops right after paying

**Short answer:** Our server finds out through the webhook anyway. When the user reopens the app, they see the real status from our server.

**How to handle it:**
- Never depend on the browser callback alone.
- The "My bookings" page reads the status from the server.
- Optionally, notify the user (SMS or email) when the booking is confirmed by the webhook.

**In this project:** Scenario "browser closed, webhook confirms" (test `userClosesBrowser_webhookConfirms`).

---

## C. Duplicates and ordering

### 12. Same webhook delivered twice

**Short answer:** Webhooks are delivered **at least once**, so duplicates are normal. Store the event id with a unique constraint, ignore repeats, and **also** make the business logic idempotent.

**How to handle it:**
- Store the `X-Razorpay-Event-Id` (or the gateway's equivalent) in a table with a **unique** index.
- Already seen? Return 200 and do nothing.
- Second layer: the handler checks state ("is this payment already processed?"), so even a different event about the same payment is harmless.

**In this project:** the `WebhookEvent` table, plus state checks in `PaymentService.onPaymentCaptured`.

---

### 13. Webhook arrives before the browser callback (out of order)

**Short answer:** Order doesn't matter. Both paths call the **same idempotent function**, under a **row lock**. Whoever comes first confirms; the second becomes a no-op.

**How to handle it:**
- One function, for example `onPaymentCaptured(orderId, paymentId, amount)`.
- `SELECT ... FOR UPDATE` on the payment row, so two requests at the same millisecond don't both confirm.
- Check state before changing it.

**In this project:** `PaymentRepository.lockByOrderId`, `PaymentService.onPaymentCaptured`.

---

### 14. User clicks Pay twice

**Short answer:** Use an **idempotency key**. The frontend sends the same key for the same click or attempt, and the server returns the existing booking and order instead of creating new ones.

**Example:** A slow network leads the user to tap "Pay" three times.

**How to handle it:**
- `Idempotency-Key` header, stored with a unique constraint.
- Disable the button after the first click (UX helps, but never rely on it alone).

**In this project:** `Booking.idempotencyKey`, `BookingService.createBooking` (test `doubleClickSameIdempotencyKey_sameOrderReturned`).

---

### 15. User pays twice for the same order (two tabs / two UPI apps)

**Short answer:** Keep the first successful payment and **refund the second automatically**.

**How to handle it:**
- When a captured payment arrives for an order that already has a different captured payment, it's a duplicate, so refund it.
- Make sure one payment can never be refunded twice (unique on `payment_id` in the refunds table).

**In this project:** the `DUPLICATE_PAYMENT` branch in `onPaymentCaptured` (test `userPaysTwiceForSameOrder_secondPaymentRefunded`).

---

### 16. A "failed" event arrives after a "success" event

**Short answer:** Never move backwards in the state machine. Once a payment is `CAPTURED`, a later "failed" event (from an earlier attempt) must not downgrade it.

**How to handle it:**
- Define allowed transitions (`CREATED → FAILED → CAPTURED`, but never `CAPTURED → FAILED`).
- Check the current state before applying an event.

**In this project:** `PaymentService.onPaymentFailed` only updates when the status is `CREATED` or `FAILED`.

---

## D. Inventory and timing

### 17. Two users try to book the same seat at the same moment

**Short answer:** Lock the seat rows when the user clicks Pay (`SELECT ... FOR UPDATE`, or optimistic locking with a version column). The first request gets the seat; the second gets "seat taken".

**How to handle it:**
- A pessimistic lock in the DB, or a Redis lock with a TTL for very high traffic.
- Hold the seat for a limited time (for example 10 minutes) while the user pays.
- A unique constraint (`show_id + seat_id` in a bookings table) as a last line of defence.

**In this project:** `ShowSeatRepository.lockSeats`, `SeatService.lockAvailableSeats` (test `twoUsersSameSeat_secondGetsConflict`).

---

### 18. Payment succeeds after the seat hold expired

**Short answer:** We may have already given the seat to someone else, so we **cannot confirm**. Refund automatically and tell the user.

**Example:** The hold ends at 7:10, the seat is released and sold to Rahul at 7:10:30, and Riya's slow UPI payment succeeds at 7:11.

**How to handle it:**
- Before releasing seats, **ask the gateway** whether the order was paid (this avoids most of these cases).
- If money still arrives late, refund with reason `LATE_PAYMENT`.
- Alternative policy: if the seat is still free, confirm anyway. That's a business decision; mention it in the interview.

**In this project:** the `LATE_PAYMENT` branch in `onPaymentCaptured`, and the check-before-expire step in `reconcileAndExpire`.

---

### 19. Flash sale: 1 lakh users at 10:00 AM for a big movie release

**Short answer:** Protect inventory and the gateway. Queue the users, hold seats with short TTLs, rate-limit, and process webhooks asynchronously.

**How to handle it:**
- **A virtual waiting room / queue** in front of seat selection.
- **Seat holds in Redis with a TTL** instead of long DB locks.
- **Rate-limit** create-order calls; the gateway also has rate limits.
- **Webhooks:** verify, push to a queue, return 200 fast, and process with workers.
- **Scale the reconciler**, and alert on pending counts.

---

## E. Security and fraud

### 20. User changes the amount in the browser

**Short answer:** The amount is **always calculated on the server** from DB prices and fixed in the gateway order. The browser never sends the amount we charge.

**Example:** A user edits JavaScript to make Rs 500 into Rs 1.

**How to handle it:**
- Server computes the price, then creates the order with that amount. Checkout uses that `order_id`.
- On success, **compare the captured amount with the order amount**. If they differ, don't confirm, and refund.

**In this project:** `BookingService.createBooking` computes from `ShowSeat.pricePaise`. The `AMOUNT_MISMATCH` branch handles a mismatch.

---

### 21. Someone sends a fake "payment success" to our API

**Short answer:** We verify the **signature**: `HMAC_SHA256(key_secret, order_id|payment_id)`. Without the secret, nobody can produce a valid one, so fakes get 400.

**How to handle it:**
- Verify the signature on the server with a **constant-time compare**.
- Better still, also confirm through the webhook or the gateway's status API before delivering high-value items.

**In this project:** `RazorpaySignatureVerifier.isValidCheckoutSignature` (test `forgedCallbackSignature_rejected`).

---

### 22. Someone sends a fake webhook

**Short answer:** Verify the webhook signature header (`X-Razorpay-Signature`, or `Stripe-Signature` on Stripe) using the **webhook secret** over the **raw request body**. If it doesn't match, return 400.

**How to handle it:**
- Use the raw body string. Re-serialized JSON changes the bytes and breaks the signature.
- Optional extras: allow-list the gateway's IPs, and reject old timestamps (some gateways sign a timestamp to stop replays).

**In this project:** `RazorpaySignatureVerifier.isValidWebhookSignature`. `WebhookController` reads the body as a raw `String`.

---

### 23. API key secret is leaked

**Short answer:** **Rotate the keys immediately** in the gateway dashboard, update the servers, and check for suspicious refunds or API calls.

**How to handle it:**
- Keep secrets in a vault or environment variables, never in git or frontend code.
- Only the public `key_id` goes to the browser.
- Use separate keys for test and live, and limit who can see live keys.
- After rotation, review the logs for refunds or payouts you didn't make.

**In this project:** secrets come from environment variables (`RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`). The browser gets only `key_id`.

---

## F. Refunds, disputes and money matching

### 24. Refund API call times out: did the refund happen?

**Short answer:** Don't blindly retry, or you might refund twice. Save the **refund intent first**, then on retry **ask the gateway for the payment's refunds** before creating a new one.

**How to handle it:**
1. Save `Refund(status = REQUESTED)` in the DB.
2. Call the refund API.
3. On a timeout, the next attempt **fetches existing refunds for that payment** from the gateway. If one exists, store its id. If not, create it.
4. A unique constraint on `payment_id` in our refunds table stops double refunds from our side.
- The final status comes from the `refund.processed` / `refund.failed` webhook.

**In this project:** the unique `Refund.razorpayPaymentId` column, and the check for an existing refund in `RefundService.initiate`.

---

### 25. Refund fails at the bank

**Short answer:** Mark it `FAILED`, alert ops, and retry, or pay out another way (for example a bank transfer after contacting the customer).

**Example:** The customer's card was closed or the account was frozen.

**How to handle it:**
- Handle the `refund.failed` webhook.
- Keep a dashboard of failed refunds, plus a retry job.
- Tell the customer and ask for alternate details if needed.

**In this project:** `RefundService.onRefundFailed` (test `refundFailsAtBank_markedForManualAction`).

---

### 26. Partial refund with a cancellation fee

**Short answer:** Refund `amount - fee` using a **partial refund**. Store each refund separately, and make sure the total refunded never exceeds the amount captured.

**Example:** A Rs 500 ticket, cancelled 2 hours before the show, with a Rs 50 fee, gets a Rs 450 refund.

**How to handle it:**
- Calculate the fee from a policy (time before show, ticket type).
- Call refund with `amount = 45000` (paise).
- Check `sum(refunds) <= captured amount`.

---

### 27. Customer raises a chargeback / dispute

**Short answer:** The customer complains to their bank, and the gateway notifies us (for example a `payment.dispute.created` webhook). We submit **evidence** before the deadline, or accept the dispute.

**Example:** "I didn't watch the movie, refund me", sent to the bank instead of to us.

**How to handle it:**
- Keep evidence: booking logs, IP and device, ticket scan at the gate, emails sent.
- Respond inside the gateway's dashboard or API before the deadline.
- Mark the booking as disputed, and track the money that is on hold.

---

### 28. Our DB says 1,000 payments, the settlement report says 998

**Short answer:** Run a **daily reconciliation** that matches our records with the gateway's settlement report, payment by payment, and investigate every mismatch.

**How to handle it:**
- Download the settlement or payments report via the API each day.
- Match on `payment_id`, comparing amount, fee and status.
- Common causes: refunds or chargebacks deducted from settlement, payments captured but not confirmed by us, timezone cut-offs, or fees.
- Flag mismatches to finance, and auto-fix the ones you can (for example confirm or refund missed payments).

---

## G. Auto-pay and design

### 29. Auto-pay (subscription) charge fails or our service misses it

**Short answer:** Subscriptions run on a **mandate**: the customer approves it once, and the gateway charges automatically on schedule. We react to webhooks (charged, failed, halted), retry failed charges for a few days (**dunning**), and reconcile in case we missed an event.

**Example:** A movie streaming plan auto-debits Rs 199 every month. In month 3 the card has insufficient balance, and our server is down when the success webhook for month 4 arrives.

**How to handle it:**
- **Success** (`subscription.charged` or similar): extend the plan. It must be idempotent, so we never extend twice for one charge.
- **Failure:** the gateway retries per its settings. Keep the user in a **grace period**, and email or SMS them to update the payment method.
- **Halted / cancelled after retries:** downgrade or stop the service.
- **We were down:** the webhook is retried, and the reconciler fetches the subscription's latest invoices or payments and fixes access.
- **India-specific:** RBI rules require customer consent for the mandate and a **pre-debit notification** before each recurring charge. The gateway usually handles this.

---

### 30. How do you support a second gateway or switch gateways?

**Short answer:** Put the gateway behind an **interface**: create order, verify, fetch status, refund. Business logic depends on the interface, not on Razorpay classes.

**How to handle it:**
- Implement `PaymentGatewayClient` for each gateway (Razorpay, PayU, Cashfree).
- Use a separate webhook endpoint and signature verifier per gateway.
- Store `gateway_name` with each payment, so refunds and reconciliation go to the right one.
- A **router** chooses a gateway per payment (by success rate, cost or method). Tools like Juspay do this as a service.

**In this project:** the `PaymentGatewayClient` interface, with `RazorpayGatewayClient` and `FakeGatewayClient` implementations.

---

## Bonus: how do you test all of this without real money?

**Short answer:** Use the gateway's **test mode** (test keys, test cards, test UPI ids), a **fake gateway / simulator** for automated tests, and tools like ngrok to receive webhooks locally.

**In this project:** fake mode plus `/simulate` endpoints, and `PaymentScenariosTest` runs 15 scenarios automatically. See [Running and testing](07-running-and-testing.md).

---

## One-page cheat sheet

| If the interviewer says... | Key words to use |
|---|---|
| "Server down / crashed / missed it" | webhook retry, reconciliation job, gateway is the source of truth, transaction, return 200 only after commit |
| "Duplicate / twice / retry" | idempotency key, unique constraint, event id, state check, at-least-once delivery |
| "Same time / race" | row lock (`SELECT FOR UPDATE`), optimistic locking, single handler |
| "Late / expired / can't deliver" | auto-refund, compensating action, saga |
| "Fake / tampered / hacked" | server-side amount, HMAC signature, raw body, constant-time compare, key rotation |
| "Microservices" | outbox pattern, event queue, idempotent consumer, saga |
| "Money doesn't match" | daily settlement reconciliation, match by payment_id |
| "Auto-pay" | mandate, dunning, grace period, pre-debit notification, idempotent extension |

---

[Previous: What production adds](08-production-notes.md) | [Back to README](../README.md)
