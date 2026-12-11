const crypto = require("crypto");
const mongoose = require("mongoose");
const Razorpay = require("razorpay");
const Order = require("../models/Order");
const Product = require("../models/Product");

const razorpay = new Razorpay({
  key_id: process.env.RAZORPAY_KEY_ID,
  key_secret: process.env.RAZORPAY_KEY_SECRET,
});

/**
 * Atomically marks order PAID and deducts product stock once.
 * Retries transient MongoDB write conflicts and flags oversold orders for refund.
 */
async function fulfillOrderAtomically({ razorpayOrderId, razorpayPaymentId, razorpaySignature }) {
  const MAX_RETRIES = 3;
  console.log(`[FULFILL] Starting atomic fulfillment -> Order: ${razorpayOrderId} | Payment: ${razorpayPaymentId}`);

  for (let attempt = 1; attempt <= MAX_RETRIES; attempt++) {
    const session = await mongoose.startSession();
    session.startTransaction();

    try {
      const order = await Order.findOneAndUpdate(
        { razorpayOrderId, stockDeducted: false, status: "PENDING" },
        {
          $set: {
            status: "PAID",
            razorpayPaymentId,
            ...(razorpaySignature ? { razorpaySignature } : {}),
            stockDeducted: true,
            paidAt: new Date(),
          },
        },
        { returnDocument: "after", session }
      );

      // Already processed by either /verify or /webhook
      if (!order) {
        console.log(`[FULFILL] Order ${razorpayOrderId} already processed or not PENDING (idempotent skip).`);
        await session.abortTransaction();
        session.endSession();
        return await Order.findOne({ razorpayOrderId });
      }

      console.log(`[FULFILL] Order ${order._id} claimed and marked PAID. Deducting stock for ${order.items.length} item(s)...`);

      for (const item of order.items) {
        const updatedProduct = await Product.findOneAndUpdate(
          { _id: item.product, stock: { $gte: item.quantity } },
          { $inc: { stock: -item.quantity } },
          { returnDocument: "after", session }
        );

        if (!updatedProduct) {
          const outOfStockErr = new Error(`Insufficient stock for product: ${item.name}`);
          outOfStockErr.isOutOfStock = true;
          throw outOfStockErr;
        }
        console.log(`[FULFILL] Stock deducted for "${item.name}" (-${item.quantity}) -> Remaining: ${updatedProduct.stock}`);
      }

      await session.commitTransaction();
      session.endSession();
      console.log(`[FULFILL] Transaction committed successfully for Order ${order._id}`);
      return order;
    } catch (error) {
      await session.abortTransaction();
      session.endSession();

      // Compensation path: Funds captured, but item went out of stock concurrently
      if (error.isOutOfStock) {
        console.warn(`[FULFILL] OUT OF STOCK AFTER PAYMENT -> Flagging Order ${razorpayOrderId} as NEEDS_REFUND: ${error.message}`);
        const flaggedOrder = await Order.findOneAndUpdate(
          { razorpayOrderId },
          {
            $set: {
              status: "NEEDS_REFUND",
              razorpayPaymentId,
              ...(razorpaySignature ? { razorpaySignature } : {}),
              failureReason: error.message,
            },
          },
          { returnDocument: "after" }
        );
        return flaggedOrder;
      }

      const isTransient =
        error.errorLabels?.includes("TransientTransactionError") || error.code === 112;
      if (isTransient && attempt < MAX_RETRIES) {
        console.warn(`[FULFILL] Transient write conflict on attempt ${attempt}/${MAX_RETRIES}. Retrying in ${50 * attempt}ms...`);
        await new Promise((r) => setTimeout(r, 50 * attempt));
        continue;
      }

      console.error(`[FULFILL] Transaction failed permanently:`, error.message);
      throw error;
    }
  }
}

