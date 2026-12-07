# Movie Ticket Booking + Razorpay Payment Gateway

A small Spring Boot project that shows **how a payment gateway integration really works**, using
movie ticket booking as the example. Every tricky case (browser closed, webhook lost, duplicate webhook,
late payment, double payment, wrong amount, forged signature, refunds) is handled in code and covered by a test.

Runs **without a Razorpay account** (built-in fake gateway + simulator). Switch to real Razorpay test keys with one property.

## Quick start

```bash
mvn test              # runs every payment scenario (15 tests)
mvn spring-boot:run   # starts on http://localhost:8080 in fake mode
```

## The flow in one picture

```mermaid
sequenceDiagram
    participant B as Browser
    participant S as Our Server
    participant R as Razorpay
    B->>S: 1. Book seats
    S->>S: lock seats for 10 min
    S->>R: 2. Create order (amount from DB)
    S-->>B: order_id
    B->>R: 3. User pays on Razorpay popup
    R-->>B: payment_id + signature
    B->>S: 4. Verify signature -> CONFIRMED
    R->>S: 5. Webhook (backup, idempotent)
    Note over S: 6. Reconciler asks Razorpay before releasing seats
```

## Documentation

Read in this order if you are new to payment gateways:

| # | Doc | What you'll learn |
|---|---|---|
| 1 | [What is Razorpay and why a payment gateway](docs/01-razorpay-and-payment-gateways.md) | What a gateway is, the problems it solves, what happens without one, Razorpay alternatives (PayU, Cashfree, Stripe, ...) |
| 2 | [Core concepts and golden rules](docs/02-core-concepts.md) | The 30-second mental model, a glossary (order, capture, signature, webhook, idempotency), and the 8 rules |
| 3 | [Step-by-step real-life payment flow](docs/03-payment-flow-walkthrough.md) | Riya locks seats, pays, gets confirmed, cancels: what happens in code and DB at each step |
| 4 | [High-level design diagrams](docs/04-diagrams.md) | Components, sequence diagrams, state machines, the `onPaymentCaptured` decision tree |
| 5 | [Every scenario and where it is handled](docs/05-scenarios.md) | 21 cases mapped to the exact class/method and test |
| 6 | [Code structure and entities](docs/06-code-structure.md) | Packages and why each entity exists |
| 7 | [Running and testing](docs/07-running-and-testing.md) | Curl commands for every scenario, and switching to real Razorpay test mode |
| 8 | [What production adds](docs/08-production-notes.md) | What was kept simple on purpose |
| 9 | [Interview questions (scenario based)](docs/09-interview-scenario-questions.md) | 30 "what if..." questions with short answers and examples: service down after auto-pay, duplicate webhooks, late payments, refunds, chargebacks, microservices, and more |

## Where to look in the code

- `service/PaymentService.java` is the heart: one idempotent handler for "money received".
- `security/RazorpaySignatureVerifier.java` contains both signature checks.
- `src/test/.../PaymentScenariosTest.java` runs every scenario, one test each.
