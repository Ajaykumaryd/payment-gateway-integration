# What is Razorpay and why a payment gateway

## The problem in one line

Your movie app needs to take Rs 500 from Riya's bank account, by card, UPI, netbanking or a wallet, **safely, instantly and legally**, and tell your server it worked. Your app cannot talk to thousands of banks by itself. A payment gateway does that for you.

## What is a payment gateway?

A **payment gateway** is a service that sits between your app and the banking system. You call **one API**. It handles:

- every payment method (cards, UPI, netbanking, wallets, EMI, pay-later),
- talking to banks, card networks (Visa, Mastercard, RuPay) and NPCI (the organisation that runs UPI),
- security and compliance,
- telling you the result (callback + webhook),
- moving the money to your bank account (settlement),
- refunds and disputes.

Think of it like a **courier company for money**. You don't build your own trucks and roads. You hand over the parcel, track it, and get a delivery confirmation.

## What is Razorpay?

**Razorpay** is one of India's most widely used payment gateways (founded in 2014). It is regulated by the RBI as a **payment aggregator**, meaning it is both:

- the **tech pipe** (gateway): the checkout popup, APIs and webhooks, and
- the **money handler** (aggregator): it collects the money in its own regulated account and settles it to you.

So you only need a Razorpay account. You do **not** need a separate merchant agreement with each bank.

## Who is involved when Riya pays Rs 500

```mermaid
flowchart LR
    C[Riya<br/>customer] -->|pays on checkout popup| RZP[Razorpay<br/>gateway + aggregator]
    M[Movie app<br/>merchant, this project] -->|create order, refund| RZP
    RZP -->|webhook: payment.captured| M
    RZP -->|card payment| NET[Card network<br/>Visa / Mastercard / RuPay]
    RZP -->|UPI payment| NPCI[NPCI<br/>UPI network]
    NET --> IB[Riya's bank<br/>issuing bank]
    NPCI --> IB
    IB -->|approve / decline, OTP / UPI PIN| C
    RZP -->|settlement: money minus fee,<br/>a few working days later| MB[Movie app's bank account]
```

| Party | Role |
|---|---|
| Customer (Riya) | Pays. Authenticates with an OTP or UPI PIN at **her** bank. |
| Merchant (your app) | Sells tickets. Creates the order, verifies the result, issues the ticket. |
| Payment gateway (Razorpay) | Shows checkout, routes the payment, reports the result, settles the money. |
| Card network / NPCI | The "roads" between banks, for cards and UPI respectively. |
| Issuing bank | Riya's bank. Approves or declines, then debits her account. |
| Acquiring / partner bank | The bank on the merchant side that Razorpay works with to receive the money. You don't deal with it directly. |

## What problems Razorpay solves for you

| Problem | Without a gateway | With Razorpay |
|---|---|---|
| **Many payment methods** | Integrate each bank, each wallet and UPI separately | One API and one checkout popup |
| **Card security (PCI-DSS)** | Card numbers touch your servers, so you need a costly PCI-DSS certification and security audits | Card details are typed into Razorpay's page, so your server never sees them |
| **RBI rules** (tokenization, 2FA, data storage) | You must implement and keep up with them yourself | Razorpay handles them |
| **OTP / 3-D Secure / UPI PIN flows** | Build the bank redirects yourself | Built into checkout |
| **Knowing the payment succeeded** | Poll banks, or trust the user | Signed callback + signed webhook + a status API |
| **Getting the money** | Collect from each channel separately | One settlement to your bank account |
| **Refunds** | Manual bank transfers | One API call plus a `refund.processed` webhook |
| **Fraud** | Build your own risk checks | Built-in risk engine |
| **Reports and reconciliation** | Spreadsheets | Dashboard, reports and APIs |
| **Disputes / chargebacks** | Handle them with each bank | Managed from the dashboard |

## What would happen if there were no payment gateway?

Take a 7 PM show with 500 people booking in the same 10 minutes. You would be left with one of these options:

### Option A: "Pay to this UPI QR and upload a screenshot"
- **No automatic confirmation.** Someone must check each screenshot against the bank statement.
- **Fake screenshots** are easy to make, so you either lose money or delay every ticket.
- **Seats can't be held fairly.** You don't know who really paid, or when.
- **Wrong amounts** (Rs 50 instead of Rs 500) must be noticed by a human.
- **Refunds** become manual transfers, one by one.
- This doesn't scale past a handful of bookings a day.