// 1. POST /api/payments/create-order
exports.createOrder = async (req, res) => {
  console.log("\n[CREATE-ORDER] Incoming checkout request...");
  try {
    const { items, customer } = req.body;

    if (!Array.isArray(items) || items.length === 0) {
      console.warn("[CREATE-ORDER] Rejected: Cart is empty");
      return res.status(400).json({ message: "Cart is empty" });
    }

    if (!customer?.name || !customer?.email || !customer?.phone || !customer?.address) {
      console.warn("[CREATE-ORDER] Rejected: Incomplete customer details");
      return res.status(400).json({ message: "Complete customer details are required" });
    }

    const productIds = items.map((i) => i.productId);
    const dbProducts = await Product.find({ _id: { $in: productIds } });
    const productMap = new Map(dbProducts.map((p) => [p._id.toString(), p]));

    let totalAmount = 0;
    const verifiedItems = [];

    for (const item of items) {
      const product = productMap.get(String(item.productId));
      const qty = Number(item.quantity);

      if (!product) {
        console.warn(`[CREATE-ORDER] Rejected: Product not found (${item.productId})`);
        return res.status(404).json({ message: `Product not found: ${item.productId}` });
      }
      if (!Number.isInteger(qty) || qty < 1) {
        console.warn(`[CREATE-ORDER] Rejected: Invalid quantity (${qty}) for ${product.name}`);
        return res.status(400).json({ message: `Invalid quantity for ${product.name}` });
      }
      if (product.stock < qty) {
        console.warn(`[CREATE-ORDER] Rejected: Insufficient stock for ${product.name} (Requested: ${qty}, Available: ${product.stock})`);
        return res.status(400).json({ message: `Only ${product.stock} left in stock for ${product.name}` });
      }

      totalAmount += product.price * qty;
      verifiedItems.push({
        product: product._id,
        name: product.name,
        price: product.price,
        quantity: qty,
      });
    }

    const amountInPaise = Math.round(totalAmount * 100);

    const rpOrder = await razorpay.orders.create({
      amount: amountInPaise,
      currency: "INR",
      receipt: `rcpt_${Date.now()}`,
      notes: {
        customerEmail: customer.email,
      },
    });

    const dbOrder = await Order.create({
      customer,
      items: verifiedItems,
      totalAmount,
      currency: "INR",
      status: "PENDING",
      razorpayOrderId: rpOrder.id,
    });

    console.log(`[CREATE-ORDER] Created DB Order ${dbOrder._id} | Razorpay Order ${rpOrder.id} | Amount: ₹${totalAmount} (${amountInPaise} paise)`);

    return res.status(201).json({
      orderId: dbOrder._id,
      razorpayOrderId: rpOrder.id,
      amount: rpOrder.amount,
      currency: rpOrder.currency,
    });
  } catch (error) {
    console.error("[CREATE-ORDER] Error:", error);
    return res.status(500).json({ message: "Failed to initiate payment order" });
  }
};

