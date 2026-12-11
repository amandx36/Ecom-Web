
"use client";

import Link from "next/link";
import { useCart } from "@/app/context/CartContext";

export default function CartPage() {

    const {
        cart,
        subtotal,
        loaded,
        updateQuantity,
        removeFromCart
    } = useCart();

    if (!loaded) {
        return <main className="page-container">Loading cart...</main>;
    }

    if (cart.length === 0) {
        return (
            <main className="page-container empty-cart">
                <h1>Your cart is empty</h1>
                <Link href="/" className="primary-btn">
                    Continue Shopping
                </Link>
            </main>
        );
    }

    return (
        <main className="page-container">

            <h1>Your Shopping Cart</h1>

            <div className="cart-layout">

                <div className="cart-items">

                    {cart.map(item => (

                        <div className="cart-item" key={item._id}>

                            <img src={item.image} alt={item.name} />

                            <div className="cart-item-info">

                                <h3>{item.name}</h3>

                                <p>₹{item.price.toLocaleString("en-IN")}</p>

                                <div className="quantity-controls">

                                    <button
                                        onClick={() =>
                                            updateQuantity(
                                                item._id,
                                                item.quantity - 1
                                            )
                                        }
                                    >
                                        -
                                    </button>

                                    <span>{item.quantity}</span>

                                    <button
                                        disabled={item.quantity >= item.stock}
                                        onClick={() =>
                                            updateQuantity(
                                                item._id,
                                                item.quantity + 1
                                            )
                                        }
                                    >
                                        +
                                    </button>

                                </div>

                            </div>

                            <button
                                className="remove-btn"
                                onClick={() => removeFromCart(item._id)}
                            >
                                Remove
                            </button>

                        </div>
                    ))}

                </div>

                <aside className="summary-card">

                    <h2>Order Summary</h2>

                    <div className="summary-row">
                        <span>Subtotal</span>
                        <strong>
                            ₹{subtotal.toLocaleString("en-IN")}
                        </strong>
                    </div>

                    <div className="summary-total">
                        <span>Total before shipping/tax</span>
                        <strong>
                            ₹{subtotal.toLocaleString("en-IN")}
                        </strong>
                    </div>

                    <Link href="/checkout" className="primary-btn">
                        Proceed to Checkout
                    </Link>

                </aside>

            </div>

        </main>
    );
}
