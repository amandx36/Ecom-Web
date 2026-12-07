const express = require("express");
const cors = require("cors");
require("dotenv").config();
const connectDB = require("./config/db");
const productRoutes = require("./routes/productRoutes");
const paymentRoutes = require("./routes/paymentRoutes");

const app = express();
connectDB();

// Logs every incoming request before routing (catches wrong URLs / 404s)
app.use((req, res, next) => {
  console.log(`[HTTP] ${new Date().toISOString()} -> ${req.method} ${req.originalUrl}`);
  next();
});

app.use(cors({ origin: process.env.FRONTEND_URL || "http://localhost:3000" }));

// Mount payment routes BEFORE global express.json() so webhook raw body stays intact
app.use("/api/payments", paymentRoutes);

app.use(express.json());
app.use("/api/products", productRoutes);

const PORT = process.env.PORT || 5000;
app.listen(PORT, () => console.log(`Server running on port ${PORT}`));