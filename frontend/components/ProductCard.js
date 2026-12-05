
"use client";

import Link from "next/link";
import { useCart } from "@/app/context/CartContext";

export default function ProductCard({ product }) {

    const { addToCart } = useCart();

    return (
        <div className="product-card">

            <Link href={`/products/${product._id}`}>
                <img
                    src={product.image}
                    alt={product.name}
                />
            </Link>

            <div className="product-info">

                <span className="category">
                    {product.category}
                </span>

                <Link href={`/products/${product._id}`}>
                    <h3>{product.name}</h3>
                </Link>

                <p>{product.description}</p>

                <div className="product-bottom">

                    <strong>
                        ₹{product.price.toLocaleString("en-IN")}
                    </strong>

                    <button
                        disabled={product.stock < 1}
                        onClick={() => addToCart(product)}
                    >
                        {product.stock > 0
                            ? "Add to Cart"
                            : "Out of Stock"}
                    </button>

                </div>

            </div>
        </div>
    );
}
