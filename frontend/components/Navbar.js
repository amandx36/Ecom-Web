
"use client";

import Link from "next/link";
import { useCart } from "@/app/context/CartContext";

export default function Navbar() {

    const { cartCount } = useCart();

    return (
        <nav className="navbar">

            <Link href="/" className="logo">
                ECOM<span>WEB.</span>
            </Link>

            <div className="nav-links">
                <Link href="/">Home</Link>
                <Link href="/cart">
                    Cart ({cartCount})
                </Link>
            </div>

        </nav>
    );
}
