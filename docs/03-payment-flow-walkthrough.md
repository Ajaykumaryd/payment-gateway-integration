# Step-by-step real-life payment flow

Story: **Riya books seats A1 and A2 (Rs 250 each) for Inception at 7:00 PM.**
Each step lists what Riya sees, what the server does, what changes in the database, and what can go wrong.

### Step 1: Riya opens the seat map (7:00:00)

- **She sees:** the seat layout, with A1 and A2 free.
- **Frontend calls:** `GET /api/shows/1/seats`
- **Server:** reads `ShowSeat` rows. Nothing is changed.
- **DB:** unchanged.

Seats are **not** reserved just because she is looking at them. Reservation starts only when she clicks Pay.

### Step 2: Riya selects A1 + A2 and clicks "Pay Rs 500" (7:00:10). The seat lock happens here.

- **Frontend:** generates a random `Idempotency-Key` for this click and calls
  `POST /api/bookings {userId, showId: 1, seatIds: [1, 2]}`.
- **Server** (`BookingService.createBooking`) does all of the following in **one DB transaction**:
  1. **Idempotency check.** Has this key been seen before? If yes, it returns the same booking and order and does nothing else (this covers double-clicks).
  2. **Lock the seat rows** with `SELECT ... FOR UPDATE`. If Rahul clicks the same seat at the same millisecond, his request waits here.
  3. **Check the seats are AVAILABLE.** If not, it returns `409 Seats already taken`.
  4. **Compute the amount from DB prices:** 25000 + 25000 = **50000 paise**. Any amount the browser sends is ignored.
  5. **Insert a `Booking`** with status `PENDING_PAYMENT` and `expiresAt = 7:10:10` (a 10-minute hold).
  6. **Mark the seats** `LOCKED` with `bookingId = 1`. Other users now see them as taken.
  7. **Call Razorpay "create order"** with amount 50000, `receipt=booking_1` and auto-capture on. Razorpay returns `order_ABC`.
  8. **Insert a `Payment`** with `order_ABC` and status `CREATED`.
  9. **Commit**, then respond with `{bookingId: 1, razorpayOrderId: order_ABC, razorpayKeyId, amountPaise: 50000, seatsHeldUntil: 7:10:10}`.

| Table | After step 2 |
|---|---|
| ShowSeat A1, A2 | `LOCKED`, bookingId = 1 |
| Booking 1 | `PENDING_PAYMENT`, expires 7:10:10 |
| Payment | order_ABC, `CREATED`, paymentId = null |

**What can go wrong:**
- **Rahul already holds A1:** Riya gets 409 and picks another seat.
- **Razorpay is down or times out:** the transaction rolls back, so the seats stay `AVAILABLE` and no booking exists. Riya gets 502 "please retry".
- **Riya double-clicks:** the same Idempotency-Key returns the same booking. She is not charged twice and no extra seats are locked.

### Step 3: The Razorpay popup opens and Riya pays (7:00:15 to 7:01:30)

- **Frontend:** `new Razorpay({key: key_id, order_id: order_ABC}).open()`. Only the **public** key id is in the browser. The secret never leaves the server.
- **Riya:** chooses UPI, card or netbanking on **Razorpay's** page. Our server is **not involved** here. Razorpay talks to the bank or UPI network directly.
- **DB:** unchanged, but the 10-minute timer is running.

**What can go wrong:**
- **She closes the popup:** nothing changes. Seats stay locked until 7:10:10, and she can click Pay again on the same order.
- **Card declined or UPI timeout:** Razorpay shows the error in the popup and lets her retry with another method. Razorpay also sends a `payment.failed` webhook. We record `Payment = FAILED, failedAttempts = 1`, but **the booking stays `PENDING_PAYMENT`** because a failed attempt is not the end.

### Step 4: The bank approves and Razorpay captures the money (7:01:30)

- Razorpay creates payment `pay_XYZ`. Because the order has auto-capture on, the money is **captured** at once.
- **At this moment Razorpay knows Riya paid, but our DB still says `PENDING_PAYMENT`.** The next steps sync our DB with Razorpay.

### Step 5: Browser callback, the fast path (7:01:31)

- **Razorpay popup:** gives the browser `{razorpay_order_id, razorpay_payment_id, razorpay_signature}`.
- **Frontend calls:** `POST /api/payments/verify` with those 3 values.
- **Server** (`PaymentService.verifyCheckoutCallback`):
  1. **Verifies the signature:** `HMAC_SHA256(key_secret, "order_ABC|pay_XYZ") == signature`? If not, it returns 400. Without this check, anyone could POST a fake "I paid".
  2. **Locks the `Payment` row** (`SELECT ... FOR UPDATE`).
  3. **Calls `onPaymentCaptured`:** no payment is recorded yet, the amount matches, and the booking is still `PENDING_PAYMENT`, so it **confirms**.
- **She sees:** "Booking confirmed, A1 A2".

| Table | After step 5 |
|---|---|
| ShowSeat A1, A2 | `BOOKED` |
| Booking 1 | `CONFIRMED` |
| Payment | `CAPTURED`, paymentId = pay_XYZ |

