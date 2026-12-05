
"use client";

import { useState } from "react";
import { useCart } from "@/app/context/CartContext";
import { useRouter } from "next/navigation";

export default function CheckoutPage() {

    const router = useRouter();

    const { cart, loaded } = useCart();

    const [form, setForm] = useState({
        name: "",
        email: "",
        phone: "",
        address: "",
        city: "",
        pincode: ""
    });

    const [loading, setLoading] = useState(false);

    function handleChange(e) {
        setForm({
            ...form,
            [e.target.name]: e.target.value
        });
    }

    async function handleSubmit(e) {

        e.preventDefault();

        if (!cart.length) {
            alert("Your cart is empty");
            return;
        }

        setLoading(true);

        try {

            // Payment integration comes next.
            console.log("Customer details:", form);
            console.log("Cart:", cart);

            alert("Checkout details captured!");

        } catch (error) {

            console.error(error);

        } finally {

            setLoading(false);
        }
    }

    if (!loaded) return <main className="page-container">Loading...</main>;

    if (!cart.length) {
        return (
            <main className="page-container">
                <h2>Your cart is empty</h2>
                <button onClick={() => router.push("/")}>
                    Shop Now
                </button>
            </main>
        );
    }

    return (
        <main className="page-container">

            <h1>Checkout</h1>

            <div className="checkout-layout">

                <form
                    className="checkout-form"
                    onSubmit={handleSubmit}
                >

                    <h2>Delivery Details</h2>

                    <label>Full Name</label>
                    <input
                        name="name"
                        value={form.name}
                        onChange={handleChange}
                        required
                    />

                    <label>Email</label>
                    <input
                        type="email"
                        name="email"
                        value={form.email}
                        onChange={handleChange}
                        required
                    />

                    <label>Phone</label>
                    <input
                        type="tel"
                        name="phone"
                        pattern="[0-9]{10}"
                        value={form.phone}
                        onChange={handleChange}
                        required
                    />

                    <label>Delivery Address</label>
                    <textarea
                        name="address"
                        value={form.address}
                        onChange={handleChange}
                        required
                    />

                    <label>City</label>
                    <input
                        name="city"
                        value={form.city}
                        onChange={handleChange}
                        required
                    />

                    <label>PIN Code</label>
                    <input
                        name="pincode"
                        pattern="[0-9]{6}"
                        value={form.pincode}
                        onChange={handleChange}
                        required
                    />

                    <button
                        type="submit"
                        className="primary-btn"
                        disabled={loading}
                    >
                        {loading ? "Processing..." : "Continue to Payment"}
                    </button>

                </form>

                <aside className="summary-card">

                    <h2>Your Items</h2>

                    {cart.map(item => (
                        <div className="summary-row" key={item._id}>
                            <span>
                                {item.name} × {item.quantity}
                            </span>

                            <strong>
                                ₹{(item.price * item.quantity).toLocaleString("en-IN")}
                            </strong>
                        </div>
                    ))}

                    <p className="muted">
                        Final shipping and tax calculations
                        will be performed by the backend.
                    </p>

                </aside>

            </div>

        </main>
    );
}
