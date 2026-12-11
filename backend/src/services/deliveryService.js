const axios = require("axios");
const Order = require("../models/Order");

const MOCKOON_BASE_URL = process.env.DELIVERY_API_URL || "http://localhost:3005";

async function createShipmentForOrder(order) {
  const MAX_RETRIES = 2;

  for (let attempt = 1; attempt <= MAX_RETRIES; attempt++) {
    try {
      console.log(`[DELIVERY] Attempt ${attempt}: Calling Mockoon for Order ${order._id}...`);
      const response = await axios.post(
        `${MOCKOON_BASE_URL}/api/shipments`,
        {
          orderId: order._id,
          customer: order.customer,
          items: order.items,
        },
        { timeout: 4000 }
      );

      if (response.data?.success) {
        const updatedOrder = await Order.findByIdAndUpdate(
          order._id,
          {
            $set: {
              shipmentCreated: true,
              "delivery.awbCode": response.data.awb_code,
              "delivery.courierName": response.data.courier_name,
              "delivery.status": response.data.status || "PICKUP_SCHEDULED",
              "delivery.estimatedDelivery": response.data.estimated_delivery,
            },
          },
          { returnDocument: "after" }
        );
        console.log(`[DELIVERY] Assigned! AWB: ${response.data.awb_code}`);
        return updatedOrder;
      }
    } catch (err) {
      console.warn(`[DELIVERY] Attempt ${attempt} failed for Order ${order._id}: ${err.message}`);
      if (attempt < MAX_RETRIES) {
        await new Promise((r) => setTimeout(r, 500 * attempt));
        continue;
      }
    }
  }

  // Compensating update after all immediate retries fail
  console.error(`[DELIVERY] All retries failed for Order ${order._id}. Flagging for recovery.`);
  return await Order.findByIdAndUpdate(
    order._id,
    { $set: { shipmentCreated: false, "delivery.status": "FAILED" } },
    { returnDocument: "after" }
  );
}

// Background worker to recover failed shipments automatically
async function retryFailedShipments() {
  const pendingOrders = await Order.find({ status: "PAID", shipmentCreated: false }).limit(10);
  for (const order of pendingOrders) {
    // Atomically lock before retrying so two workers don't collide
    const locked = await Order.findOneAndUpdate(
      { _id: order._id, shipmentCreated: false },
      { $set: { shipmentCreated: true } },
      { returnDocument: "after" }
    );
    if (locked) {
      await createShipmentForOrder(locked);
    }
  }
}

async function syncShipmentStatus(orderId) {
  const order = await Order.findById(orderId);
  if (!order || !order.delivery?.awbCode) return null;

  const { data } = await axios.get(`${MOCKOON_BASE_URL}/api/shipments/${order.delivery.awbCode}`);
  order.delivery.status = data.current_status;
  order.delivery.lastLocation = data.location;
  await order.save();

  return order.delivery;
}

module.exports = { createShipmentForOrder, retryFailedShipments, syncShipmentStatus };