**What can go wrong:**
- **Riya closes the tab or loses network right after paying:** this call never reaches us. The booking is still `PENDING_PAYMENT`, and step 6 fixes it.
- **Someone edits the values in DevTools:** the signature check fails, they get 400, and nothing changes.

### Step 6: Webhook, the reliable path (7:01:33, could also arrive before step 5)

- **Razorpay's server calls** `POST /api/webhooks/razorpay` with event `payment.captured` and headers `X-Razorpay-Signature` and `X-Razorpay-Event-Id`.
- **Server** (`WebhookService.handle`):
  1. **Verifies** `HMAC_SHA256(webhook_secret, raw body) == X-Razorpay-Signature`. If not, it returns 400.
  2. **Checks whether this event id is already in `WebhookEvent`.** If yes, it returns 200 and ignores it (this handles Razorpay re-sending).
  3. **Calls the same `onPaymentCaptured`:**
     - Step 5 already confirmed the booking, so this is a **no-op**.
     - If step 5 never happened (tab closed), **the booking is confirmed here**.
  4. **Saves the `WebhookEvent`** and returns 200.
- Razorpay also sends `order.paid` for the same payment, which is another no-op.

**What can go wrong:**
- **Our server is down or returns 500:** Razorpay retries the webhook (for up to 24 hours), and the first successful retry processes it.
- **Steps 5 and 6 arrive at the same instant:** the `Payment` row lock makes them run one after the other. The first confirms and the second sees it is done.

### Step 7: Ticket issued

- Once the booking is `CONFIRMED`, the app would send the e-ticket by email or SMS. That part is not implemented, but it would be triggered right where `onPaymentCaptured` sets `CONFIRMED`.

### Step 8: The seat-hold timer runs out (7:10:10). This only matters if steps 5 and 6 never happened.

- **The reconciler** (`BookingExpiryReconciler`, runs every 15 seconds) finds `PENDING_PAYMENT` bookings past `expiresAt`.
- **For each one** (`PaymentService.reconcileAndExpire`):
  1. **Locks the `Payment` row.**
  2. **Asks Razorpay:** "list payments for order_ABC".
  3. **If a `captured` payment is found** (both messages were lost): it calls `onPaymentCaptured` and the booking becomes **CONFIRMED**.
  4. **If nothing is captured:** Booking `EXPIRED`, Payment `EXPIRED`, seats `AVAILABLE`. Other users can book A1 and A2 now.

The key idea: **we never release seats without first asking Razorpay whether the order was paid.**

### Step 9: Late payment, money arrives after expiry (7:11:00)

Real case: Riya's UPI app was stuck. The payment succeeds at 7:11, but her booking expired at 7:10 and Rahul may already have bought A1.

- The **webhook** `payment.captured` arrives and `onPaymentCaptured` sees the booking is `EXPIRED`.
- It **cannot confirm** (the seats may be sold), so it **auto-refunds**:
  1. **Calls Razorpay "refund pay_XYZ, 50000"**, which returns `rfnd_123`.
  2. **Inserts `Refund`** with status `PENDING` and reason `LATE_PAYMENT`. Payment becomes `REFUND_INITIATED`.
- **Later** (minutes to hours), Razorpay sends the `refund.processed` webhook. Refund becomes `PROCESSED` and Payment becomes `REFUNDED`.
- Riya's bank shows the money back in about 5 to 7 working days. That delay is on the bank's side, not our code.

### Step 10: Riya cancels a confirmed booking (7:30)

- **Frontend calls:** `POST /api/bookings/1/cancel`
- **Server** (`BookingService.cancel`):
  1. **Locks the `Payment` row.**
  2. **Booking is `CONFIRMED`:** it sets `CANCELLED` and the seats go back to `AVAILABLE`.
  3. **Starts a refund** with reason `USER_CANCELLED`. Payment becomes `REFUND_INITIATED`.
- Then the `refund.processed` webhook makes the Refund `PROCESSED` and the Payment `REFUNDED`.
- **If the refund fails at the bank** (for example, a closed account), the `refund.failed` webhook marks the Refund `FAILED`, and ops must handle it manually.

### Whole timeline at a glance

| Time | Riya sees | Booking | Payment | Seats A1/A2 |
|---|---|---|---|---|
| 7:00:00 | Seat map | – | – | AVAILABLE |
| 7:00:10 | Clicks Pay | PENDING_PAYMENT | CREATED | LOCKED |
| 7:00:40 | Card declined | PENDING_PAYMENT | FAILED (1 attempt) | LOCKED |
| 7:01:30 | Pays with UPI | PENDING_PAYMENT | (captured at Razorpay only) | LOCKED |
| 7:01:31 | "Confirmed" (callback) | **CONFIRMED** | CAPTURED | BOOKED |
| 7:01:33 | – (webhook, no-op) | CONFIRMED | CAPTURED | BOOKED |
| 7:30:00 | Cancels | CANCELLED | REFUND_INITIATED | AVAILABLE |
| later | Money back | CANCELLED | REFUNDED | AVAILABLE |

If Riya never pays, the row at 7:10:10 reads: Booking `EXPIRED`, Payment `EXPIRED`, seats `AVAILABLE`.

---

[Previous: Core concepts and golden rules](02-core-concepts.md) | [Back to README](../README.md) | [Next: High-level design diagrams](04-diagrams.md)