### Option B: Integrate directly with banks and card networks
- Separate technical and legal agreements with **each bank** and with NPCI.
- **PCI-DSS Level 1** certification to handle card data: expensive, with yearly audits.
- RBI does not allow ordinary merchants to store card numbers, so you would need tokenization.
- Months of work before taking the first rupee, plus a team to maintain it.
- Only very large companies do this, and even they often still use gateways.

### What it means for this project
Without a gateway, everything in this repo that **verifies** payment (signatures, webhooks, reconciliation, automatic refunds) has nothing trustworthy to verify against. The gateway is the **source of truth for money**. Your app is the source of truth for **seats and bookings**. This project is about keeping the two in sync.

## What it costs

Gateways charge a **fee per successful transaction**, usually a small percentage of the amount (around 2% for standard domestic payments, plus GST). Some methods are cheaper or free (UPI pricing is regulated), and international cards cost more. Fees are deducted before settlement. Check each provider's current pricing page; it changes.

## Other payment gateways you can use

### India

| Gateway | Notes |
|---|---|
| **Razorpay** | Developer-friendly APIs and docs, many products (subscriptions, payment links, payouts). Used in this project. |
| **PayU** | One of the oldest in India, widely used by large merchants. |
| **Cashfree Payments** | Strong in payouts and fast settlements, clean APIs. |
| **PhonePe Payment Gateway** | Strong UPI success rates, backed by PhonePe. |
| **Paytm Payment Gateway** | Large wallet and UPI user base. |
| **CCAvenue** | Long-standing, many payment options, common with traditional businesses. |
| **BillDesk** | Popular for utility bills, government and banking payments. |
| **Juspay** | A payment **orchestrator**: sits on top of several gateways and routes each payment to the one most likely to succeed. Used by large apps. |

### Global

| Gateway | Notes |
|---|---|
| **Stripe** | The global developer favourite (US, EU and more). Availability for Indian businesses is limited. |
| **PayPal / Braintree** | Strong for international and cross-border customers. |
| **Adyen** | Enterprise, single platform across many countries. |
| **Checkout.com** | Enterprise, global card processing. |
| **Square** | In-person and online payments for small businesses (US and some other countries). |

### How to choose
- **Where are your customers?** India-only: Razorpay, PayU, Cashfree, PhonePe. Global: Stripe, Adyen, PayPal.
- **Which payment methods matter?** For Indian movie tickets, UPI success rate is the most important.
- **Fees and settlement time.**
- **Developer experience:** docs, test mode, SDKs, webhooks.
- **Extra products:** subscriptions, payouts, payment links.
- **Big apps often use two or more gateways**, so they can switch if one is down.

## The same ideas exist in every gateway

The flow in this project (server-side order, checkout, signed callback, signed webhook, reconciliation, refund) is **not specific to Razorpay**. Only the names change:

| Concept | Razorpay | Stripe | PayU / Cashfree (roughly) |
|---|---|---|---|
| Server creates the payment request | Order | PaymentIntent / Checkout Session | Transaction / Order |
| Result to the browser | Checkout handler with a signature | Redirect / client confirmation | Redirect with a hash |
| Server-to-server notification | Webhook + `X-Razorpay-Signature` | Webhook + `Stripe-Signature` | Webhook / S2S callback with a signature or hash |
| Ask "is it paid?" | Fetch order payments | Retrieve PaymentIntent | Status / verify API |
| Refund | Refund API + `refund.processed` | Refund API + `charge.refunded` | Refund API + webhook |

In this codebase, changing the gateway means:
1. A new implementation of `PaymentGatewayClient` (create order, fetch payments, refund).
2. Matching signature checks in `RazorpaySignatureVerifier`.
3. Mapping that gateway's webhook event names in `WebhookService`.

`BookingService`, `PaymentService.onPaymentCaptured`, the reconciler and all the scenario handling stay the same. That is the point of keeping the gateway behind an interface.

---

[Back to README](../README.md) | [Next: Core concepts and golden rules](02-core-concepts.md)
