"use client";

import { Suspense, useEffect, useState } from "react";
import { useParams } from "next/navigation";
import Link from "next/link";

const STEPS = [
  { key: "PICKUP_SCHEDULED", label: "Pickup Scheduled" },
  { key: "IN_TRANSIT", label: "In Transit" },
  { key: "OUT_FOR_DELIVERY", label: "Out for Delivery" },
  { key: "DELIVERED", label: "Delivered" },
];

function OrderDetailsContent() {
  const { id } = useParams();
  const [order, setOrder] = useState(null);
  const [loading, setLoading] = useState(true);
  const [actionLoading, setActionLoading] = useState(false);
  const [errorMsg, setErrorMsg] = useState("");

  // Matches your checkout/page.js convention (includes /api)
  const API_BASE = process.env.NEXT_PUBLIC_API_URL || "http://localhost:5000/api";

  useEffect(() => {
    if (!id) return;
    fetch(`${API_BASE}/payments/orders/${id}`)
      .then((res) => res.json())
      .then((data) => {
        if (data.message) setErrorMsg(data.message);
        else setOrder(data);
        setLoading(false);
      })
      .catch(() => {
        setErrorMsg("Failed to load order details.");
        setLoading(false);
      });
  }, [id, API_BASE]);

  const handleRefreshTracking = async () => {
    setActionLoading(true);
    setErrorMsg("");
    try {
      const res = await fetch(`${API_BASE}/payments/orders/${id}/track`);
      const data = await res.json();
      if (!res.ok) throw new Error(data.message || "Failed to refresh tracking");
      setOrder((prev) => ({ ...prev, delivery: data.delivery }));
    } catch (err) {
      setErrorMsg(err.message);
    } finally {
      setActionLoading(false);
    }
  };

  const handleRetryShipment = async () => {
    setActionLoading(true);
    setErrorMsg("");
    try {
      const res = await fetch(`${API_BASE}/payments/orders/${id}/retry-shipment`, {
        method: "POST",
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.message || "Retry failed");
      setOrder((prev) => ({ ...prev, delivery: data.delivery }));
    } catch (err) {
      setErrorMsg(err.message);
    } finally {
      setActionLoading(false);
    }
  };

  if (loading) {
    return <div className="max-w-2xl mx-auto p-8 text-center text-gray-500">Loading order details...</div>;
  }

  if (!order) {
    return <div className="max-w-2xl mx-auto p-8 text-center text-red-600">{errorMsg || "Order not found"}</div>;
  }

  const currentStepIndex = order.delivery?.status
    ? STEPS.findIndex((s) => s.key === order.delivery.status)
    : -1;

  return (
    <div className="max-w-2xl mx-auto p-6 space-y-6">
      <div className="flex items-center justify-between">
        <Link href="/" className="text-sm text-blue-600 hover:underline">
          ← Continue Shopping
        </Link>
        <span className="text-xs text-gray-400">
          {new Date(order.createdAt).toLocaleString("en-IN")}
        </span>
      </div>

      {/* Order Summary */}
      <div className="border rounded-xl p-5 bg-white shadow-sm">
        <div className="flex justify-between items-center">
          <div>
            <h1 className="text-xl font-bold">Order #{order._id.slice(-6).toUpperCase()}</h1>
            {order.razorpayPaymentId && (
              <p className="text-xs text-gray-500 font-mono mt-0.5">
                Payment ID: {order.razorpayPaymentId}
              </p>
            )}
          </div>
          <span
            className={`px-3 py-1 text-xs font-semibold rounded-full ${
              order.status === "PAID"
                ? "bg-green-100 text-green-800"
                : order.status === "NEEDS_REFUND"
                ? "bg-red-100 text-red-800"
                : "bg-yellow-100 text-yellow-800"
            }`}
          >
            {order.status}
          </span>
        </div>
      </div>

      {/* Delivery Tracking Section */}
      {order.status === "PAID" && (
        <div className="border rounded-xl p-5 bg-white shadow-sm space-y-4">
          <div className="flex justify-between items-center">
            <h2 className="text-lg font-semibold">Delivery Tracking</h2>

            {order.delivery?.awbCode ? (
              <button
                onClick={handleRefreshTracking}
                disabled={actionLoading}
                className="px-3.5 py-1.5 text-sm font-medium bg-black text-white rounded-lg hover:bg-gray-800 disabled:opacity-50"
              >
                {actionLoading ? "Syncing..." : "Refresh Status"}
              </button>
            ) : order.delivery?.status === "FAILED" ? (
              <button
                onClick={handleRetryShipment}
                disabled={actionLoading}
                className="px-3.5 py-1.5 text-sm font-medium bg-amber-600 text-white rounded-lg hover:bg-amber-700 disabled:opacity-50"
              >
                {actionLoading ? "Retrying..." : "Retry Courier Assignment"}
              </button>
            ) : null}
          </div>

          {errorMsg && (
            <p className="text-xs text-red-600 bg-red-50 p-2.5 rounded-lg">{errorMsg}</p>
          )}

          {!order.delivery?.awbCode ? (
            <div className="text-sm p-3.5 rounded-lg bg-amber-50 text-amber-800">
              {order.delivery?.status === "FAILED"
                ? "Courier API was unreachable when your order was placed. Click 'Retry Courier Assignment' to generate your AWB."
                : "Assigning courier partner..."}
            </div>
          ) : (
            <>
              <div className="grid grid-cols-2 gap-3 text-sm bg-gray-50 p-3.5 rounded-lg">
                <div>
                  <span className="text-gray-500 text-xs block">Courier Partner</span>
                  <span className="font-semibold">{order.delivery.courierName}</span>
                </div>
                <div>
                  <span className="text-gray-500 text-xs block">AWB Tracking ID</span>
                  <span className="font-mono font-semibold">{order.delivery.awbCode}</span>
                </div>
                {order.delivery.lastLocation && (
                  <div className="col-span-2">
                    <span className="text-gray-500 text-xs block">Last Scanned Hub</span>
                    <span className="font-medium">{order.delivery.lastLocation}</span>
                  </div>
                )}
              </div>

              {/* 4-Step Progress Stepper */}
              <div className="grid grid-cols-4 gap-2 pt-2">
                {STEPS.map((step, idx) => {
                  const isCompleted = idx <= currentStepIndex;
                  return (
                    <div key={step.key} className="text-center">
                      <div
                        className={`h-2 rounded-full mb-1.5 transition-colors ${
                          isCompleted ? "bg-blue-600" : "bg-gray-200"
                        }`}
                      />
                      <span
                        className={`text-[11px] font-medium block ${
                          isCompleted ? "text-blue-700" : "text-gray-400"
                        }`}
                      >
                        {step.label}
                      </span>
                    </div>
                  );
                })}
              </div>
            </>
          )}
        </div>
      )}

      {/* Items List */}
      <div className="border rounded-xl p-5 bg-white shadow-sm">
        <h2 className="text-lg font-semibold mb-3">Order Items</h2>
        <div className="divide-y">
          {order.items.map((item, idx) => (
            <div key={idx} className="py-2.5 flex justify-between text-sm">
              <span>
                {item.name} <span className="text-gray-500">× {item.quantity}</span>
              </span>
              <span className="font-medium">₹{item.price * item.quantity}</span>
            </div>
          ))}
        </div>
        <div className="border-t mt-3 pt-3 flex justify-between font-bold">
          <span>Total Paid</span>
          <span>₹{order.totalAmount}</span>
        </div>
      </div>
    </div>
  );
}

export default function OrderDetailsPage() {
  return (
    <Suspense fallback={<div className="max-w-2xl mx-auto p-8 text-center text-gray-500">Loading order...</div>}>
      <OrderDetailsContent />
    </Suspense>
  );
}