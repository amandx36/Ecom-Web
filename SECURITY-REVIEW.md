# Payment Integration Security Review

**Overall verdict: NEEDS FIXES BEFORE GO-LIVE**

Scope reviewed: Razorpay checkout, order creation and verification, webhook handling, order/product models, server middleware, order lookup, and the related frontend checkout/order pages.

## Findings

| # | Severity | File | Lines | Vulnerability | Confidence |
|---|----------|------|-------|---------------|------------|
| 1 | 🟠 HIGH | `backend/src/controller/PaymentController.js` | 168-195 | Checkout verification fulfills an order after validating the checkout signature, but does not confirm the Razorpay payment is captured or validate its amount/currency against the MongoDB order. | 8/10 |
| 2 | 🟠 HIGH | `backend/src/controller/PaymentController.js` | 304-310 | `GET /orders/:id` returns the complete order document, including customer name, email, phone, address, and payment fields, without authentication. | 9/10 |
| 3 | 🟡 MEDIUM | `backend/src/controller/PaymentController.js` | 89-139, 47-69, 296-299 | Stock is checked when creating the payment order but not reserved. Concurrent checkouts can both succeed; a later fulfillment can fail after payment capture, leaving a paid order unfulfilled without a compensation/refund path. | 9/10 |

### Critical (Blockers)

No confirmed Critical findings.

### High (Security/Data Integrity)

#### 1. Fulfillment does not confirm captured funds

A valid checkout HMAC binds the payment ID to the Razorpay order ID, but the code should also confirm the payment resource is captured and that its amount and currency match the server-side order before calling `fulfillOrderAtomically`.

**Patch:** Replace the section after successful HMAC verification in `verifyPayment` with the following checks, then pass the verified order through the existing atomic fulfillment path:

```js
const order = await Order.findOne({ razorpayOrderId: razorpay_order_id });
if (!order) {
  return res.status(404).json({ message: "Order not found" });
}

const payment = await razorpay.payments.fetch(razorpay_payment_id);
const expectedAmount = Math.round(order.totalAmount * 100);

if (
  payment.order_id !== razorpay_order_id ||
  payment.amount !== expectedAmount ||
  payment.currency !== order.currency ||
  payment.status !== "captured"
) {
  return res.status(409).json({ message: "Payment is not captured for this order" });
}

const fulfilledOrder = await fulfillOrderAtomically({
  razorpayOrderId: razorpay_order_id,
  razorpayPaymentId: razorpay_payment_id,
  razorpaySignature: razorpay_signature,
});
```

Use `fulfilledOrder` in the response in place of the previous `order` variable. The `payment.captured` webhook should perform equivalent order/amount/currency checks before fulfillment. If the gateway is configured for manual capture, capture the authorized payment explicitly and fulfill only after capture succeeds.

#### 2. Public order lookup exposes PII

Do not return the raw Mongoose document. If this endpoint is intended only for a public order-status page, return a deliberately limited DTO:

```js
return res.status(200).json({
  orderId: order._id,
  status: order.status,
  items: order.items.map(({ name, quantity, price }) => ({
    name,
    quantity,
    price,
  })),
  totalAmount: order.totalAmount,
  currency: order.currency,
  createdAt: order.createdAt,
});
```

This removes customer contact/address data and payment identifiers/signatures from the response. If the UI needs customer-specific details, require authenticated ownership or a high-entropy order-access token stored hashed server-side; do not make those fields public.

### Medium (Hardening/Cleanup)

#### 3. Concurrent orders can exceed available stock

The current stock check is a read at checkout time, not a reservation. Production options are:

- Atomically reserve stock when creating the payment order, with an expiry/release path for abandoned or failed payments; or
- Keep the current payment-first flow but add an idempotent compensation/refund workflow when captured funds cannot be fulfilled.

MongoDB transactions also require a replica-set-capable deployment. Verify that production `MONGO_URI` points to a deployment supporting transactions, and test retry behavior for transient transaction errors and webhook redelivery.

## Other production checks

- Keep Razorpay test and live credentials separated by deployment environment; never use test credentials for live traffic.
- Set `RAZORPAY_WEBHOOK_SECRET` to the secret configured for that specific Razorpay webhook endpoint and environment.
- Keep the Cloudflare/tunnel endpoint stable or update Razorpay whenever its URL changes.
- Confirm subscribed events include `payment.captured` and `payment.failed`.
- The checkout amount should continue to be derived from MongoDB product prices and validated quantities, never client-supplied prices. For stricter currency precision, store monetary values as integer paise rather than floating-point rupees.
- Rate limiting and abuse controls should be enabled at the application or edge layer for order creation and payment verification.