// 2. POST /api/payments/verify
exports.verifyPayment = async (req, res) => {
  console.log("\n[VERIFY] Incoming frontend payment verification...");
  try {
    const { razorpay_order_id, razorpay_payment_id, razorpay_signature } = req.body;

    if (!razorpay_order_id || !razorpay_payment_id || !razorpay_signature) {
      console.warn("[VERIFY] Aborted: Missing payment verification fields");
      return res.status(400).json({ message: "Missing payment verification fields" });
    }

    console.log(`[VERIFY] Order ID: ${razorpay_order_id} | Payment ID: ${razorpay_payment_id}`);

    const expectedSignature = crypto
      .createHmac("sha256", process.env.RAZORPAY_KEY_SECRET)
      .update(`${razorpay_order_id}|${razorpay_payment_id}`)
      .digest("hex");

    const isAuthentic =
      /^[a-f\d]{64}$/i.test(razorpay_signature) &&
      crypto.timingSafeEqual(
        Buffer.from(expectedSignature, "hex"),
        Buffer.from(razorpay_signature, "hex")
      );

    if (!isAuthentic) {
      console.warn(`[VERIFY] Aborted: Signature mismatch for Order ${razorpay_order_id}`);
      await Order.findOneAndUpdate(
        { razorpayOrderId: razorpay_order_id, status: "PENDING" },
        { $set: { status: "FAILED", failureReason: "Invalid checkout signature" } }
      );
      return res.status(400).json({ message: "Invalid payment signature" });
    }

    console.log("[VERIFY] Checkout HMAC signature valid. Fetching live payment from Razorpay...");

    const order = await Order.findOne({ razorpayOrderId: razorpay_order_id });
    if (!order) {
      console.warn(`[VERIFY] Aborted: DB Order not found for ${razorpay_order_id}`);
      return res.status(404).json({ message: "Order not found" });
    }

    const payment = await razorpay.payments.fetch(razorpay_payment_id);
    const expectedAmount = Math.round(order.totalAmount * 100);

    console.log(`[VERIFY] Razorpay Payment Fetch -> Status: ${payment.status} | Amount: ${payment.amount} (Expected: ${expectedAmount}) | Currency: ${payment.currency}`);

    if (
      payment.order_id !== razorpay_order_id ||
      payment.amount !== expectedAmount ||
      payment.currency !== order.currency ||
      payment.status !== "captured"
    ) {
      console.warn(`[VERIFY] Aborted: Payment validation failed (status=${payment.status}, amount=${payment.amount}, expected=${expectedAmount})`);
      return res.status(409).json({
        message: "Payment is not captured or amount/currency mismatch",
      });
    }

    console.log("[VERIFY] Live payment verified & captured. Triggering atomic fulfillment...");

    const fulfilledOrder = await fulfillOrderAtomically({
      razorpayOrderId: razorpay_order_id,
      razorpayPaymentId: razorpay_payment_id,
      razorpaySignature: razorpay_signature,
    });

    console.log(`[VERIFY] Completed for DB Order ${fulfilledOrder._id} (Status: ${fulfilledOrder.status})`);

    return res.status(200).json({
      message:
        fulfilledOrder.status === "NEEDS_REFUND"
          ? "Item went out of stock during payment; refund queued"
          : "Payment verified successfully",
      orderId: fulfilledOrder._id,
      status: fulfilledOrder.status,
    });
  } catch (error) {
    console.error("[VERIFY] Error:", error);
    return res.status(500).json({ message: "Payment verification failed" });
  }
};

