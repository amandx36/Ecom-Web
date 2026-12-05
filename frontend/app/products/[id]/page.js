
"use client";

import { Suspense ,useEffect, useState } from "react";
import { useParams } from "next/navigation";
import { useCart } from "@/app/context/CartContext";

// 2. Changed from "export default function ProductDetails()" to a helper component
function ProductDetailsContent() {

    const { id } = useParams();

    const { addToCart } = useCart();

    const [product, setProduct] = useState(null);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");

    useEffect(() => {

        async function fetchProduct() {
            try {
                const response = await fetch(
                    `${process.env.NEXT_PUBLIC_API_URL}/products/${id}`
                );

                if (!response.ok) {
                    throw new Error("Product not found");
                }

                const data = await response.json();

                setProduct(data.product);

            } catch (error) {
                setError(error.message);
            } finally {
                setLoading(false);
            }
        }

        if (id) fetchProduct();

    }, [id]);

    if (loading) return <main className="page-container">Loading...</main>;

    if (error || !product) {
        return <main className="page-container">{error || "Product not found"}</main>;
    }

    return (
        <main className="page-container">

            <div className="product-detail">

                <img
                    src={product.image}
                    alt={product.name}
                />

                <div>

                    <span className="category">
                        {product.category}
                    </span>

                    <h1>{product.name}</h1>

                    <p>{product.description}</p>

                    <h2>
                        ₹{product.price.toLocaleString("en-IN")}
                    </h2>

                    <p>
                        {product.stock > 0
                            ? `${product.stock} available`
                            : "Out of stock"}
                    </p>

                    <button
                        className="primary-btn"
                        disabled={product.stock < 1}
                        onClick={() => addToCart(product)}
                    >
                        Add to Cart
                    </button>

                </div>

            </div>

        </main>
    );
}

// 3. Exported wrapper with <Suspense> so useParams() doesn't crash Next.js
export default function ProductDetails() {
    return (
        <Suspense fallback={<main className="page-container">Loading...</main>}>
            <ProductDetailsContent />
        </Suspense>
    );
}