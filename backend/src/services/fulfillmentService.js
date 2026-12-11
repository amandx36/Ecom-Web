//   Atomic db  transaction  + stock deduction 
const mongoose = require("mongoose");
const Order = require("../models/Order");
const Product = require("../models/Product");
const { createShipmentForOrder } = require("./deliveryService");
//  Atomically marks order PAID, locks shipmentCreated, deducts stock,
//   and triggers post-commit shipment creation.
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
            shipmentCreated: true,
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

      console.log(`[FULFILL] Order ${order._id} claimed and marked PAID. Deducting stock...`);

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

      // Trigger delivery outside DB lock using in-memory order object
      return await createShipmentForOrder(order);
    } catch (error) {
      await session.abortTransaction();
      session.endSession();

      if (error.isOutOfStock) {
        console.warn(`[FULFILL] OUT OF STOCK AFTER PAYMENT -> Flagging Order ${razorpayOrderId} as NEEDS_REFUND`);
        return await Order.findOneAndUpdate(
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
      }

      const isTransient =
        error.errorLabels?.includes("TransientTransactionError") || error.code === 112;
      if (isTransient && attempt < MAX_RETRIES) {
        console.warn(`[FULFILL] Transient write conflict (${attempt}/${MAX_RETRIES}). Retrying...`);
        await new Promise((r) => setTimeout(r, 50 * attempt));
        continue;
      }

      console.error(`[FULFILL] Transaction failed permanently:`, error.message);
      throw error;
    }
  }
}

module.exports = { fulfillOrderAtomically };