// 3. POST /api/payments/webhook
exports.handleWebhook = async (req, res) => {
  const startTime = Date.now();
  console.log("\n==================================================");
  console.log(`[WEBHOOK] RAZORPAY WEBHOOK RECEIVED at ${new Date().toISOString()}`);
  console.log(`[WEBHOOK] Method: ${req.method} | URL: ${req.originalUrl}`);
  console.log(`[WEBHOOK] Event ID: ${req.headers["x-razorpay-event-id"] || "MISSING"}`);
  console.log(`[WEBHOOK] Is req.body a raw Buffer?: ${Buffer.isBuffer(req.body)}`);

  try {
    const webhookSignature = req.headers["x-razorpay-signature"];
    const webhookSecret = process.env.RAZORPAY_WEBHOOK_SECRET;

    if (!webhookSignature || !webhookSecret || !Buffer.isBuffer(req.body)) {
      console.warn("[WEBHOOK] ABORTED: Missing signature, secret, or raw Buffer body");
      return res.status(400).json({ message: "Invalid webhook request" });
    }

    if (!/^[a-f\d]{64}$/i.test(webhookSignature)) {
      console.warn("[WEBHOOK] ABORTED: Signature is not valid 64-char hex");
      return res.status(401).json({ message: "Invalid webhook signature" });
    }

    const expectedSignature = crypto
      .createHmac("sha256", webhookSecret)
      .update(req.body)
      .digest("hex");

    const isAuthentic = crypto.timingSafeEqual(
      Buffer.from(expectedSignature, "hex"),
      Buffer.from(webhookSignature, "hex")
    );

    if (!isAuthentic) {
      console.warn("[WEBHOOK] ABORTED: Webhook signature mismatch!");
      return res.status(401).json({ message: "Invalid webhook signature" });
    }

    console.log("[WEBHOOK] Signature verified successfully!");

    const rawBody = req.body.toString("utf8");
    const event = JSON.parse(rawBody);
    console.log(`[WEBHOOK] Event Type: ${event.event}`);

    if (event.event === "payment.captured") {
      const payment = event.payload.payment.entity;
      console.log(`[WEBHOOK] Handling payment.captured -> Order: ${payment.order_id} | Payment: ${payment.id}`);

      const order = await Order.findOne({ razorpayOrderId: payment.order_id });
      if (!order) {
        console.warn(`[WEBHOOK] No matching DB order found for ${payment.order_id}`);
      } else {
        const expectedAmount = Math.round(order.totalAmount * 100);
        console.log(`[WEBHOOK] Amount/Currency Check -> Received: ${payment.amount} ${payment.currency} | Expected: ${expectedAmount} ${order.currency}`);

        if (
          payment.amount === expectedAmount &&
          payment.currency === order.currency &&
          payment.status === "captured"
        ) {
          await fulfillOrderAtomically({
            razorpayOrderId: payment.order_id,
            razorpayPaymentId: payment.id,
          });
        } else {
          console.warn(`[WEBHOOK] Amount/currency/status mismatch for Order ${payment.order_id}. Skipping fulfillment.`);
        }
      }
    } else if (event.event === "payment.failed") {
      const payment = event.payload.payment.entity;
      console.log(`[WEBHOOK] Handling payment.failed -> Order: ${payment.order_id} | Reason: ${payment.error_description || "Unknown"}`);
      const failedOrder = await Order.findOneAndUpdate(
        { razorpayOrderId: payment.order_id, status: "PENDING" },
        {
          $set: {
            status: "FAILED",
            failureReason: payment.error_description || "Payment failed",
          },
        },
        { returnDocument: "after" }
      );
      console.log(`[WEBHOOK] Order marked FAILED:`, failedOrder ? failedOrder._id : "Already processed or not PENDING");
    } else {
      console.log(`[WEBHOOK] Ignored unhandled event type: ${event.event}`);
    }

    console.log(`[WEBHOOK] WEBHOOK PROCESSED SUCCESSFULLY in ${Date.now() - startTime}ms`);
    console.log("==================================================\n");
    return res.status(200).json({ status: "ok" });
  } catch (error) {
    console.error("[WEBHOOK] ERROR:", error);
    console.log("==================================================\n");
    return res.status(500).json({ message: "Webhook processing error" });
  }
};

// 4. GET /api/payments/orders/:id (Sanitized DTO — no customer PII)
exports.getOrderById = async (req, res) => {
  try {
    if (!mongoose.Types.ObjectId.isValid(req.params.id)) {
      console.warn(`[GET-ORDER] Invalid ObjectId format: ${req.params.id}`);
      return res.status(400).json({ message: "Invalid order ID" });
    }

    const order = await Order.findById(req.params.id).lean();
    if (!order) {
      console.warn(`[GET-ORDER] Order not found: ${req.params.id}`);
      return res.status(404).json({ message: "Order not found" });
    }

    console.log(`[GET-ORDER] Served sanitized order ${order._id} (Status: ${order.status})`);

    return res.status(200).json({
      _id: order._id,
      status: order.status,
      razorpayPaymentId: order.razorpayPaymentId || null,
      items: order.items.map(({ name, quantity, price }) => ({
        name,
        quantity,
        price,
      })),
      totalAmount: order.totalAmount,
      currency: order.currency,
      createdAt: order.createdAt,
    });
  } catch (error) {
    console.error("[GET-ORDER] Error:", error);
    return res.status(500).json({ message: "Failed to fetch order" });
  }
};