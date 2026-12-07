const express = require("express");
const rateLimit = require("express-rate-limit");
const router = express.Router();
const {
  createOrder,
  verifyPayment,
  handleWebhook,
  getOrderById,
} = require("../controller/PaymentController");

const paymentLimiter = rateLimit({
  windowMs: 15 * 60 * 1000, // 15 minutes
  max: 30, // limit each IP to 30 payment requests per window
  standardHeaders: true,
  legacyHeaders: false,
  message: { message: "Too many payment requests, please try again later." },
});

// Raw body parser specifically for Razorpay webhook signature verification (do NOT rate-limit Razorpay webhooks)
router.post(
  "/webhook",
  express.raw({ type: "application/json" }),
  handleWebhook
);

router.post("/create-order", paymentLimiter, express.json(), createOrder);
router.post("/verify", paymentLimiter, express.json(), verifyPayment);
router.get("/orders/:id", getOrderById);

module.exports = router;