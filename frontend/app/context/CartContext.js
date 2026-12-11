"use client";

import { createContext, useContext, useEffect, useState } from "react";

const CartContext = createContext(null);

export function CartProvider({ children }) {
    const [cart, setCart] = useState([]);
    const [loaded, setLoaded] = useState(false);

    useEffect(() => {
        try {
            const savedCart = window.localStorage.getItem("cart");
            if (savedCart) {
                setCart(JSON.parse(savedCart));
            }
        } catch {
            window.localStorage.removeItem("cart");
        } finally {
            setLoaded(true);
        }
    }, []);

    useEffect(() => {
        if (loaded) {
            window.localStorage.setItem("cart", JSON.stringify(cart));
        }
    }, [cart, loaded]);

    function addToCart(product) {
        setCart((current) => {
            const existing = current.find((item) => item._id === product._id);

            if (existing) {
                return current.map((item) =>
                    item._id === product._id
                        ? { ...item, quantity: item.quantity + 1 }
                        : item
                );
            }

            return [...current, { ...product, quantity: 1 }];
        });
    }

    function updateQuantity(productId, quantity) {
        setCart((current) =>
            current.map((item) =>
                item._id === productId
                    ? { ...item, quantity: Math.max(1, quantity) }
                    : item
            )
        );
    }

    function removeFromCart(productId) {
        setCart((current) =>
            current.filter((item) => item._id !== productId)
        );
    }

    const subtotal = cart.reduce(
        (total, item) => total + item.price * item.quantity,
        0
    );
    const cartCount = cart.reduce(
        (total, item) => total + item.quantity,
        0
    );

    return (
        <CartContext.Provider
            value={{
                cart,
                loaded,
                subtotal,
                cartCount,
                addToCart,
                updateQuantity,
                removeFromCart
            }}
        >
            {children}
        </CartContext.Provider>
    );
}

export function useCart() {
    const context = useContext(CartContext);

    if (!context) {
        throw new Error("useCart must be used within CartProvider");
    }

    return context;
}