# High-level design diagrams

## Components

```mermaid
flowchart LR
    U[User Browser] -- 1. POST /api/bookings --> API
    U -- 3. pays on popup --> RZP[(Razorpay)]
    U -- 4. POST /api/payments/verify --> API
    RZP -- 5. Webhook POST /api/webhooks/razorpay --> API
    API -- 2. create order / fetch payments / refund --> RZP

    subgraph Spring Boot App
      API[Controllers] --> BS[BookingService]
      API --> PS[PaymentService]
      API --> WS[WebhookService]
      WS --> PS
      WS --> RS[RefundService]
      PS --> RS
      BS --> SS[SeatService]
      PS --> SS
      JOB[BookingExpiryReconciler<br/>scheduled] --> PS
      BS & PS & RS & WS --> DB[(DB: Show, ShowSeat, Booking,<br/>Payment, Refund, WebhookEvent)]
    end
```

## Happy path (sequence)

```mermaid
sequenceDiagram
    participant B as Browser
    participant S as Our Server
    participant R as Razorpay

    B->>S: POST /api/bookings {seatIds} + Idempotency-Key
    S->>S: lock seats (SELECT FOR UPDATE), status LOCKED, hold 10 min
    S->>R: create Order(amount from DB, payment_capture=1)
    R-->>S: order_id
    S-->>B: {bookingId, order_id, key_id, amount}
    B->>R: open Checkout(order_id), user pays
    R-->>B: {payment_id, order_id, signature}
    B->>S: POST /api/payments/verify
    S->>S: verify HMAC(order_id|payment_id, key_secret)
    S->>S: onPaymentCaptured() -> Booking CONFIRMED, seats BOOKED
    S-->>B: CONFIRMED
    R->>S: webhook payment.captured (X-Razorpay-Signature)
    S->>S: verify HMAC(raw body, webhook_secret), already processed -> no-op
```

## State machines

```mermaid
stateDiagram-v2
    direction LR
    state "Booking" as BK {
      [*] --> PENDING_PAYMENT
      PENDING_PAYMENT --> CONFIRMED: payment captured
      PENDING_PAYMENT --> EXPIRED: lock timeout and Razorpay says not paid
      PENDING_PAYMENT --> CANCELLED: user cancels
      PENDING_PAYMENT --> FAILED: wrong amount captured (refunded)
      CONFIRMED --> CANCELLED: user cancels (refunded)
    }
```

```mermaid
stateDiagram-v2
    direction LR
    state "Payment" as PM {
      [*] --> CREATED
      CREATED --> FAILED: attempt failed
      FAILED --> FAILED: retry failed
      FAILED --> CAPTURED: retry succeeded
      CREATED --> CAPTURED
      CREATED --> EXPIRED: never paid
      FAILED --> EXPIRED: never paid
      CAPTURED --> REFUND_INITIATED: cancel / late / mismatch
      REFUND_INITIATED --> REFUNDED: refund.processed webhook
    }
```

Seat: `AVAILABLE -> LOCKED -> BOOKED`, and back to `AVAILABLE` on expiry, cancel, or failure.

## Browser closed and webhook lost: the reconciler saves the booking

```mermaid
sequenceDiagram
    participant B as Browser
    participant S as Our Server
    participant J as Reconciler job
    participant R as Razorpay

    B->>S: POST /api/bookings
    S->>R: create Order
    S-->>B: order_id (seats LOCKED, hold 10 min)
    B->>R: user pays
    R-->>B: success, but the tab is closed, so the callback never reaches us
    R--xS: webhook payment.captured (lost / our server was down)
    Note over S: Booking still PENDING_PAYMENT
    J->>S: every 15s: find PENDING bookings past expiresAt
    J->>R: fetch payments for order_id
    R-->>J: [pay_XYZ: captured]
    J->>S: onPaymentCaptured() -> CONFIRMED, seats BOOKED
```

## Late payment: refund instead of confirm

```mermaid
sequenceDiagram
    participant S as Our Server
    participant J as Reconciler job
    participant R as Razorpay

    J->>R: 7:10 fetch payments for order_id
    R-->>J: none captured
    J->>S: Booking EXPIRED, seats AVAILABLE
    R->>S: 7:11 webhook payment.captured (UPI was slow)
    S->>S: onPaymentCaptured: booking is EXPIRED, so it can't confirm
    S->>R: refund pay_XYZ
    R-->>S: rfnd_123 (Refund PENDING, Payment REFUND_INITIATED)
    R->>S: later: webhook refund.processed
    S->>S: Refund PROCESSED, Payment REFUNDED
```

## Decision inside `onPaymentCaptured`

Every path (callback, webhook, reconciler) ends up here.

```mermaid
flowchart TD
    A[payment captured: orderId, paymentId, amount] --> B{Order known?}
    B -- no --> X[log and ignore]
    B -- yes --> L[lock Payment row]
    L --> C{Payment already has a paymentId?}
    C -- same id --> N[no-op: already processed]
    C -- different id --> D[refund DUPLICATE_PAYMENT]
    C -- none --> E[save paymentId, status CAPTURED]
    E --> F{amount == order amount?}
    F -- no --> G[Booking FAILED, release seats, refund AMOUNT_MISMATCH]
    F -- yes --> H{Booking PENDING_PAYMENT?}
    H -- yes --> I[Booking CONFIRMED, seats BOOKED]
    H -- no, expired or cancelled --> K[refund LATE_PAYMENT]
```

For who is involved outside our app (banks, card networks, NPCI), see the ecosystem diagram in [What is Razorpay](01-razorpay-and-payment-gateways.md#who-is-involved-when-riya-pays-rs-500).

---

[Previous: Step-by-step real-life payment flow](03-payment-flow-walkthrough.md) | [Back to README](../README.md) | [Next: Every scenario and where it is handled](05-scenarios.md)
