# Running and testing

## Quick start

No Razorpay account is needed. By default the app runs in **fake mode**: an in-memory gateway plus `/simulate` endpoints that play the user, the browser and Razorpay.

```bash
cd movie-ticket-payment
mvn test                  # runs all scenarios
mvn spring-boot:run       # starts on :8080 in fake mode
```

## Try the scenarios with curl (fake mode)

```bash
# See seats
curl localhost:8080/api/shows/1/seats

# 1. Book seats 1 and 2 -> note bookingId and razorpayOrderId
curl -X POST localhost:8080/api/bookings -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: abc-1' -d '{"userId":"u1","showId":1,"seatIds":[1,2]}'

ORDER=order_xxx   # paste from the response

# 2. Pick ONE way the "user" pays:
curl -X POST "localhost:8080/simulate/orders/$ORDER/pay"                                # happy path
curl -X POST "localhost:8080/simulate/orders/$ORDER/pay?callback=false"                 # browser closed
curl -X POST "localhost:8080/simulate/orders/$ORDER/pay?callback=false&webhook=false"   # both lost -> wait for expiry
curl -X POST "localhost:8080/simulate/orders/$ORDER/pay?tamper=true&webhook=false"      # forged signature
curl -X POST "localhost:8080/simulate/orders/$ORDER/pay?outcome=failure"                # card declined (then retry)
curl -X POST "localhost:8080/simulate/orders/$ORDER/pay?amountPaise=100"                # wrong amount

# 3. Check the result
curl localhost:8080/api/bookings/1

# Other scenarios
curl -X POST localhost:8080/simulate/webhooks/evt_xxx/resend               # duplicate webhook
curl -X POST localhost:8080/api/bookings/1/cancel                          # cancel (refund if paid)
curl -X POST "localhost:8080/simulate/refunds/rfnd_xxx?outcome=processed"  # or outcome=failed
```

To see expiry quickly: `mvn spring-boot:run -Dspring-boot.run.arguments="--booking.seat-lock-seconds=30"`.
DB console: http://localhost:8080/h2-console (JDBC URL `jdbc:h2:mem:moviedb`, user `sa`).

## With real Razorpay (test mode)

1. Get test keys from Razorpay Dashboard > Account & Settings > API Keys.
2. Add a webhook in Dashboard > Webhooks pointing to `https://<public-url>/api/webhooks/razorpay`
   (use ngrok for local) with events `payment.captured`, `payment.failed`, `order.paid`, `refund.processed`, `refund.failed`, and set a secret.
3. Run:
   ```bash
   export RAZORPAY_KEY_ID=rzp_test_xxx RAZORPAY_KEY_SECRET=xxx RAZORPAY_WEBHOOK_SECRET=xxx
   mvn spring-boot:run -Dspring-boot.run.arguments="--payment.gateway-mode=razorpay"
   ```
4. Open http://localhost:8080/checkout.html and pay with a Razorpay test card / UPI.

---

[Previous: Code structure and entities](06-code-structure.md) | [Back to README](../README.md) | [Next: What production adds](08-production-notes.md)
