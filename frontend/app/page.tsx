
"use client";

import { useEffect, useState } from "react";
import ProductCard from "../components/ProductCard";

const API = process.env.NEXT_PUBLIC_API_URL;

export default function Home() {

    const [products, setProducts] = useState<any[]>([]);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState("");

    useEffect(() => {

        async function fetchProducts() {

            try {
                const response = await fetch(
                    `${API}/products`
                );

                if (!response.ok) {
                    throw new Error("Failed to fetch products");
                }

                const data = await response.json();

                setProducts(data.products);

            } catch (err: any) {
                setError(err.message);
            } finally {
                setLoading(false);
            }
        }

        fetchProducts();

    }, []);

    return (
        <main>

            <section className="hero">

                <div>
                    <span className="hero-tag">
                        DISCOVER SOMETHING NEW
                    </span>

                    <h1>
                        Shopping made
                        <br />
                        <span>simple.</span>
                    </h1>

                    <p>
                        Discover premium products
                        for your everyday life.
                    </p>

                    <a href="#products" className="hero-btn">
                        Explore Products →
                    </a>
                </div>

            </section>

            <section className="products-section" id="products">

                <div className="section-heading">
                    <div>
                        <span className="category">
                            OUR COLLECTION
                        </span>

                        <h2>Featured Products</h2>
                    </div>

                    <span>{products.length} Products</span>
                </div>

                {loading && <p>Loading products...</p>}

                {error && <p className="error">{error}</p>}

                {!loading && !error && products.length === 0 && (
                    <p>No products available.</p>
                )}

                <div className="product-grid">

                    {products.map(product => (
                        <ProductCard
                            key={product._id}
                            product={product}
                        />
                    ))}

                </div>

            </section>

        </main>
    );
}
