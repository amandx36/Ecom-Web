const crypto = require("crypto");
const mongoose = require("mongoose");
const Razorpay = require("razorpay");
const Order = require("../models/Order");
const Product = require("../models/Product");
const { fulfillOrderAtomically } = require("../services/fulfillmentService");
const { syncShipmentStatus } = require("../services/deliveryService");

const razorpay = new Razorpay({
  key_id: process.env.RAZORPAY_KEY_ID,
  key_secret: process.env.RAZORPAY_KEY_SECRET,
});

// 1. POST /api/payments/create-order
exports.createOrder = async (req, res) => {
  console.log("\n[CREATE-ORDER] Incoming checkout request...");
  try {
    const { items, customer } = req.body;

    if (!Array.isArray(items) || items.length === 0) {
      return res.status(400).json({ message: "Cart is empty" });
    }
    if (!customer?.name || !customer?.email || !customer?.phone || !customer?.address) {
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

      if (!product) return res.status(404).json({ message: `Product not found: ${item.productId}` });
      if (!Number.isInteger(qty) || qty < 1) return res.status(400).json({ message: `Invalid quantity for ${product.name}` });
      if (product.stock < qty) return res.status(400).json({ message: `Only ${product.stock} left in stock for ${product.name}` });

      totalAmount += product.price * qty;
      verifiedItems.push({ product: product._id, name: product.name, price: product.price, quantity: qty });
    }

    const amountInPaise = Math.round(totalAmount * 100);
    const rpOrder = await razorpay.orders.create({
      amount: amountInPaise,
      currency: "INR",
      receipt: `rcpt_${Date.now()}`,
      notes: { customerEmail: customer.email },
    });

    const dbOrder = await Order.create({
      customer,
      items: verifiedItems,
      totalAmount,
      currency: "INR",
      status: "PENDING",
      razorpayOrderId: rpOrder.id,
    });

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
      return res.status(400).json({ message: "Missing payment verification fields" });
    }

    const expectedSignature = crypto
      .createHmac("sha256", process.env.RAZORPAY_KEY_SECRET)
      .update(`${razorpay_order_id}|${razorpay_payment_id}`)
      .digest("hex");

    const isAuthentic =
      /^[a-f\d]{64}$/i.test(razorpay_signature) &&
      crypto.timingSafeEqual(Buffer.from(expectedSignature, "hex"), Buffer.from(razorpay_signature, "hex"));

    if (!isAuthentic) {
      await Order.findOneAndUpdate(
        { razorpayOrderId: razorpay_order_id, status: "PENDING" },
        { $set: { status: "FAILED", failureReason: "Invalid checkout signature" } }
      );
      return res.status(400).json({ message: "Invalid payment signature" });
    }

    const order = await Order.findOne({ razorpayOrderId: razorpay_order_id });
    if (!order) return res.status(404).json({ message: "Order not found" });

    const payment = await razorpay.payments.fetch(razorpay_payment_id);
    const expectedAmount = Math.round(order.totalAmount * 100);

    if (
      payment.order_id !== razorpay_order_id ||
      payment.amount !== expectedAmount ||
      payment.currency !== order.currency ||
      payment.status !== "captured"
    ) {
      return res.status(409).json({ message: "Payment is not captured or amount/currency mismatch" });
    }

    const fulfilledOrder = await fulfillOrderAtomically({
      razorpayOrderId: razorpay_order_id,
      razorpayPaymentId: razorpay_payment_id,
      razorpaySignature: razorpay_signature,
    });

    return res.status(200).json({
      message:
        fulfilledOrder.status === "NEEDS_REFUND"
          ? "Item went out of stock during payment; refund queued"
          : "Payment verified successfully",
      orderId: fulfilledOrder._id,
      status: fulfilledOrder.status,
      delivery: fulfilledOrder.delivery || null,
    });
  } catch (error) {
    console.error("[VERIFY] Error:", error);
    return res.status(500).json({ message: "Payment verification failed" });
  }
};

