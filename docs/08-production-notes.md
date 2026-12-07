# What production adds

This project keeps some things deliberately simple. Here is what a production system would change.

- **External call inside a DB transaction** (`createOrder`, `createRefund`). This is fine here. At scale, use an outbox / two-step flow so DB locks aren't held during network calls.
- **The reconciler runs only at expiry.** Production also runs a periodic job that retries `FAILED` refunds and compares daily Razorpay settlement reports against the DB.
- **Seat hold uses DB row locks.** High-traffic systems often use Redis with a TTL for holds.
- **Webhook processing is synchronous.** At scale, store the event, return 200 fast, and process it from a queue.
- **H2 in-memory DB.** Swap to MySQL/Postgres by changing the datasource. The pessimistic locks work the same way.

---

[Previous: Running and testing](07-running-and-testing.md) | [Back to README](../README.md) | [Next: Interview questions (scenario based)](09-interview-scenario-questions.md)
