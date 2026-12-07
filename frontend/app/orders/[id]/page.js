"use client";

import { Suspense, useEffect, useState } from "react";
import { useParams } from "next/navigation";
import Link from "next/link";

function OrderDetailContent() {
  const { id } = useParams();
  const [order, setOrder] = useState(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    if (!id) return;
    const apiUrl = process.env.NEXT_PUBLIC_API_URL || "http://localhost:5000/api";

    fetch(`${apiUrl}/payments/orders/${id}`)
      .then((res) => (res.ok ? res.json() : null))
      .then((data) => {
        setOrder(data);
        setLoading(false);
      })
      .catch(() => setLoading(false));
  }, [id]);

  if (loading) return <div className="p-6 text-center">Loading order details...</div>;
  if (!order) return <div className="p-6 text-center text-red-600">Order not found.</div>;

  return (
    <div className="max-w-2xl mx-auto p-6">
      <div className="border rounded-lg p-6 space-y-4">
        <div className="flex items-center justify-between">
          <h1 className="text-xl font-bold">Order #{order._id}</h1>
          <span
            className={`px-3 py-1 rounded-full text-xs font-semibold ${
              order.status === "PAID"
                ? "bg-green-100 text-green-800"
                : "bg-yellow-100 text-yellow-800"
            }`}
          >
            {order.status}
          </span>
        </div>

        <p className="text-sm text-gray-600">
          Payment ID: <span className="font-mono">{order.razorpayPaymentId || "Pending"}</span>
        </p>

        <div className="border-t pt-4 space-y-2">
          {order.items.map((item, idx) => (
            <div key={idx} className="flex justify-between text-sm">
              <span>
                {item.name} × {item.quantity}
              </span>
              <span>₹{(item.price * item.quantity).toFixed(2)}</span>
            </div>
          ))}
        </div>

        <div className="border-t pt-4 flex justify-between font-bold">
          <span>Total Paid</span>
          <span>₹{order.totalAmount.toFixed(2)}</span>
        </div>

        <Link
          href="/"
          className="inline-block mt-4 bg-black text-white px-4 py-2 rounded text-sm"
        >
          Continue Shopping
        </Link>
      </div>
    </div>
  );
}

export default function OrderDetailPage() {
  return (
    <Suspense fallback={<div className="p-6 text-center">Loading order details...</div>}>
      <OrderDetailContent />
    </Suspense>
  );
}