// 3. POST /api/payments/webhook
exports.handleWebhook = async (req, res) => {
  try {
    const webhookSignature = req.headers["x-razorpay-signature"];
    const webhookSecret = process.env.RAZORPAY_WEBHOOK_SECRET;

    if (!webhookSignature || !webhookSecret || !Buffer.isBuffer(req.body)) {
      return res.status(400).json({ message: "Invalid webhook request" });
    }
    if (!/^[a-f\d]{64}$/i.test(webhookSignature)) {
      return res.status(401).json({ message: "Invalid webhook signature" });
    }

    const expectedSignature = crypto.createHmac("sha256", webhookSecret).update(req.body).digest("hex");
    const isAuthentic = crypto.timingSafeEqual(
      Buffer.from(expectedSignature, "hex"),
      Buffer.from(webhookSignature, "hex")
    );
    if (!isAuthentic) return res.status(401).json({ message: "Invalid webhook signature" });

    const event = JSON.parse(req.body.toString("utf8"));

    if (event.event === "payment.captured") {
      const payment = event.payload.payment.entity;
      const order = await Order.findOne({ razorpayOrderId: payment.order_id });

      if (order) {
        const expectedAmount = Math.round(order.totalAmount * 100);
        if (payment.amount === expectedAmount && payment.currency === order.currency && payment.status === "captured") {
          await fulfillOrderAtomically({
            razorpayOrderId: payment.order_id,
            razorpayPaymentId: payment.id,
          });
        }
      }
    } else if (event.event === "payment.failed") {
      const payment = event.payload.payment.entity;
      await Order.findOneAndUpdate(
        { razorpayOrderId: payment.order_id, status: "PENDING" },
        { $set: { status: "FAILED", failureReason: payment.error_description || "Payment failed" } }
      );
    }

    return res.status(200).json({ status: "ok" });
  } catch (error) {
    console.error("[WEBHOOK] ERROR:", error);
    return res.status(500).json({ message: "Webhook processing error" });
  }
};

// 4. GET /api/payments/orders/:id
exports.getOrderById = async (req, res) => {
  try {
    if (!mongoose.Types.ObjectId.isValid(req.params.id)) {
      return res.status(400).json({ message: "Invalid order ID" });
    }

    const order = await Order.findById(req.params.id).lean();
    if (!order) return res.status(404).json({ message: "Order not found" });

    return res.status(200).json({
      _id: order._id,
      status: order.status,
      razorpayPaymentId: order.razorpayPaymentId || null,
      items: order.items.map(({ name, quantity, price }) => ({ name, quantity, price })),
      totalAmount: order.totalAmount,
      currency: order.currency,
      createdAt: order.createdAt,
      delivery: order.delivery || null,
    });
  } catch (error) {
    console.error("[GET-ORDER] Error:", error);
    return res.status(500).json({ message: "Failed to fetch order" });
  }
};

// 5. GET /api/payments/orders/:id/track
exports.trackOrder = async (req, res) => {
  try {
    if (!mongoose.Types.ObjectId.isValid(req.params.id)) {
      return res.status(400).json({ message: "Invalid order ID" });
    }

    const delivery = await syncShipmentStatus(req.params.id);
    if (!delivery) return res.status(404).json({ message: "Shipment not assigned yet" });

    return res.status(200).json({ delivery });
  } catch (error) {
    console.error("[TRACK-ORDER] Error:", error.message);
    return res.status(500).json({ message: "Failed to sync delivery status" });
  }
};
// for the retry logic 
// In PaymentController.js
exports.retryShipment = async (req, res) => {
  try {
    const claimedOrder = await Order.findOneAndUpdate(
      { _id: req.params.id, status: "PAID", shipmentCreated: false },
      { $set: { shipmentCreated: true } },
      { returnDocument: "after" }
    );

    if (!claimedOrder) {
      return res.status(400).json({ message: "Order is either not PAID or shipment is already assigned" });
    }

    const updatedOrder = await createShipmentForOrder(claimedOrder);
    return res.status(200).json({ delivery: updatedOrder.delivery });
  } catch (error) {
    return res.status(500).json({ message: "Shipment retry failed" });
  }
};

